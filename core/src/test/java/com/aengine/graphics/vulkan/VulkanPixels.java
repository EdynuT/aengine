package com.aengine.graphics.vulkan;

import com.aengine.graphics.FrameBufferAPI;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/** Reads back what was drawn, which the engine itself never does. Slow: it waits for the GPU. */
public final class VulkanPixels {

    private VulkanPixels() {}

    /** Reads a frame buffer between frames: four bytes a pixel, red first, the bottom row first. */
    public static ByteBuffer read(VulkanDevice device, FrameBufferAPI from) {
        VkDevice gpu = device.gpu().device();
        long image = ((VulkanFrameBuffer) from).image();
        int bytes = from.getWidth() * from.getHeight() * 4;
        vkDeviceWaitIdle(gpu);
        VulkanBuffer copy = device.memory().buffer(bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT, true);
        try (MemoryStack stack = stackPush()) {
            LongBuffer pool = stack.mallocLong(1);
            Vk.check(vkCreateCommandPool(gpu, VkCommandPoolCreateInfo.calloc(stack).sType$Default()
                .queueFamilyIndex(device.gpu().queueFamily()), null, pool), "creating a command pool");
            PointerBuffer buffer = stack.mallocPointer(1);
            Vk.check(vkAllocateCommandBuffers(gpu, VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
                .commandPool(pool.get(0)).commandBufferCount(1), buffer), "creating a command buffer");
            VkCommandBuffer commands = new VkCommandBuffer(buffer.get(0), gpu);
            Vk.check(vkBeginCommandBuffer(commands, VkCommandBufferBeginInfo.calloc(stack).sType$Default()), "starting a copy");

            SampledImage.layout(commands, image, 0, 1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_ACCESS_MEMORY_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_READ_BIT);
            VkBufferImageCopy.Buffer whole = VkBufferImageCopy.calloc(1, stack);
            whole.imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            whole.imageExtent().set(from.getWidth(), from.getHeight(), 1);
            vkCmdCopyImageToBuffer(commands, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, copy.handle(), whole);
            SampledImage.layout(commands, image, 0, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                VK_PIPELINE_STAGE_TRANSFER_BIT, 0, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_ACCESS_SHADER_READ_BIT);

            Vk.check(vkEndCommandBuffer(commands), "ending a copy");
            Vk.check(vkQueueSubmit(device.gpu().queue(), VkSubmitInfo.calloc(stack).sType$Default()
                .pCommandBuffers(stack.pointers(commands)), VK_NULL_HANDLE), "copying an image");
            vkDeviceWaitIdle(gpu);
            vkDestroyCommandPool(gpu, pool.get(0), null);
        }
        ByteBuffer pixels = BufferUtils.createByteBuffer(bytes);
        MemoryUtil.memCopy(copy.address(), MemoryUtil.memAddress(pixels), bytes);
        device.memory().free(copy);
        return pixels;
    }
}
