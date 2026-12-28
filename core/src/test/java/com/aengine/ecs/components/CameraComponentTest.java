package com.aengine.ecs.components;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.graphics.Camera;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The game's camera: what its fields make of a view, and which of several is used. */
class CameraComponentTest {

    private final Registry registry = new Registry();
    private final CameraComponent component = new CameraComponent();
    private final Camera camera = Camera.perspective(60, 1, 0.1f, 100);

    private int camera(boolean primary) {
        int e = registry.createEntity();
        CameraComponent c = new CameraComponent();
        c.primary = primary;
        registry.addComponent(e, new TransformComponent());
        registry.addComponent(e, c);
        return e;
    }

    /** The depth of a point ahead, inside the view between -1 and 1. */
    private float depth(float ahead) {
        Vector4f at = camera.getViewProjection().transform(new Vector4f(0, 0, -ahead, 1));
        return at.z / at.w;
    }

    @Test
    void theLowestPrimaryCameraIsInUse() {
        assertEquals(EntityTree.NONE, CameraComponent.inUse(registry));
        int off = camera(false);
        assertEquals(EntityTree.NONE, CameraComponent.inUse(registry));
        int first = camera(true), second = camera(true);
        assertEquals(first, CameraComponent.inUse(registry));
        registry.removeComponent(first, CameraComponent.class);
        registry.addComponent(first, new CameraComponent());   // now after the other in memory
        assertEquals(first, CameraComponent.inUse(registry));
        registry.destroyEntity(first);
        assertEquals(second, CameraComponent.inUse(registry));
        registry.getComponent(off, CameraComponent.class).primary = true;
        assertEquals(off, CameraComponent.inUse(registry));
    }

    @Test
    void anOrthographicCameraAtZ0SeesASpriteAtZ0() {
        component.projection = Projection.ORTHOGRAPHIC;
        component.aim(camera, new Matrix4f(), 2);
        assertTrue(Math.abs(depth(0)) < 1);
        assertTrue(Math.abs(depth(999)) < 1 && Math.abs(depth(-999)) < 1);
        assertEquals(1, camera.getViewProjection().transform(new Vector4f(10, 5, 0, 1)).y, 1e-5f);
    }

    @Test
    void nearAndFarAreAlwaysAbove0AndInOrder() {
        for (Projection projection : Projection.values()) {
            component.projection = projection;
            for (float[] wrong : new float[][] {{0, 0}, {-5, -10}, {10, 1}, {0.1f, -1}, {1000, 1000}}) {
                component.near = wrong[0];
                component.far = wrong[1];
                component.aim(camera, new Matrix4f(), 1);
                assertTrue(camera.getViewProjection().isFinite(), projection + " " + wrong[0] + " " + wrong[1]);
                assertTrue(camera.getProjection().m22() < 0, "nearer is in front: " + projection + " " + wrong[0] + " " + wrong[1]);
            }
        }
    }
}
