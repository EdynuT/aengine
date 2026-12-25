package com.aengine.graphics.opengl;

import com.aengine.graphics.UniformBlock;
import com.aengine.graphics.UniformBufferAPI;
import com.aengine.graphics.UniformData;

import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER;

/** The OpenGL {@link UniformBufferAPI}: a uniform buffer object on its block's binding point. */
public final class OpenGLUniformBuffer implements UniformBufferAPI {

    private final int id = glGenBuffers();
    private final int slot;

    /**
     * Creates the buffer, empty until the first {@link #upload}.
     *
     * @param block the block it is read as
     */
    public OpenGLUniformBuffer(UniformBlock block) { slot = block.ordinal(); }

    @Override
    public void upload(UniformData data) {
        glBindBufferBase(GL_UNIFORM_BUFFER, slot, id);
        // New storage rather than writing over the old: draws already issued may still be
        // reading it, and the driver would have to wait for them.
        glBufferData(GL_UNIFORM_BUFFER, data.bytes(), GL_STREAM_DRAW);
    }

    @Override
    public void cleanup() { glDeleteBuffers(id); }
}
