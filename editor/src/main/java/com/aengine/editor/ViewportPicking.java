package com.aengine.editor;

import com.aengine.ecs.EntityOrder;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.handles.Handles;
import com.aengine.editor.handles.SceneMarks;
import com.aengine.editor.handles.Snapping;
import com.aengine.graphics.Camera;
import com.aengine.graphics.Picking;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.function.Consumer;

/**
 * Selecting entities by pressing on them in the scene, and dragging them with the pointer.
 * Places in the viewport are normalised: from -1 at its left and bottom to 1 at its right and top.
 */
public final class ViewportPicking {

    /**
     * Holding in 3D: the wheel multiplies the distance by this per notch, up taking the entity
     * away and down bringing it closer; and the distance is kept within these limits.
     */
    private static final float HOLD_WHEEL_FACTOR = 1.1f;
    private static final float HOLD_MIN_DISTANCE = 1.0f, HOLD_MAX_DISTANCE = 500.0f;

    private final Registry registry;
    private final Object lock;
    private final Consumer<UndoableEdit> recorder;
    private final Snapping snapping;
    private final SceneMarks marks;

    private boolean dragging;
    /** What is held, and its transform when the drag began, to record the move for undo. */
    private int entity;
    private TransformComponent target;
    private final TransformComponent before = new TransformComponent();
    /** Where the pointer and the view were at the press: until either moves, or the wheel, nothing does. */
    private float pressX, pressY;
    private final Matrix4f pressView = new Matrix4f();
    private boolean moved;

    private final Vector3f rayOrigin = new Vector3f(), rayDirection = new Vector3f();
    /**
     * While holding in 3D: how far along the pointer's ray the grabbed point is held, and the
     * entity's centre relative to that point, so the point grabbed stays under the pointer.
     */
    private float holdDistance;
    /** How far along the ray what it met is. */
    private float nearest;
    private final Vector3f holdOffset = new Vector3f();
    /** Held in the flat view: the entity's Z. */
    private float holdZ;

    /** The order sprites are drawn in, and so picked in. */
    private final EntityOrder drawOrder = new EntityOrder();
    /** Where the entity being tested is in the world, and the place one is dragged to. */
    private final Matrix4f place = new Matrix4f();
    private final Vector3f dragPlace = new Vector3f();

    /**
     * @param registry where the scene's entities are
     * @param lock     held while an entity is moved: the physics writes to them too
     * @param recorder takes each finished move, to be undone
     * @param snapping the steps a move goes by
     * @param marks    the icons of what has no shape, pressed before what is behind them
     */
    public ViewportPicking(Registry registry, Object lock, Consumer<UndoableEdit> recorder, Snapping snapping, SceneMarks marks) {
        this.registry = registry;
        this.lock = lock;
        this.recorder = recorder;
        this.snapping = snapping;
        this.marks = marks;
    }

    /** @return whether an entity is held by the pointer */
    public boolean isDragging() { return dragging; }

    /**
     * Selects what is under the pointer, or nothing.
     *
     * @param hold whether to start dragging it too
     */
    public void press(Camera camera, float ndcX, float ndcY, boolean hold) {
        if (camera == null) return;
        release();
        Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);
        int hit = marks.under(camera, ndcX, ndcY);   // drawn over everything
        if (hit != -1) nearest = worldPosition(hit).sub(rayOrigin).dot(rayDirection);
        else           hit = camera.isOrthographic() ? pickFlat() : pick3D();
        EditorState.select(hit);   // -1 deselects
        if (hit == -1 || !hold) return;

        entity = hit;
        target = registry.getComponent(hit, TransformComponent.class);
        TransformEdit.set(before, target);
        pressX = ndcX;
        pressY = ndcY;
        pressView.set(camera.getViewProjection());
        moved = false;
        if (camera.isOrthographic()) {
            worldPosition(hit).sub(rayOrigin, holdOffset);   // the ray only says X and Y: it keeps its Z
            holdZ = dragPlace.z;
        } else {
            // Held at the distance it was grabbed at: the point grabbed, and the entity's centre
            // from it, which the drag keeps.
            holdDistance = Math.max(nearest, HOLD_MIN_DISTANCE);
            holdOffset.set(rayDirection).mul(nearest).add(rayOrigin);   // the point grabbed
            holdOffset.negate().add(worldPosition(hit));                // centre minus that point
        }
        dragging = true;
    }

    /**
     * One frame of dragging: the entity follows the pointer. Call it each frame, the pointer moving
     * or not: while the scene plays, the physics would take the entity away.
     */
    public void drag(Camera camera, float ndcX, float ndcY) {
        if (camera == null || !dragging) return;
        synchronized (lock) {
            if (!isThere()) { drop(); return; }
            moved |= ndcX != pressX || ndcY != pressY || !pressView.equals(camera.getViewProjection());
            if (moved) follow(camera, ndcX, ndcY);
            else       target.position.set(before.position);
            Handles.rest(registry, entity);
        }
    }

    /** Whether what is held is still in the scene. A number is used again: the transform says whose it is. */
    private boolean isThere() { return registry.getComponent(entity, TransformComponent.class) == target; }

    /**
     * In 3D the point grabbed stays on the pointer's ray at {@link #holdDistance} from the camera,
     * so the entity moves on a sphere around it, and {@link #wheel} changes the sphere's size. Flat,
     * it stays under the pointer.
     */
    private void follow(Camera camera, float ndcX, float ndcY) {
        Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);
        if (camera.isOrthographic()) {
            rayOrigin.add(holdOffset, dragPlace);
            dragPlace.z = holdZ;
        } else {
            dragPlace.set(rayDirection).mul(holdDistance).add(rayOrigin).add(holdOffset);
            dragPlace.z = snapping.place(dragPlace.z);
        }
        dragPlace.x = snapping.place(dragPlace.x);
        dragPlace.y = snapping.place(dragPlace.y);
        EntityTree.toParentSpace(registry, entity, dragPlace);   // its parent may see the place otherwise
        target.position.set(dragPlace);
    }

    /** Takes the entity held in 3D away from the camera, or brings it closer. */
    public void wheel(float notches) {
        if (notches != 0.0f) moved = true;
        holdDistance = Math.clamp(holdDistance * (float) Math.pow(HOLD_WHEEL_FACTOR, notches),
                                  HOLD_MIN_DISTANCE, HOLD_MAX_DISTANCE);
    }

    /** Lets go of the entity being dragged. The move, start to end, is one change to undo — if it moved at all. */
    public void release() {
        if (!dragging) return;
        synchronized (lock) {
            if (isThere()) {
                Handles.rest(registry, entity);
                if (!TransformEdit.same(before, target)) recorder.accept(new TransformEdit(registry, entity, before, target));
            }
            drop();
        }
    }

    /** Gives the drag up: the entity is where it was, with nothing to undo. */
    public void cancel() {
        if (!dragging) return;
        synchronized (lock) {
            if (isThere()) {
                TransformEdit.set(target, before);
                Handles.rest(registry, entity);
            }
            drop();
        }
    }

    /** Lets go of the entity being dragged with nothing to undo, for when it is deleted. */
    public void drop() {
        dragging = false;
        target = null;
    }

    /** The sprite on top under the pointer, or else the mesh nearest in Z, as they are drawn; or -1. */
    private int pickFlat() {
        drawOrder.update(registry);
        for (int i = drawOrder.size() - 1; i >= 0; i--) {   // the last drawn is on top
            int eid = drawOrder.get(i);
            if (isSprite(eid) && Picking.isInQuad(EntityTree.world(registry, eid, place), rayOrigin.x, rayOrigin.y)) return eid;
        }
        return nearestMesh();
    }

    private boolean isSprite(int entity) {
        return registry.hasComponent(entity, SpriteComponent.class) && registry.hasComponent(entity, TransformComponent.class);
    }

    /**
     * The mesh the ray meets first, or -1, and in {@link #nearest} how far. Each mesh is tested as
     * its box — the unit cube under its transform — which for the built-in cube is the mesh itself.
     */
    private int nearestMesh() {
        int hit = -1;
        nearest = Float.POSITIVE_INFINITY;
        var entities = registry.getEntitiesWith(TransformComponent.class, MeshComponent.class);
        for (int i = 0; i < entities.size(); i++) {
            int eid = entities.get(i);
            float distance = Picking.intersectBox(EntityTree.world(registry, eid, place), rayOrigin, rayDirection);
            if (distance >= 0.0f && distance < nearest) {
                nearest = distance;
                hit = eid;
            }
        }
        return hit;
    }

    /** The mesh or sprite nearest the camera under the pointer, or -1. */
    private int pick3D() {
        int hit = nearestMesh();
        drawOrder.update(registry);
        for (int i = 0; i < drawOrder.size(); i++) {
            int eid = drawOrder.get(i);
            if (!isSprite(eid)) continue;
            float distance = Picking.intersectQuad(EntityTree.world(registry, eid, place), rayOrigin, rayDirection);
            if (distance >= 0.0f && distance < nearest) {
                nearest = distance;
                hit = eid;
            }
        }
        return hit;
    }

    /** Where an entity is in the world, in {@link #dragPlace}. */
    private Vector3f worldPosition(int entity) {
        return EntityTree.world(registry, entity, place).getTranslation(dragPlace);
    }
}
