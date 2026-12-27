package com.aengine.graphics.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkFenceCreateInfo;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSubmitInfo;

import java.nio.IntBuffer;
import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Hands frames to the GPU. Drawing in Vulkan is writing commands into a buffer, which the GPU
 * runs later, so the next frame can be written while the last is drawn. Two are kept: with one,
 * the CPU and the GPU would wait for each other; with more, what the player sees would lag.
 *
 * <p>Two things keep them in order. A <em>fence</em> tells the CPU that the GPU has finished a
 * frame, so its command buffer may be written again. A <em>semaphore</em> orders work within the
 * GPU: draw after the window lets go of the image, show it after it is drawn.</p>
 */
final class VulkanFrames {

    private static final int COUNT = 2;

    /** How long to wait for an image, in nanoseconds. A hidden window may never give one. */
    private static final long ACQUIRE_TIMEOUT = 100_000_000L;

    private final VulkanGpu gpu;
    private final VkDevice device;
    private final long commandPool;

    private final VkCommandBuffer[] commands = new VkCommandBuffer[COUNT];
    private final long[] finished = new long[COUNT];   // fences
    private final long[] acquired = new long[COUNT];   // semaphores
    private int current;

    VulkanFrames(VulkanGpu gpu) {
        this.gpu = gpu;
        this.device = gpu.device();
        try (MemoryStack stack = stackPush()) {
            LongBuffer created = stack.mallocLong(1);
            VkCommandPoolCreateInfo pool = VkCommandPoolCreateInfo.calloc(stack).sType$Default()
                .flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT)   // each buffer is written again on its own
                .queueFamilyIndex(gpu.queueFamily());
            Vk.check(vkCreateCommandPool(device, pool, null, created), "creating the command pool");
            commandPool = created.get(0);

            PointerBuffer buffers = stack.mallocPointer(COUNT);
            VkCommandBufferAllocateInfo allocate = VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
                .commandPool(commandPool)
                .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
                .commandBufferCount(COUNT);
            Vk.check(vkAllocateCommandBuffers(device, allocate, buffers), "creating the command buffers");

            // Signalled from the start: the first frame has no earlier one to wait for.
            VkFenceCreateInfo fence = VkFenceCreateInfo.calloc(stack).sType$Default().flags(VK_FENCE_CREATE_SIGNALED_BIT);
            VkSemaphoreCreateInfo semaphore = VkSemaphoreCreateInfo.calloc(stack).sType$Default();
            for (int i = 0; i < COUNT; i++) {
                commands[i] = new VkCommandBuffer(buffers.get(i), device);
                Vk.check(vkCreateFence(device, fence, null, created), "creating a fence");
                finished[i] = created.get(0);
                Vk.check(vkCreateSemaphore(device, semaphore, null, created), "creating a semaphore");
                acquired[i] = created.get(0);
            }
        }
    }

    /**
     * Starts a frame, waiting for the GPU to finish the one before last.
     *
     * @return where the frame's commands go
     */
    VkCommandBuffer begin() {
        try (MemoryStack stack = stackPush()) {
            Vk.check(vkWaitForFences(device, finished[current], true, Long.MAX_VALUE), "waiting for a frame");
            VkCommandBufferBeginInfo info = VkCommandBufferBeginInfo.calloc(stack).sType$Default()
                .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);
            Vk.check(vkBeginCommandBuffer(commands[current], info), "starting a frame");
            return commands[current];
        }
    }

    /**
     * Asks the window for the image to draw into.
     *
     * @param chain the window's images
     * @return the image's index, or -1 when there is none and the window is to be skipped this frame
     */
    int acquire(VulkanSwapchain chain) {
        try (MemoryStack stack = stackPush()) {
            IntBuffer image = stack.mallocInt(1);
            int result = vkAcquireNextImageKHR(device, chain.handle(), ACQUIRE_TIMEOUT, acquired[current], VK_NULL_HANDLE, image);
            switch (result) {
                case VK_TIMEOUT, VK_NOT_READY -> { return -1; }
                case VK_ERROR_OUT_OF_DATE_KHR -> { chain.markStale(); return -1; }
                case VK_SUBOPTIMAL_KHR        -> chain.markStale();   // it can still be shown, this once
                default                       -> Vk.check(result, "asking for the window's next image");
            }
            return image.get(0);
        }
    }

    /**
     * Ends the frame: the GPU gets its commands, and the window the image once they are done.
     *
     * @param chain the window's images
     * @param image the index {@link #acquire} gave, or -1 if the window was skipped
     */
    void submit(VulkanSwapchain chain, int image) {
        VkCommandBuffer frame = commands[current];
        Vk.check(vkEndCommandBuffer(frame), "ending a frame");
        try (MemoryStack stack = stackPush()) {
            VkSubmitInfo work = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(stack.pointers(frame));
            if (image >= 0) {
                work.waitSemaphoreCount(1)
                    .pWaitSemaphores(stack.longs(acquired[current]))
                    // Only writing colours waits for the image; vertices may be worked on before.
                    .pWaitDstStageMask(stack.ints(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT))
                    .pSignalSemaphores(stack.longs(chain.presentSemaphore(image)));
            }
            // Reset here and not in begin(): a fence reset and never submitted is waited for for ever.
            Vk.check(vkResetFences(device, finished[current]), "resetting a fence");
            Vk.check(vkQueueSubmit(gpu.queue(), work, finished[current]), "submitting a frame");

            if (image >= 0) {
                VkPresentInfoKHR show = VkPresentInfoKHR.calloc(stack).sType$Default()
                    .pWaitSemaphores(stack.longs(chain.presentSemaphore(image)))
                    .swapchainCount(1)
                    .pSwapchains(stack.longs(chain.handle()))
                    .pImageIndices(stack.ints(image));
                int result = vkQueuePresentKHR(gpu.queue(), show);
                if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_SUBOPTIMAL_KHR) chain.markStale();
                else Vk.check(result, "showing a frame");
            }
        }
        current = (current + 1) % COUNT;
    }

    /** Destroys the frames. The GPU must be idle. */
    void cleanup() {
        for (int i = 0; i < COUNT; i++) {
            vkDestroyFence(device, finished[i], null);
            vkDestroySemaphore(device, acquired[i], null);
        }
        vkDestroyCommandPool(device, commandPool, null);   // the command buffers go with it
    }
}
