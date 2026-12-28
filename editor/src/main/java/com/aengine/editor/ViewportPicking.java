package com.aengine.editor;

import com.aengine.ecs.EntityOrder;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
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

    private boolean dragging;
    /** Where the entity being dragged was when the drag began, to record the move for undo. */
    private final Vector3f dragFrom = new Vector3f();
    /** Where the pointer was last frame, while dragging in the flat view. */
    private float lastX, lastY;

    private final Vector3f rayOrigin = new Vector3f(), rayDirection = new Vector3f();
    /**
     * While holding in 3D: how far along the pointer's ray the grabbed point is held, and the
     * entity's centre relative to that point, so the point grabbed stays under the pointer.
     */
    private float holdDistance;
    /** How far along the ray what it met is. */
    private float nearest;
    private final Vector3f holdOffset = new Vector3f();

    /** The order sprites are drawn in, and so picked in. */
    private final EntityOrder drawOrder = new EntityOrder();
    /** Where the entity being tested is in the world, and the place one is dragged to. */
    private final Matrix4f place = new Matrix4f();
    private final Vector3f dragPlace = new Vector3f();

    /**
     * @param registry where the scene's entities are
     * @param lock     held while an entity is moved: the physics writes to them too
     * @param recorder takes each finished move, to be undone
     */
    public ViewportPicking(Registry registry, Object lock, Consumer<UndoableEdit> recorder) {
        this.registry = registry;
        this.lock = lock;
        this.recorder = recorder;
    }

    /** @return whether an entity is held by the pointer */
    public boolean isDragging() { return dragging; }

    /** Selects what is under the pointer, or nothing, and starts dragging it. */
    public void press(Camera camera, float ndcX, float ndcY) {
        if (camera == null) return;
        lastX = ndcX;
        lastY = ndcY;
        if (camera.isOrthographic()) pickFlat(camera, ndcX, ndcY);
        else                         pick3D(camera, ndcX, ndcY);
    }

    /** One frame of dragging: the entity follows the pointer. */
    public void drag(Camera camera, float ndcX, float ndcY) {
        if (camera == null || !dragging || !EditorState.hasSelection()) return;
        if (camera.isOrthographic()) dragFlat(camera, ndcX, ndcY);
        else                         drag3D(camera, ndcX, ndcY);
    }

    /** Takes the entity held in 3D away from the camera, or brings it closer. */
    public void wheel(float notches) {
        holdDistance = Math.clamp(holdDistance * (float) Math.pow(HOLD_WHEEL_FACTOR, notches),
                                  HOLD_MIN_DISTANCE, HOLD_MAX_DISTANCE);
    }

    /** Lets go of the entity being dragged. The move, start to end, is one change to undo — if it moved at all. */
    public void release() {
        if (!dragging) return;
        dragging = false;
        int moved = EditorState.getSelectedEntity();
        TransformComponent t = moved == -1 ? null : registry.getComponent(moved, TransformComponent.class);
        if (t != null && !t.position.equals(dragFrom)) {
            recorder.accept(new MoveEntityEdit(registry, moved, dragFrom, t.position));
        }
    }

    /** Lets go of the entity being dragged with nothing to undo, for when it is deleted. */
    public void drop() { dragging = false; }

    /** Selects the sprite on top under the pointer, or else the mesh nearest in Z, as they are drawn. */
    private void pickFlat(Camera camera, float ndcX, float ndcY) {
        Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);
        int hit = -1;
        drawOrder.update(registry);
        for (int i = drawOrder.size() - 1; i >= 0 && hit == -1; i--) {   // the last drawn is on top
            int eid = drawOrder.get(i);
            if (isSprite(eid) && Picking.isInQuad(EntityTree.world(registry, eid, place), rayOrigin.x, rayOrigin.y)) hit = eid;
        }
        if (hit == -1) hit = nearestMesh();
        EditorState.select(hit);   // -1 deselects
        dragging = hit != -1;
        if (hit != -1) dragFrom.set(registry.getComponent(hit, TransformComponent.class).position);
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

    /** Selects the mesh or sprite nearest the camera under the pointer, or nothing, and starts dragging it. */
    private void pick3D(Camera camera, float ndcX, float ndcY) {
        Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);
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
        EditorState.select(hit);   // -1 deselects
        dragging = false;
        if (hit == -1) return;

        // Held at the distance it was grabbed at: the point grabbed, and the entity's centre
        // from it, which the drag keeps.
        dragFrom.set(registry.getComponent(hit, TransformComponent.class).position);
        holdDistance = Math.max(nearest, HOLD_MIN_DISTANCE);
        holdOffset.set(rayDirection).mul(nearest).add(rayOrigin);   // the point grabbed
        holdOffset.negate().add(worldPosition(hit));                // centre minus that point
        dragging = true;
    }

    /** The entity moves by as much of the world as the pointer went over since the last frame. */
    private void dragFlat(Camera camera, float ndcX, float ndcY) {
        float ndcDx = ndcX - lastX;
        float ndcDy = ndcY - lastY;
        lastX = ndcX;
        lastY = ndcY;
        if (ndcDx == 0.0f && ndcDy == 0.0f) return;

        Matrix4f invVP = new Matrix4f(camera.getViewProjection()).invert();
        float worldDx = invVP.m00() * ndcDx + invVP.m10() * ndcDy;
        float worldDy = invVP.m01() * ndcDx + invVP.m11() * ndcDy;

        TransformComponent t = registry.getComponent(EditorState.getSelectedEntity(), TransformComponent.class);
        if (t != null) {
            synchronized (lock) {
                dragTo(t, worldPosition(EditorState.getSelectedEntity()).add(worldDx, worldDy, 0));
            }
        }
    }

    /**
     * The grabbed point stays on the pointer's ray at {@link #holdDistance} from the camera, so
     * the entity moves on a sphere around it, and {@link #wheel} changes the sphere's size.
     */
    private void drag3D(Camera camera, float ndcX, float ndcY) {
        Picking.ray(camera.getViewProjection(), ndcX, ndcY, rayOrigin, rayDirection);

        TransformComponent t = registry.getComponent(EditorState.getSelectedEntity(), TransformComponent.class);
        if (t != null) {
            synchronized (lock) {
                dragTo(t, dragPlace.set(rayDirection).mul(holdDistance).add(rayOrigin).add(holdOffset));
            }
        }
    }

    /** Where an entity is in the world, in {@link #dragPlace}. */
    private Vector3f worldPosition(int entity) {
        return EntityTree.world(registry, entity, place).getTranslation(dragPlace);
    }

    /** Moves the selected entity to a place in the world, which its parent may see otherwise. */
    private void dragTo(TransformComponent t, Vector3f world) {
        EntityTree.toParentSpace(registry, EditorState.getSelectedEntity(), world);
        t.position.set(world);
    }
}
