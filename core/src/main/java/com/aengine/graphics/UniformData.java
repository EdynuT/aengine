package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Writes the members of a shader's uniform block as the {@code std140} layout places them, so
 * callers list the values in the block's order and never count padding. Reused every frame:
 * {@link #clear()}, then one call per member.
 */
public final class UniformData {

    private final ByteBuffer bytes;
    private int size;

    /**
     * Reserves the memory, outside the Java heap.
     *
     * @param capacity the largest block it will hold, in bytes, as {@link #size()} counts them.
     *                 Writing more throws {@link IllegalStateException}
     * @throws IllegalArgumentException if the capacity is not a multiple of 16
     */
    public UniformData(int capacity) {
        // Otherwise the last members could fit while the padding after them does not.
        if (capacity % 16 != 0) {
            throw new IllegalArgumentException("A block's size is a multiple of 16 bytes, not " + capacity);
        }
        bytes = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder());
    }

    /**
     * Starts over, for the next block.
     *
     * @return this
     */
    public UniformData clear() {
        size = 0;
        return this;
    }

    /**
     * Writes a {@code mat4}.
     *
     * @param m the matrix; read, not kept
     * @return this
     */
    public UniformData mat4(Matrix4f m) {
        m.get(place(16, 64), bytes);
        return this;
    }

    /**
     * Writes a {@code vec4}.
     *
     * @param v the value; read, not kept
     * @return this
     */
    public UniformData vec4(Vector4f v) {
        v.get(place(16, 16), bytes);
        return this;
    }

    /**
     * Writes a {@code vec3}. It starts where a {@code vec4} would, but a {@code float} after it
     * fits in the fourth place.
     *
     * @param v the value; read, not kept
     * @return this
     */
    public UniformData vec3(Vector3f v) {
        v.get(place(16, 12), bytes);
        return this;
    }

    /**
     * Writes a {@code vec2}.
     *
     * @param v the value; read, not kept
     * @return this
     */
    public UniformData vec2(Vector2f v) {
        v.get(place(8, 8), bytes);
        return this;
    }

    /**
     * Writes a {@code float}.
     *
     * @param value the value
     * @return this
     */
    public UniformData number(float value) {
        bytes.putFloat(place(4, 4), value);
        return this;
    }

    /** @return the block's size so far, in bytes: a multiple of 16, as a block's is */
    public int size() { return align(size, 16); }

    /** @return the memory, from the start to {@link #size()}; valid until the next write */
    public ByteBuffer bytes() { return bytes.limit(size()).position(0); }

    /** Reserves the next member's place and returns where it starts. */
    private int place(int alignment, int length) {
        int start = align(size, alignment);
        // Checked here because JOML writes through raw memory: past the end it would not fail.
        if (start + length > bytes.capacity()) {
            throw new IllegalStateException("A block of " + bytes.capacity() + " bytes has no room for "
                + length + " more at " + start);
        }
        bytes.clear();
        size = start + length;
        return start;
    }

    private static int align(int offset, int alignment) { return (offset + alignment - 1) / alignment * alignment; }
}
