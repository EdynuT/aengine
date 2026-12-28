package com.aengine.editor.handles;

import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.graphics.Camera;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandleMathTest {

    private final Camera camera = Camera.perspective(90, 1, 0.1f, 100);   // at 0, looking along -Z
    private final Vector4f line = new Vector4f();

    private boolean segment(Vector3f from, Vector3f to) { return HandleMath.segment(camera.getViewProjection(), from, to, line); }

    @Test
    void aLineInFrontIsWhereItIsSeen() {
        assertTrue(segment(new Vector3f(-1, 0, -2), new Vector3f(1, 1, -2)));
        assertEquals(0, line.distance(new Vector4f(-0.5f, 0, 0.5f, 0.5f)), 1e-4f);
    }

    @Test
    void aLineThatPassesTheCameraIsCutThere() {
        assertTrue(segment(new Vector3f(0.5f, 0, -1), new Vector3f(0.5f, 0, 5)));
        assertEquals(0.5f, line.x, 1e-4f);
        assertTrue(line.z > 0.9f && line.z < 1.5f, "it leaves by its own side, and no farther than needed: " + line.z);
        assertEquals(0, line.w, 1e-4f);
    }

    @Test
    void whatIsBehindOrBesideIsNotThere() {
        assertFalse(segment(new Vector3f(0, 0, 1), new Vector3f(3, 0, 5)));
        assertFalse(segment(new Vector3f(50, 0, -1), new Vector3f(60, 3, -1)));
    }

    @Test
    void withoutPerspectiveItIsTheSame() {
        camera.setOrthographic(10, 1, -100, 100);
        assertTrue(segment(new Vector3f(-2.5f, 0, 50), new Vector3f(2.5f, 5, -50)));
        assertEquals(0, line.distance(new Vector4f(-0.5f, 0, 0.5f, 1)), 1e-4f);
    }
}
