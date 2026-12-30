package com.aengine.ecs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.SceneLoader;
import com.aengine.physics.CollisionManifold;
import com.aengine.physics.NarrowPhase;

import com.google.gson.JsonObject;

import org.junit.jupiter.api.Test;

import java.util.Random;

/** Y turns an entity about the world's vertical, X tilts it up and down, and Z rolls it: whatever the others are. */
class RotationOrderTest {

    private final Random random = new Random(5);

    @Test
    void turningASideKeepsTheTilt() {
        for (float yaw = -180; yaw <= 180; yaw += 30) {
            Vector3f ahead = turned(-30, yaw, 0).transformDirection(new Vector3f(0, 0, -1));
            assertEquals(-0.5f, ahead.y, 1e-5f, "it looks 30 degrees down at a yaw of " + yaw);
        }
    }

    @Test
    void tiltingNeverRolls() {
        for (float yaw = -180; yaw <= 180; yaw += 45) {
            for (float pitch = -80; pitch <= 80; pitch += 20) {
                Vector3f right = turned(pitch, yaw, 0).transformDirection(new Vector3f(1, 0, 0));
                assertEquals(0, right.y, 1e-5f, "the horizon is level at " + pitch + ", " + yaw);
            }
        }
    }

    @Test
    void aMatrixTakenApartTurnsAsItDid() {
        for (int i = 0; i < 300; i++) {
            float x = i % 5 == 0 ? 90 : i % 5 == 1 ? -90 : random.nextFloat(-180, 180);
            Matrix4f was = turned(x, random.nextFloat(-180, 180), random.nextFloat(-180, 180));
            TransformComponent t = new TransformComponent();
            EntityTree.takeApart(was, t);
            assertTrue(was.equals(t.modelMatrix(new Matrix4f()), 2e-3f), "X at " + x);

            // Flat on one axis, the other two still say where it points; all three go back as they were.
            Vector3f flat = new Vector3f(2, 3, 4).setComponent(i % 3, 0);
            was.scale(flat);
            EntityTree.takeApart(was, t);
            assertTrue(was.equals(t.modelMatrix(new Matrix4f()), 1e-2f), "flat on " + i % 3 + ", X at " + x);
        }
    }

    @Test
    void aBoxColliderTurnsAsWhatIsDrawn() {
        ColliderComponent plank = new ColliderComponent(ColliderType.OBB, 4.0f, 0.3f, 0.1f);
        ColliderComponent cube = new ColliderComponent(ColliderType.AABB, 0.1f, 0.1f, 0.1f);
        for (int i = 0; i < 100; i++) {
            TransformComponent box = new TransformComponent(new Vector3f(), angles(), new Vector3f(1));
            TransformComponent end = new TransformComponent(box.modelMatrix(new Matrix4f()).transformPosition(new Vector3f(3.8f, 0, 0)));
            CollisionManifold.releaseFrame();
            assertTrue(NarrowPhase.test(1, box, plank, 2, end, cube, CollisionManifold.lease()), "turned by " + box.rotation);
        }
    }

    /** What a scene from before the order changed says is where its entities were: X, then Y, then Z. */
    @Test
    void aSceneFromBeforeLooksTheSame() {
        String entity = "{\"components\": {\"TransformComponent\": {\"rotation\": [-16.825636, 40, 20]}}%s}";
        String entities = "\"entities\": [" + entity.formatted(", \"children\": [" + entity.formatted("") + "]") + "]";
        Matrix4f old = new Matrix4f().rotateXYZ((float) Math.toRadians(-16.825636), (float) Math.toRadians(40), (float) Math.toRadians(20));

        JsonObject before = SceneLoader.parse("{" + entities + "}");
        for (int time = 0; time < 2; time++) {   // the same one read twice is not turned twice
            Registry registry = new Registry();
            SceneLoader.load(registry, before);
            for (int e = 0; e < 2; e++) {
                assertTrue(old.equals(registry.getComponent(e, TransformComponent.class).modelMatrix(new Matrix4f()), 1e-5f), "entity " + e);
            }
        }

        Registry registry = new Registry();
        SceneLoader.load(registry, SceneLoader.parse("{\"rotationOrder\": \"YXZ\", " + entities + "}"));
        assertEquals(new Vector3f(-16.825636f, 40, 20), registry.getComponent(0, TransformComponent.class).rotation);
    }

    private Vector3f angles() {
        return new Vector3f(random.nextFloat(-180, 180), random.nextFloat(-180, 180), random.nextFloat(-180, 180));
    }

    private static Matrix4f turned(float x, float y, float z) {
        return new TransformComponent(new Vector3f(), new Vector3f(x, y, z), new Vector3f(1)).modelMatrix(new Matrix4f());
    }

    /** At 90 degrees of X, the terms Y and Z are usually read from are only what rounding left there. */
    @Test
    void whatIsTakenApartLyingFlatIsNotTurned() {
        float[] left = {2e-6f, -1e-6f, 3e-6f, -2e-6f};
        for (int y = -180; y < 180; y += 30) {
            for (int z = -180; z < 180; z += 30) {
                TransformComponent t = new TransformComponent();
                t.rotation.set(90, y, z);
                Matrix4f flat = t.modelMatrix(new Matrix4f()).m01(left[0]).m11(left[1]).m20(left[2]).m22(left[3]);
                TransformComponent back = new TransformComponent();
                EntityTree.takeApart(flat, back);
                assertTrue(flat.equals(back.modelMatrix(new Matrix4f()), 1e-4f), y + ", " + z + " became " + back.rotation);
            }
        }
    }
}
