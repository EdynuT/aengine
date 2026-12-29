package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.ecs.EntityOrder;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;

/**
 * Draws the entities of a scene through a camera: the editor's view and the game's image alike.
 *
 * <p>In perspective, what is nearer covers what is farther, sprites too. Without perspective, as in
 * a 2D game, meshes are drawn first and sprites over them, in the Hierarchy's order whatever their
 * Z: the last one is on top.</p>
 *
 * <p>What is drawn between {@link #begin} and {@link #entities} is under the sprites of a view
 * without perspective.</p>
 */
public final class SceneRenderer {

    /** The order sprites are drawn in, which the scene's file keeps. */
    private final EntityOrder order = new EntityOrder();
    /** Where the entity being drawn is in the world. */
    private final Matrix4f place = new Matrix4f();

    private static final Vector4f GROUND = new Vector4f(0.55f, 0.55f, 0.55f, 1.0f);
    /** How far the ground is drawn around the camera. */
    private static final float GROUND_SIZE = 1024.0f;
    private Camera camera;

    /** Creates it; {@link Renderer2D} and {@link Renderer3D} are to be open before it draws. */
    public SceneRenderer() {}

    /** Starts an image seen through a camera. */
    public void begin(Camera camera) {
        this.camera = camera;
        if (camera.isOrthographic()) Renderer2D.beginScene(camera);
        else                         Renderer3D.beginScene(camera);
    }

    /** Draws the ground, if the scene has one, and every entity that has a mesh or a sprite. The registry must not change meanwhile. */
    public void entities(Registry registry) {
        if (registry.isGroundSolid()) {
            Vector3f eye = camera.getPosition();
            if (camera.isOrthographic()) {   // a 2D game sees it from the side, down from its top
                place.translation(eye.x, Registry.GROUND_Y - GROUND_SIZE / 2, eye.z).scale(GROUND_SIZE);
                Renderer3D.drawPlain(MeshComponent.CUBE, place, GROUND);
            } else {                         // in 3D it is a layer that nothing goes through
                place.translation(eye.x, Registry.GROUND_Y, eye.z).scale(GROUND_SIZE, 1, GROUND_SIZE);
                Renderer3D.drawPlain(Renderer3D.PLANE, place, GROUND);
            }
        }

        // Meshes: lit, with the entity's real position, rotation and scale.
        var meshes = registry.getEntitiesWith(TransformComponent.class, MeshComponent.class);
        for (int i = 0; i < meshes.size(); i++) {
            int entity = meshes.get(i);
            MeshComponent mesh = registry.getComponent(entity, MeshComponent.class);
            Renderer3D.drawMesh(mesh.mesh, EntityTree.world(registry, entity, place), mesh.color);
        }

        // Of two sprites at one depth, the later is over the other in perspective too.
        order.update(registry);
        for (int i = 0; i < order.size(); i++) {
            int entity = order.get(i);
            SpriteComponent sprite = registry.getComponent(entity, SpriteComponent.class);
            if (sprite == null || !registry.hasComponent(entity, TransformComponent.class)) continue;
            Renderer2D.drawEntityQuad(EntityTree.world(registry, entity, place), sprite);
        }
    }

    /** Ends the image. */
    public void end() { Renderer2D.endScene(); }
}
