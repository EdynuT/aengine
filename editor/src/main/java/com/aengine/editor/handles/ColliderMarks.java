package com.aengine.editor.handles;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.aegis.Aegis;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorState;
import com.aengine.graphics.Camera;

/**
 * Lines over the scene that show where the colliders are, as the physics tests them: the edges of a
 * box, and three circles for a ball. They are over everything, so that one inside its mesh is seen.
 */
public final class ColliderMarks {

    /** Takes each line of a collider. */
    interface Lines { void line(Vector3f from, Vector3f to, boolean trigger); }

    private static final Vector4f SOLID = new Vector4f(0.45f, 0.90f, 0.55f, 0.95f);
    /** A trigger lets things through. */
    private static final Vector4f TRIGGER = new Vector4f(0.35f, 0.80f, 0.95f, 0.95f);
    private static final float WIDTH = 1.5f;
    private static final int CIRCLE = 32;
    /** The interface has room for so many shapes: past this, the rest of the colliders are not drawn. */
    private static final int MOST_LINES = 3000;

    private final Registry registry;
    private final Matrix4f world = new Matrix4f();
    private final TransformComponent at = new TransformComponent();
    private final Vector3f from = new Vector3f(), to = new Vector3f();
    private final Vector4f seen = new Vector4f();

    // What the lines are drawn with, during a draw.
    private Aegis aegis;
    private Matrix4f viewProjection;
    private float left, top, halfWidth, halfHeight;
    private int drawn;
    private final Lines screen = this::draw;

    /** @param registry where the colliders are */
    public ColliderMarks(Registry registry) { this.registry = registry; }

    /**
     * Draws them over the scene. The registry must not change meanwhile.
     *
     * @param all    whether to draw every collider, and not only those of the selected entity and
     *               of what is inside it
     * @param camera what the scene is seen through
     * @param aegis  what to draw with
     * @param x      the left edge of the scene's image, in interface units
     * @param y      its top edge
     * @param width  how wide it is
     * @param height how high
     */
    public void draw(boolean all, Camera camera, Aegis aegis, float x, float y, float width, float height) {
        this.aegis = aegis;
        viewProjection = camera.getViewProjection();
        halfWidth = width * 0.5f;
        halfHeight = height * 0.5f;
        left = x;
        top = y;
        drawn = 0;
        lines(all, screen);
    }

    private void draw(Vector3f from, Vector3f to, boolean trigger) {
        if (drawn >= MOST_LINES || !HandleMath.segment(viewProjection, from, to, seen)) return;
        drawn++;
        Vector4f color = trigger ? TRIGGER : SOLID;
        aegis.addLine(left + (seen.x + 1.0f) * halfWidth, top + (1.0f - seen.y) * halfHeight,
                      left + (seen.z + 1.0f) * halfWidth, top + (1.0f - seen.w) * halfHeight,
                      WIDTH, color.x, color.y, color.z, color.w);
    }

    void lines(boolean all, Lines out) {
        int selected = EditorState.getSelectedEntity();
        if (!all && selected == EntityTree.NONE) return;
        var colliders = registry.getEntitiesWith(TransformComponent.class, ColliderComponent.class);
        for (int i = 0; i < colliders.size(); i++) {
            int entity = colliders.get(i);
            if (!all && entity != selected && !EntityTree.isInside(registry, entity, selected)) continue;
            ColliderComponent collider = fit(entity);
            if (collider.type == ColliderType.SPHERE) ball(collider, out);
            else                                      box(collider, out);
        }
    }

    /**
     * Gives an entity's collider its object's size, if it is to have it, as the physics does when
     * the scene plays.
     *
     * @return the collider, or null if the entity has none, or no place
     */
    public ColliderComponent fit(int entity) {
        ColliderComponent collider = registry.getComponent(entity, ColliderComponent.class);
        if (collider == null || !registry.hasComponent(entity, TransformComponent.class)) return null;
        place(entity);
        collider.fit(at.scale);
        return collider;
    }

    /** Where the physics takes the entity to be: its own transform, or what its parents make of it. */
    private void place(int entity) {
        if (EntityTree.parentOf(registry, entity) == EntityTree.NONE) {
            TransformComponent own = registry.getComponent(entity, TransformComponent.class);
            at.position.set(own.position);
            at.rotation.set(own.rotation);
            at.scale.set(own.scale);
        } else {
            at.rotation.zero();
            EntityTree.takeApart(EntityTree.world(registry, entity, world), at);
        }
    }

    private void box(ColliderComponent collider, Lines out) {
        if (collider.type == ColliderType.AABB) at.rotation.zero();
        at.position.add(collider.offset);   // which does not turn with it
        at.scale.set(collider.size);
        at.modelMatrix(world);
        for (int axis = 0; axis < 3; axis++) {
            for (int side = 0; side < 4; side++) {
                float u = (side & 1) == 0 ? -1 : 1, v = (side & 2) == 0 ? -1 : 1;
                from.set(u, u, u).setComponent(axis, -1).setComponent((axis + 1) % 3, v);
                to.set(from).setComponent(axis, 1);
                out.line(world.transformPosition(from), world.transformPosition(to), collider.isTrigger);
            }
        }
    }

    private void ball(ColliderComponent collider, Lines out) {
        for (int axis = 0; axis < 3; axis++) {
            onCircle(collider, axis, 0, from);
            for (int i = 1; i <= CIRCLE; i++) {
                out.line(from, onCircle(collider, axis, i, to), collider.isTrigger);
                from.set(to);
            }
        }
    }

    /** A point of the circle around an axis. */
    private Vector3f onCircle(ColliderComponent collider, int axis, int step, Vector3f dest) {
        double angle = 2 * Math.PI * step / CIRCLE;
        float radius = collider.getRadius();
        dest.zero().setComponent((axis + 1) % 3, radius * (float) Math.cos(angle))
                   .setComponent((axis + 2) % 3, radius * (float) Math.sin(angle));
        return dest.add(at.position).add(collider.offset);
    }
}
