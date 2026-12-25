package com.aengine.graphics.opengl;

import com.aengine.graphics.UniformBlock;
import com.aengine.graphics.UniformData;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;

/**
 * The data each draw has of its own, the {@link UniformBlock#DRAW} block: one large buffer
 * filled a slice per push. A slice is never written twice, so no draw waits for an earlier one;
 * when the buffer is full it gets new storage, and the driver frees the old once it is drawn.
 */
final class OpenGLDrawData {

    private static final int CAPACITY = 1 << 20;

    private final int id = glGenBuffers();
    private final int alignment = glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT);
    private int next = CAPACITY;   // full, so the first push makes the storage

    /** Copies the data into the next slice and points the block at it. */
    void push(UniformData data) {
        int size = data.size();
        glBindBuffer(GL_UNIFORM_BUFFER, id);
        if (next + size > CAPACITY) {
            glBufferData(GL_UNIFORM_BUFFER, CAPACITY, GL_STREAM_DRAW);
            next = 0;
        }
        // Mapped without waiting, as nothing reads this slice yet. glBufferSubData would be
        // simpler, but was ten times slower for a frame of 3000 draws on an AMD card (Mesa).
        long slice = nglMapBufferRange(GL_UNIFORM_BUFFER, next, size,
            GL_MAP_WRITE_BIT | GL_MAP_INVALIDATE_RANGE_BIT | GL_MAP_UNSYNCHRONIZED_BIT);
        if (slice != 0) MemoryUtil.memCopy(MemoryUtil.memAddress(data.bytes()), slice, size);
        glUnmapBuffer(GL_UNIFORM_BUFFER);
        glBindBufferRange(GL_UNIFORM_BUFFER, UniformBlock.DRAW.ordinal(), id, next, size);
        next += (size + alignment - 1) / alignment * alignment;
    }
}
