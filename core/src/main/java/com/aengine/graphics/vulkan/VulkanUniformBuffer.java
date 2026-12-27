package com.aengine.graphics.vulkan;

import com.aengine.graphics.UniformBlock;
import com.aengine.graphics.UniformBufferAPI;
import com.aengine.graphics.UniformData;
import org.lwjgl.system.MemoryUtil;

/**
 * {@link UniformBufferAPI} on Vulkan. It has no buffer of its own: each upload is written into the
 * frame's {@link VulkanStream}, at a new place, so two cameras in one frame each keep their values.
 */
final class VulkanUniformBuffer implements UniformBufferAPI {

    private final VulkanDevice owner;

    /** @throws IllegalArgumentException for a block other than {@link UniformBlock#SCENE}: the other is pushed */
    VulkanUniformBuffer(VulkanDevice owner, UniformBlock block) {
        if (block != UniformBlock.SCENE) throw new IllegalArgumentException("Block " + block + " is pushed, not kept in a buffer.");
        this.owner = owner;
    }

    @Override
    public void upload(UniformData data) {
        owner.draws().scene(owner.frames().stream().push(MemoryUtil.memAddress(data.bytes()), data.size(), owner.gpu().uniformAlignment()),
                            data.size());
    }

    @Override
    public void cleanup() {}
}
