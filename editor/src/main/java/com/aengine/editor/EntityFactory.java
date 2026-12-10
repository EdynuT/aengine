package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Convenience factory for runtime entity creation inside the editor.
 *
 * <p>Every entity gets a {@link TransformComponent} (1×1×1 default scale) and something to
 * draw it — a {@link SpriteComponent} for a quad, a {@link MeshComponent} for a cube — with a
 * distinguishable solid colour so it is immediately visible without a texture. The caller is responsible for holding the physics
 * sync-lock before invoking these methods if the physics thread is running.</p>
 */
public final class EntityFactory {

    /** Default colour for Quad entities — warm red. */
    private static final Vector4f COLOR_QUAD = new Vector4f(0.85f, 0.30f, 0.25f, 1.0f);

    /** Default colour for Cube entities — sky blue. */
    private static final Vector4f COLOR_CUBE = new Vector4f(0.25f, 0.50f, 0.90f, 1.0f);

    private EntityFactory() {}

    // =========================================================================
    // 2D — flat quad at (x, y)
    // =========================================================================

    /**
     * Creates a coloured 1×1 quad at {@code (x, y, 0)} — intended for 2D mode.
     * It gets a transform, a sprite and the name ({@link NameComponent}) {@code "Quad #<id>"}.
     *
     * @param registry the world to create it in
     * @param x        world X
     * @param y        world Y
     * @return the new entity ID
     */
    public static int createQuad(Registry registry, float x, float y) {
        int id = registry.createEntity();

        TransformComponent t = new TransformComponent(new Vector3f(x, y, 0.0f));
        t.scale.set(1.0f, 1.0f, 1.0f);
        registry.addComponent(id, t);

        SpriteComponent s = new SpriteComponent(new Vector4f(COLOR_QUAD));
        registry.addComponent(id, s);

        registry.addComponent(id, new NameComponent("Quad #" + id));
        return id;
    }

    // =========================================================================
    // 3D — cube at (x, y, z)
    // =========================================================================

    /**
     * Creates a coloured, lit 1×1×1 cube at {@code (x, y, z)}: a transform and a
     * {@link MeshComponent} naming the built-in cube, and the name ({@link NameComponent})
     * {@code "Cube #<id>"}. Only the 3D renderer draws meshes, so in 2D it is not seen.
     *
     * @param registry the world to create it in
     * @param x        world X
     * @param y        world Y
     * @param z        world Z
     * @return the new entity ID
     */
    public static int createCube(Registry registry, float x, float y, float z) {
        int id = registry.createEntity();

        TransformComponent t = new TransformComponent(new Vector3f(x, y, z));
        t.scale.set(1.0f, 1.0f, 1.0f);
        registry.addComponent(id, t);

        registry.addComponent(id, new MeshComponent(MeshComponent.CUBE, COLOR_CUBE));

        registry.addComponent(id, new NameComponent("Cube #" + id));
        return id;
    }
}
