package com.aengine.graphics.opengl;

import com.aengine.graphics.UniformBlock;
import com.aengine.graphics.UniformData;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL30.glBindBufferRange;
import static org.lwjgl.opengl.GL31.*;

/** The data each draw has of its own, the {@link UniformBlock#DRAW} block, streamed. */
final class OpenGLDrawData {

    private final OpenGLStream stream = new OpenGLStream(1 << 20);
    private final int alignment = glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT);

    /** Copies the data and points the block at it. */
    void push(UniformData data) {
        int offset = stream.push(MemoryUtil.memAddress(data.bytes()), data.size(), alignment);
        glBindBufferRange(GL_UNIFORM_BUFFER, UniformBlock.DRAW.ordinal(), stream.id(), offset, data.size());
    }
}
