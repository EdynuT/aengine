package com.aengine.graphics;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The built-in cube's geometry, checked without a window. */
class PrimitivesTest {

    private static Vector3f at(float[] v, int vertex, int offset) {
        int i = vertex * Primitives.STRIDE + offset;
        return new Vector3f(v[i], v[i + 1], v[i + 2]);
    }

    @Test
    void theCubeHasFourVerticesAFaceAndTwoTrianglesAFace() {
        Primitives.MeshData cube = Primitives.cube();
        assertEquals(24 * Primitives.STRIDE, cube.vertices().length);
        assertEquals(36, cube.indices().length);
        for (int index : cube.indices()) assertTrue(index >= 0 && index < 24);
    }

    @Test
    void everyCornerIsOnTheUnitCubeAndEveryNormalIsAUnitAxis() {
        float[] v = Primitives.cube().vertices();
        for (int vertex = 0; vertex < 24; vertex++) {
            Vector3f p = at(v, vertex, 0), n = at(v, vertex, 3);
            assertEquals(0.5f, Math.abs(p.x)); assertEquals(0.5f, Math.abs(p.y)); assertEquals(0.5f, Math.abs(p.z));
            assertEquals(1.0f, n.length(), 1e-6f);
            // The corner lies on the face its normal names.
            assertEquals(0.5f, p.dot(n), 1e-6f);
        }
    }

    @Test
    void everyTriangleIsCounterClockwiseSeenFromOutside() {
        counterClockwise(Primitives.cube());
        counterClockwise(Primitives.plane());
    }

    private static void counterClockwise(Primitives.MeshData mesh) {
        float[] v = mesh.vertices();
        int[] idx = mesh.indices();
        for (int t = 0; t < idx.length; t += 3) {
            Vector3f a = at(v, idx[t], 0), b = at(v, idx[t + 1], 0), c = at(v, idx[t + 2], 0);
            Vector3f faceNormal = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
            Vector3f stored = at(v, idx[t], 3);
            assertTrue(faceNormal.dot(stored) > 0, "triangle " + t / 3 + " faces outwards");
        }
    }
}
