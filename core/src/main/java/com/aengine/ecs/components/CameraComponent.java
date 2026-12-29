package com.aengine.ecs.components;

import org.joml.Matrix4f;

import com.aengine.ecs.ComponentPool;
import com.aengine.ecs.Editable;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.graphics.Camera;

/**
 * A camera of the game. It is where its entity is and looks along its -Z, so one put inside a car
 * goes and turns with it. The entity's scale does not change what it sees.
 *
 * <p>The editor's own view is not one of these: it belongs to the editor, and a scene without a
 * camera is still edited.</p>
 */
public final class CameraComponent {

    /** The nearest and the thinnest a view can be, so that no field makes one that cannot be drawn. */
    private static final float LEAST = 0.001f;

    /** How the scene becomes an image. */
    @Editable(label = "Projection")
    public Projection projection = Projection.PERSPECTIVE;

    /** In perspective: how wide the view opens, from its bottom to its top, in degrees. */
    @Editable(label = "Field of view", min = 1, max = 170)
    public float fov = 60.0f;

    /** In an orthographic view: how many units there are from its bottom to its top. */
    @Editable(label = "Height", min = LEAST)
    public float height = 10.0f;

    /** In perspective: what is closer than this is not drawn. */
    @Editable(label = "Near", min = LEAST)
    public float near = 0.1f;

    /** What is farther than this is not drawn. An orthographic camera sees as far behind it too. */
    @Editable(label = "Far", min = LEAST)
    public float far = 1000.0f;

    /** Whether the game may look through it: see {@link #inUse}. */
    @Editable(label = "Primary")
    public boolean primary = true;

    /** Creates a perspective camera. */
    public CameraComponent() {}

    /**
     * Makes a view of this camera. Values that would give none, such as a {@code far} closer than
     * {@code near}, are taken for the nearest that do.
     *
     * @param camera the view to set
     * @param world  where the entity is in the world: {@link EntityTree#world}
     * @param aspect the image's width over its height
     */
    public void aim(Camera camera, Matrix4f world, float aspect) {
        if (projection == Projection.ORTHOGRAPHIC) {
            float reach = Math.max(far, LEAST);
            camera.setOrthographic(Math.max(height, LEAST), aspect, -reach, reach);
        } else {
            float from = Math.max(near, LEAST);
            camera.setPerspective(Math.clamp(fov, 1.0f, 170.0f), aspect, from, Math.max(far, from * 1.01f));
        }
        camera.setWorld(world);
    }

    /**
     * The camera the game is seen through: of the entities with a transform and a camera that has
     * {@link #primary}, the one with the lowest number.
     *
     * @return the entity, or {@link EntityTree#NONE}
     */
    public static int inUse(Registry registry) {
        ComponentPool<CameraComponent> cameras = registry.getPool(CameraComponent.class);
        if (cameras == null) return EntityTree.NONE;
        int found = EntityTree.NONE;
        for (int i = 0; i < cameras.size(); i++) {
            int entity = cameras.getRawDenseToEntity()[i];
            if (found != EntityTree.NONE && entity > found) continue;
            if (cameras.getRawComponents()[i].primary && registry.hasComponent(entity, TransformComponent.class)) found = entity;
        }
        return found;
    }
}
