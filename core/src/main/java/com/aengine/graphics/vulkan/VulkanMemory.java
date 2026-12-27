package com.aengine.graphics.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.util.vma.VmaAllocationInfo;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.util.vma.VmaVulkanFunctions;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkImageCreateInfo;

import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.vma.Vma.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Memory for buffers and images. In Vulkan neither comes with any: it is allocated apart, from one
 * of several kinds (the GPU's own, or memory the CPU can write), and drivers allow few allocations.
 * The Vulkan Memory Allocator takes large pieces and hands out parts of them.
 */
final class VulkanMemory {

    /**
     * A buffer and its memory.
     *
     * @param handle     the buffer
     * @param allocation its memory, for the allocator
     * @param address    where the CPU writes to it, or 0 if only the GPU can
     */
    record VulkanBuffer(long handle, long allocation, long address) {}

    /**
     * An image and its memory.
     *
     * @param handle     the image
     * @param allocation its memory, for the allocator
     */
    record VulkanImage(long handle, long allocation) {}

    private final long allocator;

    VulkanMemory(VulkanInstance instance, VulkanGpu gpu) {
        try (MemoryStack stack = stackPush()) {
            VmaAllocatorCreateInfo info = VmaAllocatorCreateInfo.calloc(stack)
                .instance(instance.handle())
                .physicalDevice(gpu.physical())
                .device(gpu.device())
                .vulkanApiVersion(VK_API_VERSION_1_0)
                .pVulkanFunctions(VmaVulkanFunctions.calloc(stack).set(instance.handle(), gpu.device()));
            PointerBuffer created = stack.mallocPointer(1);
            Vk.check(vmaCreateAllocator(info, created), "creating the memory allocator");
            allocator = created.get(0);
        }
    }

    /**
     * Makes a buffer.
     *
     * @param bytes   its size
     * @param usage   what it is for, {@code VK_BUFFER_USAGE} flags
     * @param fromCpu whether the CPU writes it. Its memory is then mapped for as long as it lives, and
     *                coherent: what is written reaches the GPU without being flushed.
     */
    VulkanBuffer buffer(long bytes, int usage, boolean fromCpu) {
        try (MemoryStack stack = stackPush()) {
            VkBufferCreateInfo info = VkBufferCreateInfo.calloc(stack).sType$Default().size(bytes).usage(usage);
            VmaAllocationCreateInfo memory = VmaAllocationCreateInfo.calloc(stack).usage(VMA_MEMORY_USAGE_AUTO);
            if (fromCpu) {
                memory.flags(VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT | VMA_ALLOCATION_CREATE_MAPPED_BIT)
                      .requiredFlags(VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
            }
            LongBuffer buffer = stack.mallocLong(1);
            PointerBuffer allocation = stack.mallocPointer(1);
            VmaAllocationInfo made = VmaAllocationInfo.calloc(stack);
            Vk.check(vmaCreateBuffer(allocator, info, memory, buffer, allocation, made), "making a buffer of " + bytes + " bytes");
            return new VulkanBuffer(buffer.get(0), allocation.get(0), made.pMappedData());
        }
    }

    /**
     * Makes an image, in the GPU's memory: two-dimensional, its contents undefined.
     *
     * @param width  in pixels
     * @param height in pixels
     * @param levels how many mipmap levels, the image itself included
     * @param format a {@code VK_FORMAT}
     * @param usage  what it is for, {@code VK_IMAGE_USAGE} flags
     */
    VulkanImage image(int width, int height, int levels, int format, int usage) {
        try (MemoryStack stack = stackPush()) {
            VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
                .imageType(VK_IMAGE_TYPE_2D)
                .format(format)
                .extent(size -> size.set(width, height, 1))
                .mipLevels(levels)
                .arrayLayers(1)
                .samples(VK_SAMPLE_COUNT_1_BIT)
                .tiling(VK_IMAGE_TILING_OPTIMAL)
                .usage(usage);
            VmaAllocationCreateInfo memory = VmaAllocationCreateInfo.calloc(stack).usage(VMA_MEMORY_USAGE_AUTO);
            LongBuffer image = stack.mallocLong(1);
            PointerBuffer allocation = stack.mallocPointer(1);
            Vk.check(vmaCreateImage(allocator, info, memory, image, allocation, null), "making an image of " + width + "x" + height);
            return new VulkanImage(image.get(0), allocation.get(0));
        }
    }

    /** Destroys a buffer the GPU no longer uses. */
    void free(VulkanBuffer buffer) { vmaDestroyBuffer(allocator, buffer.handle(), buffer.allocation()); }

    /** Destroys an image the GPU no longer uses. */
    void free(VulkanImage image) { vmaDestroyImage(allocator, image.handle(), image.allocation()); }

    /** Closes the allocator. Every buffer and image must be freed already. */
    void cleanup() { vmaDestroyAllocator(allocator); }
}
