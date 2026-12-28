package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A camera placed by an entity's matrix, and one whose projection changes. */
class CameraTest {

    private final Camera camera = Camera.perspective(60, 1, 0.1f, 100);

    /** Where a point of the world falls on the screen, from -1 to 1. */
    private Vector3f seen(float x, float y, float z) {
        Vector4f at = camera.getViewProjection().transform(new Vector4f(x, y, z, 1));
        return new Vector3f(at.x / at.w, at.y / at.w, at.z / at.w);
    }

    private static void near(float x, float y, Vector3f at) {
        assertEquals(x, at.x, 1e-4f);
        assertEquals(y, at.y, 1e-4f);
    }

    @Test
    void aCameraLooksAlongItsEntitysMinusZ() {
        camera.setWorld(new Matrix4f().translate(1, 2, 3));
        near(0, 0, seen(1, 2, -7));
        assertEquals(new Vector3f(1, 2, 3), camera.getPosition());
        camera.setWorld(new Matrix4f().translate(1, 2, 3).rotateY((float) Math.toRadians(90)));
        near(0, 0, seen(-9, 2, 3));
        assertTrue(seen(-9, 3, 3).y > 0, "up stays up");
    }

    @Test
    void aTiltedCameraRolls() {
        camera.setWorld(new Matrix4f().rotateZ((float) Math.toRadians(90)));
        assertTrue(seen(0, 1, -10).x > 0.1f, "what is above is at its right");
        assertEquals(0, seen(0, 1, -10).y, 1e-4f);
    }

    @Test
    void aParentsScaleDoesNotReachTheCamera() {
        camera.setWorld(new Matrix4f().translate(1, 2, 3).rotateY(0.5f));
        Vector3f plain = seen(-2, 3, -9);
        camera.setWorld(new Matrix4f().translate(1, 2, 3).rotateY(0.5f).scale(4, 0.5f, 2));
        assertEquals(0, plain.distance(seen(-2, 3, -9)), 1e-4f);
    }

    @Test
    void aCameraFlattenedToNothingStillSees() {
        camera.setWorld(new Matrix4f().translate(1, 2, 3).scale(0));
        near(0, 0, seen(1, 2, -7));
        assertTrue(camera.getViewProjection().isFinite());
    }

    @Test
    void theProjectionChangesInPlace() {
        assertFalse(camera.isOrthographic());
        camera.setOrthographic(10, 2, -100, 100);
        assertTrue(camera.isOrthographic());
        near(1, 1, seen(10, 5, 50));
        near(1, 1, seen(10, 5, -50));
        camera.setPerspective(90, 1, 0.1f, 100);
        assertFalse(camera.isOrthographic());
        near(1, 1, seen(5, 5, -5));
    }
}
