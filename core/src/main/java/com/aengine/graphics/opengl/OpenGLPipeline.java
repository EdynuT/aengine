package com.aengine.graphics.opengl;

import com.aengine.graphics.PipelineAPI;
import com.aengine.graphics.PipelineDescription;
import com.aengine.graphics.UniformData;

/**
 * The OpenGL {@link PipelineAPI}. OpenGL has no such object, only global switches, so this
 * keeps the description and {@link OpenGLDevice} sets the switches when it is bound.
 */
public final class OpenGLPipeline implements PipelineAPI {

    final PipelineDescription description;
    final OpenGLShader shader;
    private final OpenGLDevice device;

    /**
     * Creates the pipeline; nothing happens on the GPU until it is bound.
     *
     * @param device      the device it draws on
     * @param description the state; its shader must be an {@link OpenGLShader}
     */
    public OpenGLPipeline(OpenGLDevice device, PipelineDescription description) {
        this.device = device;
        this.description = description;
        this.shader = (OpenGLShader) description.shader();
    }

    @Override
    public void bind() { device.bind(this); }

    @Override
    public void push(UniformData data) {
        if (data.size() > MAX_PUSH_BYTES) {
            throw new IllegalArgumentException("A draw can be given " + MAX_PUSH_BYTES + " bytes; got " + data.size());
        }
        device.drawData().push(data);
    }

    /** Nothing to free: the pipeline holds no GPU object of its own. */
    @Override
    public void cleanup() {}
}
