package com.aengine.graphics.vulkan;

import com.aengine.graphics.PipelineAPI;
import com.aengine.graphics.ShaderAPI;
import com.aengine.graphics.vulkan.GlslTranslator.Program;
import com.aengine.graphics.vulkan.GlslTranslator.Sampler;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPushConstantRange;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.shaderc.Shaderc.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * {@link ShaderAPI} on Vulkan. A driver takes no text, only <em>SPIR-V</em>, which shaderc makes
 * from the shader once {@link GlslTranslator} has rewritten it.
 *
 * <p>A <em>pipeline layout</em> goes with the code: which descriptor sets and push constants it
 * reads. The first set and the push constants are the same in every shader, so what was bound for
 * one still holds when the next pipeline is bound.</p>
 */
final class VulkanShader implements ShaderAPI {

    /**
     * shaderc's compiler, 0 until the first shader. Kept because each new one prepares GLSL's
     * built-in functions again, about 45 ms: the editor's six stages took 300 ms, and take 70.
     */
    private static long compiler;

    private final VulkanDevice owner;
    private final Program program;
    private final long vertexModule, fragmentModule, textureLayout, pipelineLayout;

    /**
     * Compiles a shader.
     *
     * @param owner          the device to make it on
     * @param vertexSource   the vertex stage, as the engine writes it
     * @param fragmentSource the fragment stage
     * @throws IllegalArgumentException if the translator refuses it
     * @throws IllegalStateException    if it does not compile
     */
    VulkanShader(VulkanDevice owner, String vertexSource, String fragmentSource) {
        this.owner = owner;
        program = GlslTranslator.translate(vertexSource, fragmentSource);
        VkDevice device = owner.gpu().device();
        vertexModule   = module(device, compile(program.vertex(), true));
        fragmentModule = module(device, compile(program.fragment(), false));
        textureLayout  = program.samplers().isEmpty() ? VK_NULL_HANDLE : textureLayout(device);
        pipelineLayout = pipelineLayout(device);
    }

    /**
     * Compiles one stage. Needs no GPU.
     *
     * @param source GLSL for Vulkan
     * @param vertex whether it is the vertex stage, or else the fragment one
     * @return the SPIR-V, to be freed with {@link MemoryUtil#memFree}
     * @throws IllegalStateException with the compiler's messages, if there is a mistake in it
     */
    static ByteBuffer compile(String source, boolean vertex) {
        if (compiler == 0) compiler = shaderc_compiler_initialize();
        long options = shaderc_compile_options_initialize();
        shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_0);
        long result = shaderc_compile_into_spv(compiler, source, vertex ? shaderc_vertex_shader : shaderc_fragment_shader,
            vertex ? "vertex" : "fragment", "main", options);
        try {
            if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) {
                throw new IllegalStateException("Shader error:\n" + shaderc_result_get_error_message(result));
            }
            ByteBuffer code = shaderc_result_get_bytes(result);
            return MemoryUtil.memAlloc(code.remaining()).put(code).flip();   // the result's own goes with it
        } finally {
            shaderc_result_release(result);
            shaderc_compile_options_release(options);
        }
    }

    /** Frees the compiler, if there is one. The next shader makes another. */
    static void releaseCompiler() {
        if (compiler != 0) shaderc_compiler_release(compiler);
        compiler = 0;
    }

    private static long module(VkDevice device, ByteBuffer code) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer created = stack.mallocLong(1);
            VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code);
            Vk.check(vkCreateShaderModule(device, info, null, created), "loading a shader");
            return created.get(0);
        } finally {
            MemoryUtil.memFree(code);
        }
    }

    private long textureLayout(VkDevice device) {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(program.samplers().size(), stack);
            for (int i = 0; i < bindings.capacity(); i++) {
                Sampler sampler = program.samplers().get(i);
                bindings.get(i)
                    .binding(sampler.binding())
                    .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(sampler.count())
                    .stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
            }
            LongBuffer created = stack.mallocLong(1);
            VkDescriptorSetLayoutCreateInfo info = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(bindings);
            Vk.check(vkCreateDescriptorSetLayout(device, info, null, created), "describing a shader's textures");
            return created.get(0);
        }
    }

    private long pipelineLayout(VkDevice device) {
        try (MemoryStack stack = stackPush()) {
            long scene = owner.descriptors().sceneLayout();
            VkPushConstantRange.Buffer draw = VkPushConstantRange.calloc(1, stack)
                .stageFlags(VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT)
                .size(PipelineAPI.MAX_PUSH_BYTES);
            VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                .pSetLayouts(textureLayout == VK_NULL_HANDLE ? stack.longs(scene) : stack.longs(scene, textureLayout))
                .pPushConstantRanges(draw);
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreatePipelineLayout(device, info, null, created), "describing a shader");
            return created.get(0);
        }
    }

    Program program()       { return program; }
    long vertexModule()     { return vertexModule; }
    long fragmentModule()   { return fragmentModule; }
    long textureLayout()    { return textureLayout; }
    long pipelineLayout()   { return pipelineLayout; }

    @Override
    public void cleanup() {
        owner.frames().retire(() -> {
            VkDevice device = owner.gpu().device();
            vkDestroyPipelineLayout(device, pipelineLayout, null);
            vkDestroyDescriptorSetLayout(device, textureLayout, null);   // nothing happens for a null one
            vkDestroyShaderModule(device, vertexModule, null);
            vkDestroyShaderModule(device, fragmentModule, null);
        });
    }
}
