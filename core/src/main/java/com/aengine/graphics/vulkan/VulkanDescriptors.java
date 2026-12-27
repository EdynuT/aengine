package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.GlslTranslator.Sampler;
import com.aengine.graphics.vulkan.TextureTable.Texture;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Tells shaders which buffers and images to read. In OpenGL these are bound one by one to numbered
 * places. In Vulkan they are written into <em>descriptor sets</em>, and a set is bound as a whole.
 *
 * <p>A set must not change while the GPU may be reading it, so nothing is ever rewritten: what
 * changed gets a new set, from pools that belong to a frame and are emptied when it comes round
 * again.</p>
 */
final class VulkanDescriptors {

    /** What one pool holds. Going over it is an error Vulkan 1.0 need not report, so it is counted here. */
    private static final int SETS = 256, TEXTURES = 1024;

    /** One frame's pools, filled one after another. */
    private static final class Pools {
        final List<Long> all = new ArrayList<>();
        int current, sets, textures;
    }

    private final VulkanFrames frames;
    private final VkDevice device;
    private final long sceneLayout, smooth, pixelated;

    private final Pools[] pools = new Pools[VulkanFrames.COUNT];
    private long frame = -1;   // the frame the pools were last emptied for

    VulkanDescriptors(VulkanGpu gpu, VulkanFrames frames) {
        this.frames = frames;
        this.device = gpu.device();
        for (int i = 0; i < pools.length; i++) pools[i] = new Pools();
        try (MemoryStack stack = stackPush()) {
            LongBuffer created = stack.mallocLong(1);
            // Dynamic: where in the buffer is said when the set is bound, so one set serves every camera.
            VkDescriptorSetLayoutBinding.Buffer scene = VkDescriptorSetLayoutBinding.calloc(1, stack)
                .descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC)
                .descriptorCount(1)
                .stageFlags(VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT);
            VkDescriptorSetLayoutCreateInfo layout = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(scene);
            Vk.check(vkCreateDescriptorSetLayout(device, layout, null, created), "describing the scene's block");
            sceneLayout = created.get(0);

            smooth    = sampler(VK_FILTER_LINEAR, VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE, stack);
            pixelated = sampler(VK_FILTER_NEAREST, VK_SAMPLER_ADDRESS_MODE_REPEAT, stack);
        }
    }

    private long sampler(int filter, int outside, MemoryStack stack) {
        VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default()
            .magFilter(filter).minFilter(filter)
            .mipmapMode(VK_SAMPLER_MIPMAP_MODE_NEAREST)
            .maxLod(VK_LOD_CLAMP_NONE)   // every level the image has
            .addressModeU(outside).addressModeV(outside).addressModeW(outside);
        LongBuffer created = stack.mallocLong(1);
        Vk.check(vkCreateSampler(device, info, null, created), "creating a sampler");
        return created.get(0);
    }

    /** @return the sampler for frame buffers and what the engine makes: mixes neighbouring pixels, and stops at the edges */
    long smooth() { return smooth; }

    /** @return the sampler for the project's images: crisp pixels, repeated outside the edges */
    long pixelated() { return pixelated; }

    /** @return the layout of set 0, the same for every shader */
    long sceneLayout() { return sceneLayout; }

    /**
     * Makes a set 0 for this frame.
     *
     * @param buffer the buffer the scene's block is in
     * @param bytes  the block's size
     */
    long scene(long buffer, int bytes) {
        try (MemoryStack stack = stackPush()) {
            long set = allocate(sceneLayout, 0, stack);
            VkWriteDescriptorSet.Buffer write = VkWriteDescriptorSet.calloc(1, stack).sType$Default()
                .dstSet(set)
                .descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC)
                .descriptorCount(1)
                .pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack).buffer(buffer).range(bytes));
            vkUpdateDescriptorSets(device, write, null);
            return set;
        }
    }

    /**
     * Makes a set 1 for this frame.
     *
     * @param shader the shader that reads it
     * @param slots  the image in each texture slot; those the shader reads must be there
     */
    long textures(VulkanShader shader, Texture[] slots) {
        List<Sampler> samplers = shader.program().samplers();
        int count = 0;
        for (Sampler sampler : samplers) count += sampler.count();
        try (MemoryStack stack = stackPush()) {
            long set = allocate(shader.textureLayout(), count, stack);
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(samplers.size(), stack);
            for (int i = 0; i < samplers.size(); i++) {
                Sampler read = samplers.get(i);
                VkDescriptorImageInfo.Buffer images = VkDescriptorImageInfo.calloc(read.count(), stack);
                for (int slot = 0; slot < read.count(); slot++) {
                    Texture texture = slots[read.binding() + slot];
                    images.get(slot).sampler(texture.sampler()).imageView(texture.view())
                        .imageLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
                }
                writes.get(i).sType$Default()
                    .dstSet(set)
                    .dstBinding(read.binding())
                    .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(read.count())
                    .pImageInfo(images);
            }
            vkUpdateDescriptorSets(device, writes, null);
            return set;
        }
    }

    private long allocate(long layout, int textures, MemoryStack stack) {
        VkDescriptorSetAllocateInfo info = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
            .descriptorPool(poolFor(textures))
            .pSetLayouts(stack.longs(layout));
        LongBuffer set = stack.mallocLong(1);
        Vk.check(vkAllocateDescriptorSets(device, info, set), "making a descriptor set");
        return set.get(0);
    }

    /** @return a pool of this frame with room for a set of so many textures */
    private long poolFor(int textures) {
        long number = frames.number();
        Pools mine = pools[(int) (number % pools.length)];
        if (frame != number) {   // the frame has started, so the GPU is done with the one that filled them
            frame = number;
            for (long pool : mine.all) vkResetDescriptorPool(device, pool, 0);
            mine.current = mine.sets = mine.textures = 0;
        }
        if (mine.sets + 1 > SETS || mine.textures + textures > TEXTURES) {
            mine.current++;
            mine.sets = mine.textures = 0;
        }
        if (mine.current == mine.all.size()) mine.all.add(createPool());
        mine.sets++;
        mine.textures += textures;
        return mine.all.get(mine.current);
    }

    private long createPool() {
        try (MemoryStack stack = stackPush()) {
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(2, stack);
            sizes.get(0).type(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC).descriptorCount(SETS);
            sizes.get(1).type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(TEXTURES);
            VkDescriptorPoolCreateInfo info = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(SETS).pPoolSizes(sizes);
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreateDescriptorPool(device, info, null, created), "creating a descriptor pool");
            return created.get(0);
        }
    }

    /** Destroys all of it. The GPU must be idle. */
    void cleanup() {
        for (Pools each : pools) {
            for (long pool : each.all) vkDestroyDescriptorPool(device, pool, null);   // the sets go with them
        }
        vkDestroySampler(device, smooth, null);
        vkDestroySampler(device, pixelated, null);
        vkDestroyDescriptorSetLayout(device, sceneLayout, null);
    }
}
