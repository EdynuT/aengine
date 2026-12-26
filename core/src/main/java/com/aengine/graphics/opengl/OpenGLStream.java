package com.aengine.graphics.opengl;

import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.GL_COPY_WRITE_BUFFER;

/**
 * A buffer for data that lasts a draw or a frame: filled a slice per push, and no slice is
 * written twice, so no draw waits for an earlier one nor loses its data to a later one. When it
 * is full it gets new storage, and the driver frees the old once it is drawn.
 */
final class OpenGLStream {

    private final int id = glGenBuffers();
    private final int capacity;
    private int next;

    /**
     * Reserves the storage.
     *
     * @param capacity in bytes; at least the largest push, and a few of them to be worth it
     */
    OpenGLStream(int capacity) {
        this.capacity = capacity;
        renew();
    }

    /**
     * Copies data into the next slice.
     *
     * @param address   where the data is, off-heap
     * @param size      its size in bytes
     * @param alignment what the slice's offset must be a multiple of
     * @return the slice's offset, in bytes
     */
    int push(long address, int size, int alignment) {
        if (size > capacity) {
            throw new IllegalArgumentException("A stream of " + capacity + " bytes was given " + size);
        }
        int offset = (next + alignment - 1) / alignment * alignment;
        if (offset + size > capacity) {
            renew();
            offset = 0;
        }
        glBindBuffer(GL_COPY_WRITE_BUFFER, id);
        // Mapped without waiting, as nothing reads this slice yet. glBufferSubData would be
        // simpler, but was ten times slower for a frame of 3000 draws on an AMD card (Mesa).
        long slice = nglMapBufferRange(GL_COPY_WRITE_BUFFER, offset, size,
            GL_MAP_WRITE_BIT | GL_MAP_INVALIDATE_RANGE_BIT | GL_MAP_UNSYNCHRONIZED_BIT);
        if (slice != 0) MemoryUtil.memCopy(address, slice, size);
        glUnmapBuffer(GL_COPY_WRITE_BUFFER);
        next = offset + size;
        return offset;
    }

    /** Takes new storage under the same name, so whatever refers to the buffer still does. */
    private void renew() {
        // A target no draw reads from: binding there disturbs neither meshes nor blocks.
        glBindBuffer(GL_COPY_WRITE_BUFFER, id);
        glBufferData(GL_COPY_WRITE_BUFFER, capacity, GL_STREAM_DRAW);
        next = 0;
    }

    /** @return the buffer object */
    int id() { return id; }

    void cleanup() { glDeleteBuffers(id); }
}
