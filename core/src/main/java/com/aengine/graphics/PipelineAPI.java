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

    /**
     * Makes this the pipeline of the next draws, and its shader the one uniforms are written
     * to. Bind again after {@link GraphicsDevice#clear()}, which ends the binding.
     */
    void bind();

    /** Frees the pipeline. Its shader is not freed: whoever created it does that. */
    void cleanup();
}
