package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Where {@link UniformData} places each member, against the std140 rules. */
class UniformDataTest {

    private final UniformData data = new UniformData(128);

    private float at(int offset) { return data.bytes().getFloat(offset); }

    @Test
    void aFloatFillsTheVec3sFourthPlace() {
        data.vec3(new Vector3f(1, 2, 3)).number(4).vec4(new Vector4f(5, 6, 7, 8));
        assertEquals(3, at(8));
        assertEquals(4, at(12));
        assertEquals(5, at(16));
        assertEquals(32, data.size());
    }

    @Test
    void vectorsSkipToTheirAlignment() {
        data.number(1).vec2(new Vector2f(2, 3)).number(4).vec3(new Vector3f(5, 6, 7));
        assertEquals(1, at(0));
        assertEquals(2, at(8));
        assertEquals(4, at(16));
        assertEquals(5, at(32));
    }

    @Test
    void aMatrixIsWrittenColumnByColumn() {
        data.number(9).mat4(new Matrix4f().translation(1, 2, 3));
        assertEquals(1, at(16));             // first column, after the padding
        assertEquals(1, at(16 + 12 * 4));    // the translation is the last column
        assertEquals(3, at(16 + 14 * 4));
        assertEquals(80, data.size());
    }

    @Test
    void theSizeIsAMultipleOf16() {
        data.vec2(new Vector2f());
        assertEquals(16, data.size());
        assertEquals(16, data.bytes().remaining());
    }

    @Test
    void clearingStartsOverAndLargerDataFitsAfterSmaller() {
        data.number(1);
        data.bytes();                        // narrows the view to 16 bytes
        data.clear().mat4(new Matrix4f()).vec4(new Vector4f(7));
        assertEquals(7, at(64));
        assertEquals(80, data.size());
    }

    @Test
    void theSceneBlockTakes80Bytes() {
        UniformData scene = new UniformData(80);
        scene.mat4(new Matrix4f()).vec3(new Vector3f(1, 2, 3)).number(4);
        assertEquals(80, scene.size());
        assertEquals(1, scene.bytes().getFloat(64));
        assertEquals(4, scene.bytes().getFloat(76));    // beside the vec3, not after padding
    }

    @Test
    void aCapacityThatIsNotAMultipleOf16IsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new UniformData(20));
    }

    @Test
    void writingPastTheCapacityFails() {
        UniformData small = new UniformData(16);
        assertThrows(RuntimeException.class, () -> small.mat4(new Matrix4f()));
    }
}
