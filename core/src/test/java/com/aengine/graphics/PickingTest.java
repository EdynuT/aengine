package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rays from the camera, and what they meet. */
class PickingTest {

    @Test
    void theCentreOfTheViewportLooksWhereTheCameraLooks() {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(60), 16f / 9f, 0.1f, 100f);
        Matrix4f view = new Matrix4f().lookAt(0, 0, 5,  0, 0, 0,  0, 1, 0);
        Vector3f origin = new Vector3f(), direction = new Vector3f();
        Picking.ray(new Matrix4f(projection).mul(view), 0.0f, 0.0f, origin, direction);

        assertEquals(0.0f, direction.x, 1e-5f);
        assertEquals(0.0f, direction.y, 1e-5f);
        assertEquals(-1.0f, direction.z, 1e-5f);
        assertEquals(5.0f - 0.1f, origin.z, 1e-4f, "it starts on the near plane");
    }

    @Test
    void aRayMeetsTheNearFaceOfABox() {
        Matrix4f model = new Matrix4f().translate(0, 0, -3);
        float t = Picking.intersectBox(model, new Vector3f(0, 0, 0), new Vector3f(0, 0, -1));
        assertEquals(2.5f, t, 1e-5f);
    }

    @Test
    void scaleAndRotationAreTheBoxs() {
        // Scaled 4 wide on X, then turned 90 degrees about Y: now 4 deep on Z.
        Matrix4f model = new Matrix4f().translate(0, 0, -10).rotateY((float) Math.toRadians(90)).scale(4, 1, 1);
        float t = Picking.intersectBox(model, new Vector3f(0, 0, 0), new Vector3f(0, 0, -1));
        assertEquals(8.0f, t, 1e-4f);
        // A ray 1 unit to the side misses it: it is only 1 wide on X now.
        assertEquals(-1.0f, Picking.intersectBox(model, new Vector3f(1, 0, 0), new Vector3f(0, 0, -1)));
    }

    @Test
    void aBoxBehindTheRayIsMissedAndOneAroundItIsHitAtZero() {
        Vector3f origin = new Vector3f(0, 0, 0), ahead = new Vector3f(0, 0, -1);
        assertEquals(-1.0f, Picking.intersectBox(new Matrix4f().translate(0, 0, 3), origin, ahead));
        assertEquals(0.0f, Picking.intersectBox(new Matrix4f(), origin, ahead));
    }

    @Test
    void aRayMeetsTheGroundAheadOfItOnly() {
        Vector3f hit = new Vector3f();
        Vector3f down = new Vector3f(0, -1, -1).normalize();
        assertTrue(Picking.intersectHorizontalPlane(new Vector3f(0, 2, 0), down, 0.0f, hit));
        assertEquals(-2.0f, hit.z, 1e-5f);
        assertFalse(Picking.intersectHorizontalPlane(new Vector3f(0, 2, 0), new Vector3f(0, 1, 0), 0.0f, hit));
        assertFalse(Picking.intersectHorizontalPlane(new Vector3f(0, 2, 0), new Vector3f(1, 0, 0), 0.0f, hit));
    }
}
