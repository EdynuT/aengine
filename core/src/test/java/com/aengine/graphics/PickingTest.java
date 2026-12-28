package com.aengine.graphics;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;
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

    /** A square of 4 by 1, turned 90 degrees, is 1 by 4: what is clicked is what is seen. */
    @Test
    void aQuadTurnedIsPickedWhereItIsDrawn() {
        Matrix4f model = new Matrix4f().translate(10, 0, 0).rotateZ((float) Math.toRadians(90)).scale(4, 1, 1);
        assertTrue(Picking.isInQuad(model, 10, 1.9f));
        assertFalse(Picking.isInQuad(model, 11.9f, 0));
        assertFalse(Picking.isInQuad(new Matrix4f().rotateY((float) Math.toRadians(90)), 0, 0), "seen from its edge");
        assertTrue(Picking.isInQuad(new Matrix4f().scale(-2, 1, 1), 0.9f, 0), "mirrored");
    }

    @Test
    void aChildIsPickedWhereItsParentPutsIt() {
        Registry registry = new Registry();
        int parent = registry.createEntity(), child = registry.createEntity();
        EntityTree.put(registry, child, parent);
        registry.addComponent(parent, new TransformComponent(new Vector3f(10, 0, 0), new Vector3f(0, 0, 90), new Vector3f(2)));
        registry.addComponent(child, new TransformComponent(new Vector3f(3, 0, 0)));
        Matrix4f place = EntityTree.world(registry, child, new Matrix4f());
        assertTrue(Picking.isInQuad(place, 10, 6));
        assertFalse(Picking.isInQuad(place, 3, 0));
        assertEquals(4, Picking.intersectBox(place, new Vector3f(10, 6, 5), new Vector3f(0, 0, -1)), 1e-4f);
    }

    @Test
    void anOutlineIsAsWideInTheWorldWhateverTheScale() {
        Matrix4f model = new Matrix4f().translate(1, 2, 3).rotateXYZ(1, 2, 3).scale(-4, 0.5f, 0);
        Matrix4f grown = Renderer3D.grown(model, 0.1f, new Matrix4f());
        Vector3f scale = grown.getScale(new Vector3f());
        assertEquals(4.2f, scale.x, 1e-5f);
        assertEquals(0.7f, scale.y, 1e-5f);
        assertEquals(0.2f, scale.z, 1e-5f);
        assertTrue(Renderer3D.grown(new Matrix4f().scale(-4, 1, 1), 0.1f, new Matrix4f()).determinant3x3() > 0, "its far side is still the far one");
        assertTrue(grown.isFinite() && Renderer3D.grown(new Matrix4f().scale(0), 0.1f, new Matrix4f()).isFinite());
        assertEquals(1, grown.m30());
    }
}
