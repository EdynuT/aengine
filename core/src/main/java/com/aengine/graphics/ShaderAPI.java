package com.aengine.graphics;

/**
 * A compiled and linked shader program. Create one through
 * {@link RenderContext#createShader(String, String)}, and draw with it through a
 * {@link PipelineAPI}.
 *
 * <p>Its data arrives in the blocks of {@link UniformBlock}: {@link UniformBufferAPI} for what
 * a scene shares, {@link PipelineAPI#push} for what each draw has. Every method must run on the
 * GL thread.</p>
 */
public interface ShaderAPI {
    /**
     * Chooses the texture slot a sampler reads. Kept by the program, so once after creating it
     * is enough; a pipeline of this shader must be bound. A name that does not exist, or that
     * the compiler removed because it is unused, is logged once and ignored.
     *
     * @param name  sampler name as written in the shader; array elements as {@code "u_Name[3]"}
     * @param slot  the texture slot
     */
    void setSampler(String name, int slot);

    /** Deletes the program. The shader must not be used afterwards. */
    void cleanup();
}
