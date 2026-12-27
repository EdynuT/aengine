package com.aengine.graphics.vulkan;

import com.aengine.graphics.CullMode;
import com.aengine.graphics.PipelineAPI;
import com.aengine.graphics.PipelineDescription;
import com.aengine.graphics.UniformData;
import com.aengine.graphics.VertexAttribute;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.LongBuffer;
import java.util.List;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * {@link PipelineAPI} on Vulkan, where it is a real object: the shader compiled for the GPU with
 * all of its state already known, so changing it costs nothing while drawing. What OpenGL sets one
 * switch at a time is all here.
 *
 * <p>It is made for one {@link PassKind}, and the engine's descriptions do not say which, so each
 * kind's is made the first time it is drawn with there. The size drawn at is left out of it
 * ({@code VK_DYNAMIC_STATE}), or every resize would mean new pipelines.</p>
 */
final class VulkanPipeline implements PipelineAPI {

    private final VulkanDevice owner;
    private final PipelineDescription description;
    private final VulkanShader shader;
    private final long[] made = new long[PassKind.values().length];

    VulkanPipeline(VulkanDevice owner, PipelineDescription description) {
        this.owner = owner;
        this.description = description;
        this.shader = (VulkanShader) description.shader();
    }

    VulkanShader shader() { return shader; }

    /** @return whether drawing is limited to the rectangle the engine set */
    boolean scissor() { return description.scissor(); }

    /** @return the pipeline for one kind of pass, made now if this is its first use */
    long handle(PassKind kind) {
        if (made[kind.ordinal()] == VK_NULL_HANDLE) made[kind.ordinal()] = make(kind);
        return made[kind.ordinal()];
    }

    private long make(PassKind kind) {
        try (MemoryStack stack = stackPush()) {
            // aengine_Up, which the translated vertex shader multiplies Y by.
            VkSpecializationInfo up = VkSpecializationInfo.calloc(stack)
                .pMapEntries(VkSpecializationMapEntry.calloc(1, stack).size(Float.BYTES))
                .pData(stack.malloc(Float.BYTES).putFloat(0, kind.up));
            VkPipelineShaderStageCreateInfo.Buffer stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);
            stages.get(0).sType$Default().stage(VK_SHADER_STAGE_VERTEX_BIT).module(shader.vertexModule())
                .pName(stack.UTF8("main")).pSpecializationInfo(up);
            stages.get(1).sType$Default().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(shader.fragmentModule())
                .pName(stack.UTF8("main"));

            VkPipelineInputAssemblyStateCreateInfo triangles = VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default()
                .topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST);
            VkPipelineViewportStateCreateInfo size = VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default()
                .viewportCount(1).scissorCount(1);
            VkPipelineDynamicStateCreateInfo later = VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
                .pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR));
            VkPipelineRasterizationStateCreateInfo raster = VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
                .polygonMode(VK_POLYGON_MODE_FILL)
                .cullMode(cull(description.cull()))
                .frontFace(kind.frontFace)
                .lineWidth(1.0f);
            VkPipelineMultisampleStateCreateInfo samples = VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default()
                .rasterizationSamples(VK_SAMPLE_COUNT_1_BIT);

            VkPipelineDepthStencilStateCreateInfo depth = null;   // the window has no depth buffer
            if (kind.depth) {
                depth = VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
                    .depthTestEnable(description.depth())
                    .depthWriteEnable(description.depth())
                    .depthCompareOp(VK_COMPARE_OP_LESS);
            }

            VkPipelineColorBlendAttachmentState.Buffer blend = VkPipelineColorBlendAttachmentState.calloc(1, stack)
                .blendEnable(description.blend())
                .srcColorBlendFactor(VK_BLEND_FACTOR_SRC_ALPHA).dstColorBlendFactor(VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA)
                // Alpha adds up instead of mixing, so what is opaque stays so under something see-through.
                .srcAlphaBlendFactor(VK_BLEND_FACTOR_ONE).dstAlphaBlendFactor(VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA)
                .colorBlendOp(VK_BLEND_OP_ADD).alphaBlendOp(VK_BLEND_OP_ADD)
                .colorWriteMask(VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT);
            VkPipelineColorBlendStateCreateInfo blending = VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default()
                .pAttachments(blend);

            VkGraphicsPipelineCreateInfo.Buffer info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default()
                .pStages(stages)
                .pVertexInputState(vertexInput(description.layout(), stack))
                .pInputAssemblyState(triangles)
                .pViewportState(size)
                .pRasterizationState(raster)
                .pMultisampleState(samples)
                .pDepthStencilState(depth)
                .pColorBlendState(blending)
                .pDynamicState(later)
                .layout(shader.pipelineLayout())
                .renderPass(owner.renderPass(kind));
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreateGraphicsPipelines(owner.gpu().device(), VK_NULL_HANDLE, info, null, created), "creating a pipeline");
            return created.get(0);
        }
    }

    /** One buffer of interleaved vertices; attribute {@code i} is shader location {@code i}. */
    private static VkPipelineVertexInputStateCreateInfo vertexInput(List<VertexAttribute> layout, MemoryStack stack) {
        VkVertexInputAttributeDescription.Buffer attributes = VkVertexInputAttributeDescription.calloc(layout.size(), stack);
        int stride = 0;
        for (int location = 0; location < layout.size(); location++) {
            attributes.get(location).location(location).format(format(layout.get(location))).offset(stride);
            stride += layout.get(location).slots * Integer.BYTES;
        }
        return VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default()
            .pVertexBindingDescriptions(VkVertexInputBindingDescription.calloc(1, stack).stride(stride))
            .pVertexAttributeDescriptions(attributes);
    }

    private static int format(VertexAttribute attribute) {
        return switch (attribute) {
            case FLOAT1 -> VK_FORMAT_R32_SFLOAT;
            case FLOAT2 -> VK_FORMAT_R32G32_SFLOAT;
            case FLOAT3 -> VK_FORMAT_R32G32B32_SFLOAT;
            case FLOAT4 -> VK_FORMAT_R32G32B32A32_SFLOAT;
            case RGBA8  -> VK_FORMAT_R8G8B8A8_UNORM;   // four bytes, read as 0 to 1
        };
    }

    private static int cull(CullMode mode) {
        return switch (mode) {
            case NONE  -> VK_CULL_MODE_NONE;
            case BACK  -> VK_CULL_MODE_BACK_BIT;
            case FRONT -> VK_CULL_MODE_FRONT_BIT;
        };
    }

    @Override
    public void bind() { owner.draws().bind(this); }

    @Override
    public void push(UniformData data) {
        if (data.size() > MAX_PUSH_BYTES) {
            throw new IllegalArgumentException("A draw can be given " + MAX_PUSH_BYTES + " bytes; got " + data.size());
        }
        owner.draws().push(data);
    }

    @Override
    public void cleanup() {
        owner.frames().retire(() -> {
            for (long pipeline : made) vkDestroyPipeline(owner.gpu().device(), pipeline, null);   // unmade ones are null, and skipped
        });
    }
}
