package com.aengine.graphics;

/**
 * The memory on the GPU behind a {@link UniformBlock}, read by every shader that declares it.
 * Create one through {@link RenderContext#createUniformBuffer}; every method must run on the
 * render thread.
 */
public interface UniformBufferAPI {

    /**
     * Replaces the contents, for the draws that follow. Meant for once a frame; data that
     * changes with each draw goes through {@link PipelineAPI#push}. The contents last until the
     * frame ends: upload them again in the next.
     *
     * @param data the block's members, in order; read, not kept
     */
    void upload(UniformData data);

    /** Frees the buffer. It must not be used afterwards. */
    void cleanup();
}
