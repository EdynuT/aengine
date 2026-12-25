package com.aengine.graphics;

/**
 * A shader together with all the state its draws need, built once from a
 * {@link PipelineDescription} and bound whole. Create one through
 * {@link RenderContext#createPipeline}.
 *
 * <p>Binding replaces every setting of the pipeline bound before, so a pass never inherits
 * state from another nor has anything to restore. Every method must run on the render
 * thread.</p>
 */
public interface PipelineAPI {

    /** The most {@link #push} takes, in bytes: what every Vulkan device is sure to accept. */
    int MAX_PUSH_BYTES = 128;

    /**
     * Makes this the pipeline of the next draws. Only inside a pass, and lasts
     * until it ends.
     *
     * @throws IllegalStateException outside a pass
     */
    void bind();

    /**
     * Gives the next draws the data that is theirs alone, the shader's
     * {@link UniformBlock#DRAW} block: a transform, a colour. Stays until the next push; push
     * again after binding another pipeline. This one must be bound.
     *
     * @param data the block's members, in order, at most {@link #MAX_PUSH_BYTES}; read, not kept
     * @throws IllegalArgumentException if the data is larger than that
     */
    void push(UniformData data);

    /** Frees the pipeline. Its shader is not freed: whoever created it does that. */
    void cleanup();
}
