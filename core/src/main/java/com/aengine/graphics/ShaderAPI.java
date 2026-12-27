package com.aengine.graphics;

/**
 * A compiled and linked shader program. Create one through
 * {@link RenderContext#createShader(String, String)}, and draw with it through a
 * {@link PipelineAPI}.
 *
 * <p>Everything it reads besides vertices has a number, declared in its source:</p>
 * <pre>{@code
 * layout (std140, binding = 1) uniform Draw { mat4 u_Transform; };   // a UniformBlock
 * layout (binding = 0) uniform sampler2D u_Texture;                  // a texture slot
 * }</pre>
 *
 * <p>Blocks are those of {@link UniformBlock}: {@link UniformBufferAPI} fills what a scene
 * shares, {@link PipelineAPI#push} what each draw has. Textures are put in slots with
 * {@link TextureAPI#bind}, counted apart from the blocks; an array of samplers takes as many
 * slots as it has elements. A shader with a loose uniform, or one without a number, is refused
 * when it is created. Every method must run on the render thread.</p>
 */
public interface ShaderAPI {
    /** Deletes the program. The shader must not be used afterwards. */
    void cleanup();
}
