package com.aengine.editor.handles;

import com.aengine.aegis.Aegis;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorState;
import com.aengine.editor.TransformEdit;
import com.aengine.editor.UndoableEdit;
import com.aengine.graphics.Camera;
import com.aengine.graphics.Picking;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.function.Consumer;

/**
 * The handles over the selected entity, which move, turn and scale it. A drag is worked out from
 * where it began each time, so nothing drifts, and going back gives what was there; and it is one
 * change to undo, from the press to the release.
 *
 * <p>Places in the view are normalised: from -1 at its left and bottom to 1 at its right and top.</p>
 */
public final class Handles {

    /** The sine of 15 degrees: a ring nearer to edge-on than this is dragged along, as a line. */
    private static final float EDGE_ON = 0.2588f;

    private final Registry registry;
    private final Object lock;
    private final Consumer<UndoableEdit> recorder;
    private final Snapping snapping;
    private final HandleShapes shapes = new HandleShapes();

    private Tool tool = Tool.MOVE;
    private boolean localAxes;
    private float width = 1.0f, height = 1.0f;
    private int hovered = HandleShapes.NONE;

    // What is held.
    private int held = HandleShapes.NONE;
    private int entity;
    private TransformComponent target;
    /** Its transform when it was pressed, and as the drag has it now. */
    private final TransformComponent before = new TransformComponent(), now = new TransformComponent();
    /** Where it was in the world, and the axis or the normal of the handle. */
    private final Vector3f start = new Vector3f(), axis = new Vector3f();
    private final Vector3f[] startAxes = { new Vector3f(), new Vector3f(), new Vector3f() };
    private final Matrix3f startParent = new Matrix3f();
    private boolean hasParent;
    /** Where on the handle it was pressed: along the axis, on the plane, and in the view. */
    private float alongAtPress, pressX, pressY, unitAtPress;
    private final Vector3f pressed = new Vector3f();
    /** Whether a ring is dragged as a line, seen from its edge; {@link #axis} is then its normal still, and this the line. */
    private boolean asLine;
    private final Vector3f line = new Vector3f();
    private double degrees;
    private final Vector3f stretch = new Vector3f(1);

    private final Vector3f[] axes = { new Vector3f(), new Vector3f(), new Vector3f() };
    private final Vector3f centre = new Vector3f(), met = new Vector3f();
    private final Vector3f rayOrigin = new Vector3f(), rayDirection = new Vector3f();
    private final Matrix3f turn = new Matrix3f();
    private final Matrix4f place = new Matrix4f();

    /**
     * @param registry where the scene's entities are
     * @param lock     held while an entity is changed: the physics writes to them too
     * @param recorder takes each finished drag, to be undone
     * @param snapping the steps drags go by
     */
    public Handles(Registry registry, Object lock, Consumer<UndoableEdit> recorder, Snapping snapping) {
        this.registry = registry;
        this.lock = lock;
        this.recorder = recorder;
        this.snapping = snapping;
    }

    /** @return the tool in use */
    public Tool tool() { return tool; }

    /** Uses another tool, letting go of what is held. */
    public void setTool(Tool tool) {
        release();
        this.tool = tool;
        hovered = HandleShapes.NONE;
    }

    /** @return whether Move and Rotate go by the entity's own axes, and not by the world's; Scale always does */
    public boolean areAxesLocal() { return localAxes; }

    /** Chooses between them. */
    public void setLocalAxes(boolean local) { localAxes = local; }

    /** Says how large the view is, in the interface's units: the handles are the same size in any. */
    public void resize(float width, float height) {
        this.width = width;
        this.height = height;
    }

    /** @return whether a handle is held */
    public boolean isDragging() { return held != HandleShapes.NONE; }

    /** Finds the handle under the pointer, which is drawn as such; none for a place that is no number. */
    public void hover(Camera camera, float ndcX, float ndcY) {
        hovered = HandleShapes.NONE;
        if (camera != null && !isDragging() && locate(camera)) hovered = under(ndcX, ndcY);
    }

    private int under(float ndcX, float ndcY) {
        return shapes.at((ndcX + 1.0f) * 0.5f * width, (1.0f - ndcY) * 0.5f * height);
    }

    // =========================================================================
    // Where they are
    // =========================================================================

    /** Lays the handles out over the selected entity. @return whether there is one with a place */
    private boolean locate(Camera camera) {
        shapes.clear();
        int selected = isDragging() ? entity : EditorState.getSelectedEntity();
        if (tool == Tool.SELECT || selected == EntityTree.NONE) return false;
        TransformComponent t = registry.getComponent(selected, TransformComponent.class);
        if (t == null) return false;
        EntityTree.world(registry, selected, place).getTranslation(centre);
        if (tool == Tool.SCALE || localAxes) turned(t, parentTurn(selected, turn));
        else                                 turn.identity();
        for (int i = 0; i < 3; i++) turn.getColumn(i, axes[i]);
        shapes.lay(tool, camera, centre, axes, stretch, width, height);
        return true;
    }

    private static void turned(TransformComponent t, Matrix3f parent) {
        parent.rotateY((float) Math.toRadians(t.rotation.y))
              .rotateX((float) Math.toRadians(t.rotation.x))
              .rotateZ((float) Math.toRadians(t.rotation.z));
    }

    /**
     * How an entity's parents turn and mirror it. Their scale is left out: an uneven one skews what
     * is inside, which no handle can show, and one of 0 would leave no direction at all.
     */
    private Matrix3f parentTurn(int entity, Matrix3f dest) {
        dest.identity();
        for (int p = EntityTree.parentOf(registry, entity); p != EntityTree.NONE; p = EntityTree.parentOf(registry, p)) {
            TransformComponent t = registry.getComponent(p, TransformComponent.class);
            if (t == null) continue;
            dest.scaleLocal(t.scale.x < 0 ? -1 : 1, t.scale.y < 0 ? -1 : 1, t.scale.z < 0 ? -1 : 1)
                .rotateLocalZ((float) Math.toRadians(t.rotation.z))
                .rotateLocalX((float) Math.toRadians(t.rotation.x))
                .rotateLocalY((float) Math.toRadians(t.rotation.y));
        }
        return dest;
    }

    /**
     * Draws them. The registry must not change meanwhile.
     *
     * @param x the view's left edge, in the interface's units
     * @param y its top edge
     */
    public void draw(Camera camera, Aegis aegis, float x, float y, float width, float height) {
        resize(width, height);
        if (locate(camera)) shapes.draw(aegis, isDragging() ? held : hovered, x, y);
    }

    // =========================================================================
    // Dragging
    // =========================================================================

    /**
     * Takes hold of the handle under the pointer.
     *
     * @return whether there was one; if not, the press is for what is behind
     */
    public boolean press(Camera camera, float ndcX, float ndcY) {
        release();
        if (camera == null) return false;
        synchronized (lock) {
            if (!locate(camera)) return false;
            int handle = under(ndcX, ndcY);
            if (handle == HandleShapes.NONE) return false;

            entity = EditorState.getSelectedEntity();
            target = registry.getComponent(entity, TransformComponent.class);
            start.set(centre);
            unitAtPress = shapes.unit();
            pressX = ndcX;
            pressY = ndcY;
            degrees = 0.0;
            hasParent = EntityTree.parentOf(registry, entity) != EntityTree.NONE;
            parentTurn(entity, startParent);
            for (int i = 0; i < 3; i++) startAxes[i].set(axes[i]);
            if (handle != HandleShapes.ALL) axis.set(axes[handle % HandleShapes.PLANE]);
            Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);
            if (!begin(handle)) return false;
            TransformEdit.set(before, target);
            TransformEdit.set(now, target);
            held = handle;
            hovered = HandleShapes.NONE;
            return true;
        }
    }

    /** Notes where on the handle the ray is. @return whether it can be dragged from there */
    private boolean begin(int handle) {
        if (handle == HandleShapes.ALL) return true;
        if (tool == Tool.ROTATE) {
            asLine = Math.abs(axis.dot(shapes.sight())) < EDGE_ON;
            if (!asLine) return HandleMath.onPlane(rayOrigin, rayDirection, start, axis, pressed);
            // The near side goes this way as the ring turns.
            shapes.sight().cross(axis, line).normalize();
            alongAtPress = HandleMath.alongAxis(rayOrigin, rayDirection, start, line);
            return !Float.isNaN(alongAtPress);
        }
        if (handle >= HandleShapes.PLANE) return HandleMath.onPlane(rayOrigin, rayDirection, start, axis, pressed);
        alongAtPress = HandleMath.alongAxis(rayOrigin, rayDirection, start, axis);
        return !Float.isNaN(alongAtPress);
    }

    /**
     * One frame of a drag. Call it each frame, the pointer moving or not: while the scene plays, the
     * physics would take the entity away.
     */
    public void drag(Camera camera, float ndcX, float ndcY) {
        if (camera == null || !isDragging()) return;
        synchronized (lock) {
            if (!isThere()) { drop(); return; }
            Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);
            switch (tool) {
                case MOVE   -> move();
                case ROTATE -> rotate();
                case SCALE  -> scale(ndcX, ndcY);
                default     -> { }
            }
            TransformEdit.set(target, now);
            rest(registry, entity);
        }
    }

    /** Whether what is held is still in the scene. A number is used again: the transform says whose it is. */
    private boolean isThere() { return registry.getComponent(entity, TransformComponent.class) == target; }

    /** Leaves a body with no speed, so that none gathers while it is held. */
    public static void rest(Registry registry, int entity) {
        RigidbodyComponent body = registry.getComponent(entity, RigidbodyComponent.class);
        if (body == null) return;
        body.velocity.zero();
        body.netForce.zero();
    }

    private void move() {
        if (held >= HandleShapes.PLANE) {
            if (!HandleMath.onPlane(rayOrigin, rayDirection, start, axis, met)) return;
            met.sub(pressed);
        } else {
            float along = HandleMath.alongAxis(rayOrigin, rayDirection, start, axis);
            if (Float.isNaN(along)) return;
            axis.mul(along - alongAtPress, met);
        }
        if (met.lengthSquared() == 0.0f) {
            now.position.set(before.position);
            return;
        }
        float step = snapping.move();
        if (localAxes) {   // by steps from where it began
            float x = HandleMath.snapped(met.dot(startAxes[0]), step), y = HandleMath.snapped(met.dot(startAxes[1]), step),
                  z = HandleMath.snapped(met.dot(startAxes[2]), step);
            if (step > 0.0f) met.set(start).fma(x, startAxes[0]).fma(y, startAxes[1]).fma(z, startAxes[2]);
            else             met.add(start);
        } else {           // to the world's grid, along what is dragged
            met.add(start);
            for (int i = 0; i < 3; i++) {
                if (held < HandleShapes.PLANE ? held == i : held - HandleShapes.PLANE != i) met.setComponent(i, snapping.place(met.get(i)));
            }
        }
        EntityTree.toParentSpace(registry, entity, met);
        if (met.isFinite()) now.position.set(met);
    }

    private void rotate() {
        if (asLine) {
            float along = HandleMath.alongAxis(rayOrigin, rayDirection, start, line);
            if (Float.isNaN(along)) return;
            degrees = Math.toDegrees((along - alongAtPress) / (HandleShapes.LENGTH * unitAtPress));
        } else {
            if (!HandleMath.onPlane(rayOrigin, rayDirection, start, axis, met)) return;
            double raw = HandleMath.turn(start, axis, pressed, met);
            degrees = raw + 360.0 * Math.rint((degrees - raw) / 360.0);   // on from the last frame, past 180
        }
        float turned = HandleMath.snapped((float) degrees, snapping.rotate());
        // One number, where that is exact. Under parents that mirror, it goes the other way round.
        if (localAxes) {
            if (HandleMath.turnedLocally(before.rotation, held, startParent.determinant() < 0.0f ? -turned : turned, now.rotation)) return;
        } else if (!hasParent && HandleMath.turnedInTheWorld(before.rotation, held, turned, now.rotation)) return;
        HandleMath.turned(startParent, before.rotation, axis, turned, now.rotation, now.rotation);
    }

    private void scale(float ndcX, float ndcY) {
        float factor;
        if (held == HandleShapes.ALL) {
            float way = (ndcX - pressX) * 0.5f * width + (ndcY - pressY) * 0.5f * height;   // right and up
            factor = 1.0f + way / HandleShapes.LENGTH;
        } else {
            float along = HandleMath.alongAxis(rayOrigin, rayDirection, start, axis);
            if (Float.isNaN(along)) return;
            factor = HandleMath.factor(along, alongAtPress, HandleShapes.LENGTH * unitAtPress);
        }
        now.scale.set(before.scale);
        stretch.set(1);
        if (factor == 1.0f) return;
        // All three keep their proportions: it is how many times larger that goes by steps.
        float step = snapping.scale();
        if (held == HandleShapes.ALL && step > 0.0f) {
            factor = HandleMath.scaled(1.0f, factor, step);
            step = 0.0f;
        }
        for (int i = 0; i < 3; i++) {
            if (held != HandleShapes.ALL && held != i) continue;
            float was = before.scale.get(i), is = HandleMath.scaled(was, factor, step);
            now.scale.setComponent(i, is);
            stretch.setComponent(i, was == 0.0f ? factor : is / was);
        }
    }

    /** Lets go. The whole drag is one change to undo, if it changed anything. */
    public void release() {
        if (!isDragging()) return;
        synchronized (lock) {
            if (isThere()) {
                rest(registry, entity);
                if (!TransformEdit.same(before, target)) recorder.accept(new TransformEdit(registry, entity, before, target));
            }
            drop();
        }
    }

    /** Gives the drag up: the entity is as it was, with nothing to undo. */
    public void cancel() {
        if (!isDragging()) return;
        synchronized (lock) {
            if (isThere()) {
                TransformEdit.set(target, before);
                rest(registry, entity);
            }
            drop();
        }
    }

    /** Lets go with nothing to undo, for when the entity is deleted or the scene put back. */
    public void drop() {
        held = HandleShapes.NONE;
        target = null;
        stretch.set(1);
    }
}
