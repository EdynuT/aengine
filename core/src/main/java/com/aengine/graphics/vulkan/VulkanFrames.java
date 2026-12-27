package com.aengine.graphics.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkFenceCreateInfo;
import org.lwjgl.vulkan.VkMemoryBarrier;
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
 *
 * <p>A frame has two command buffers. Nothing can be copied to the GPU in the middle of a pass, yet
 * the engine may make a mesh at any moment, so copies go in a buffer that runs before the one that
 * draws. The frame starts by itself when either is first asked for.</p>
 */
final class VulkanFrames {

    /** How many frames are in flight. */
    static final int COUNT = 2;

    /** How long to wait for an image, in nanoseconds. A hidden window may never give one. */
    private static final long ACQUIRE_TIMEOUT = 100_000_000L;

    private final VulkanGpu gpu;
    private final VkDevice device;
    private final long commandPool;

    private final VkCommandBuffer[] commands = new VkCommandBuffer[COUNT];
    private final VkCommandBuffer[] uploads  = new VkCommandBuffer[COUNT];
    private final long[] finished = new long[COUNT];   // fences
    private final long[] acquired = new long[COUNT];   // semaphores
    private final VulkanStream[] streams = new VulkanStream[COUNT];
    private final RetiredObjects retired = new RetiredObjects(COUNT);

    /** The number of the frame in the making, or of the next one. Which of the {@link #COUNT} sets it uses follows. */
    private long number;
    private int current;
    private boolean started, uploading;

    VulkanFrames(VulkanGpu gpu, VulkanMemory memory) {
        this.gpu = gpu;
        this.device = gpu.device();
        try (MemoryStack stack = stackPush()) {
            LongBuffer created = stack.mallocLong(1);
            VkCommandPoolCreateInfo pool = VkCommandPoolCreateInfo.calloc(stack).sType$Default()
                .flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT)   // each buffer is written again on its own
                .queueFamilyIndex(gpu.queueFamily());
            Vk.check(vkCreateCommandPool(device, pool, null, created), "creating the command pool");
            commandPool = created.get(0);

            PointerBuffer buffers = stack.mallocPointer(2 * COUNT);
            VkCommandBufferAllocateInfo allocate = VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
                .commandPool(commandPool)
                .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
                .commandBufferCount(2 * COUNT);
            Vk.check(vkAllocateCommandBuffers(device, allocate, buffers), "creating the command buffers");

            // Signalled from the start: the first frame has no earlier one to wait for.
            VkFenceCreateInfo fence = VkFenceCreateInfo.calloc(stack).sType$Default().flags(VK_FENCE_CREATE_SIGNALED_BIT);
            VkSemaphoreCreateInfo semaphore = VkSemaphoreCreateInfo.calloc(stack).sType$Default();
            for (int i = 0; i < COUNT; i++) {
                commands[i] = new VkCommandBuffer(buffers.get(i), device);
                uploads[i]  = new VkCommandBuffer(buffers.get(COUNT + i), device);
                streams[i]  = new VulkanStream(memory);
                Vk.check(vkCreateFence(device, fence, null, created), "creating a fence");
                finished[i] = created.get(0);
                Vk.check(vkCreateSemaphore(device, semaphore, null, created), "creating a semaphore");
                acquired[i] = created.get(0);
            }
        }
    }

    /** Starts a frame, unless one is started, waiting for the GPU to finish the one before last. */
    private void start() {
        if (started) return;
        started = true;
        Vk.check(vkWaitForFences(device, finished[current], true, Long.MAX_VALUE), "waiting for a frame");
        retired.started(number);
        streams[current].start(number);
        record(commands[current]);
    }

    private static void record(VkCommandBuffer buffer) {
        try (MemoryStack stack = stackPush()) {
            VkCommandBufferBeginInfo info = VkCommandBufferBeginInfo.calloc(stack).sType$Default()
                .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT);
            Vk.check(vkBeginCommandBuffer(buffer, info), "starting a frame");
        }
    }

    /** @return where the frame's drawing goes */
    VkCommandBuffer commands() {
        start();
        return commands[current];
    }

    /** @return where copies to the GPU go. All of them run before any of the frame's drawing. */
    VkCommandBuffer uploads() {
        start();
        if (!uploading) {
            uploading = true;
            record(uploads[current]);
        }
        return uploads[current];
    }

    /** @return memory for what only this frame uses */
    VulkanStream stream() {
        start();
        return streams[current];
    }

    /** @return whether something was recorded since the last {@link #submit} */
    boolean started() { return started; }

    /** @return the number of the frame in the making, or of the next one */
    long number() { return number; }

    /** Destroys something once no frame can be using it. The engine must not draw with it again. */
    void retire(Runnable destroy) { retired.add(number, destroy); }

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
        if (uploading) endUploads(uploads[current]);
        try (MemoryStack stack = stackPush()) {
            VkSubmitInfo work = VkSubmitInfo.calloc(stack).sType$Default()
                .pCommandBuffers(uploading ? stack.pointers(uploads[current], frame) : stack.pointers(frame));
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
        started = uploading = false;
        number++;
        current = (int) (number % COUNT);
    }

    /** Submitting in order does not make the drawing wait for the copies; this barrier does. */
    private static void endUploads(VkCommandBuffer copies) {
        try (MemoryStack stack = stackPush()) {
            VkMemoryBarrier.Buffer written = VkMemoryBarrier.calloc(1, stack).sType$Default()
                .srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT)
                .dstAccessMask(VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK_ACCESS_INDEX_READ_BIT);
            vkCmdPipelineBarrier(copies, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT, 0, written, null, null);
        }
        Vk.check(vkEndCommandBuffer(copies), "ending the copies to the GPU");
    }

    /** Destroys the frames, and everything retired. The GPU must be idle. */
    void cleanup() {
        retired.destroyAll();
        for (VulkanStream stream : streams) stream.cleanup();
        for (int i = 0; i < COUNT; i++) {
            vkDestroyFence(device, finished[i], null);
            vkDestroySemaphore(device, acquired[i], null);
        }
        vkDestroyCommandPool(device, commandPool, null);   // the command buffers go with it
    }
}
