package com.aengine.graphics.vulkan;

import com.aengine.utils.Logger;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkAttachmentDescription;
import org.lwjgl.vulkan.VkAttachmentReference;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkExtent2D;
import org.lwjgl.vulkan.VkFramebufferCreateInfo;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.lwjgl.vulkan.VkRenderPassCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSubpassDependency;
import org.lwjgl.vulkan.VkSubpassDescription;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;

import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.List;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * The images the window shows, one after the other. OpenGL keeps them out of sight behind
 * {@code glfwSwapBuffers}; in Vulkan they are the program's, which asks for the next one, draws
 * into it and hands it back to be shown. They have a fixed size, so they are made again when the
 * window changes.
 *
 * <p>With them come the render pass that draws into them, which says how an image is found and
 * left, and one framebuffer for each, which ties the pass to that image.</p>
 */
final class VulkanSwapchain {

    /**
     * How an image's pixels are stored and what its numbers mean.
     *
     * @param format     a {@code VK_FORMAT}
     * @param colorSpace a {@code VK_COLOR_SPACE}
     */
    record Format(int format, int colorSpace) {}

    /**
     * A size in pixels.
     *
     * @param width  -1 for a surface that leaves its size to the window
     * @param height as {@code width}
     */
    record Size(int width, int height) {
        /** @return whether there is nothing to draw into, as in a minimised window */
        boolean empty() { return width == 0 || height == 0; }
    }

    private final VulkanGpu gpu;
    private final VkDevice device;
    private final long surface;
    private final Format format;
    private final long renderPass;

    private long handle = VK_NULL_HANDLE;
    private Size size = new Size(0, 0);
    /** The window's size when the images were made. */
    private Size fittedTo = size;
    private boolean stale;

    private long[] views = {}, framebuffers = {}, presentSemaphores = {};

    /**
     * Prepares for a window. The images are made by the first {@link #fit}.
     *
     * @param gpu     the GPU
     * @param surface the window, as Vulkan sees it
     */
    VulkanSwapchain(VulkanGpu gpu, long surface) {
        this.gpu = gpu;
        this.device = gpu.device();
        this.surface = surface;
        try (MemoryStack stack = stackPush()) {
            IntBuffer supported = stack.mallocInt(1);
            Vk.check(vkGetPhysicalDeviceSurfaceSupportKHR(gpu.physical(), gpu.queueFamily(), surface, supported), "asking about the window");
            if (supported.get(0) != VK_TRUE) throw new IllegalStateException(gpu.name() + " cannot draw into this window.");
            format = chooseFormat(offeredFormats(stack));
            renderPass = createRenderPass(stack);
        }
    }

    /**
     * Picks how the images store colours. One without sRGB conversion, so colours come out as
     * they do on OpenGL, which writes the shaders' numbers as they are.
     *
     * @param offered what the window accepts, not empty; a single {@code UNDEFINED} means anything
     * @return 8 bits a channel without conversion if possible, else the first offered
     */
    static Format chooseFormat(List<Format> offered) {
        if (offered.size() == 1 && offered.get(0).format() == VK_FORMAT_UNDEFINED) {
            return new Format(VK_FORMAT_B8G8R8A8_UNORM, offered.get(0).colorSpace());
        }
        for (Format f : offered) {
            boolean plain = f.format() == VK_FORMAT_B8G8R8A8_UNORM || f.format() == VK_FORMAT_R8G8B8A8_UNORM;
            if (plain && f.colorSpace() == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR) return f;
        }
        return offered.get(0);
    }

    /**
     * Decides the images' size.
     *
     * @param current     the surface's size; -1 when it takes that of the images, as on Wayland
     * @param min         the smallest it accepts
     * @param max         the largest it accepts
     * @param framebuffer the window's size in pixels
     * @return the size; {@linkplain Size#empty() empty} for a minimised window
     */
    static Size chooseSize(Size current, Size min, Size max, Size framebuffer) {
        if (framebuffer.empty()) return framebuffer;
        if (current.width() != -1) return current;
        return new Size(Math.clamp(framebuffer.width(),  min.width(),  max.width()),
                        Math.clamp(framebuffer.height(), min.height(), max.height()));
    }

    /**
     * Decides how many images there are: one more than the least, so there is one to draw into
     * while the window still holds the others.
     *
     * @param min the least the window accepts
     * @param max the most, or 0 for no limit
     * @return how many to ask for
     */
    static int chooseImageCount(int min, int max) {
        return max == 0 ? min + 1 : Math.min(min + 1, max);
    }

    /**
     * Makes the images again if the window changed since they were made. Called every frame: on
     * Wayland nothing else tells that the window was resized.
     *
     * @param framebuffer the window's size in pixels
     * @return whether there are images to draw into; not while the window is minimised
     */
    boolean fit(Size framebuffer) {
        if (framebuffer.empty()) return false;
        if (handle != VK_NULL_HANDLE && !stale && framebuffer.equals(fittedTo)) return true;
        return make(framebuffer);
    }

    /** Has the images made again by the next {@link #fit}: the window no longer takes them as they are. */
    void markStale() { stale = true; }

    private boolean make(Size framebuffer) {
        try (MemoryStack stack = stackPush()) {
            VkSurfaceCapabilitiesKHR surfaceLimits = VkSurfaceCapabilitiesKHR.malloc(stack);
            Vk.check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(gpu.physical(), surface, surfaceLimits), "asking for the window's size");
            Size wanted = chooseSize(size(surfaceLimits.currentExtent()), size(surfaceLimits.minImageExtent()),
                size(surfaceLimits.maxImageExtent()), framebuffer);
            if (wanted.empty()) return false;

            // Frames still being drawn use the images about to go. Resizing is rare enough to
            // wait for them all.
            vkDeviceWaitIdle(device);
            VkSwapchainCreateInfoKHR info = VkSwapchainCreateInfoKHR.calloc(stack).sType$Default()
                .surface(surface)
                .minImageCount(chooseImageCount(surfaceLimits.minImageCount(), surfaceLimits.maxImageCount()))
                .imageFormat(format.format())
                .imageColorSpace(format.colorSpace())
                .imageExtent(e -> e.set(wanted.width(), wanted.height()))
                .imageArrayLayers(1)
                .imageUsage(VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)
                .imageSharingMode(VK_SHARING_MODE_EXCLUSIVE)
                .preTransform(surfaceLimits.currentTransform())
                .compositeAlpha(chooseAlpha(surfaceLimits.supportedCompositeAlpha()))
                // Images are shown in order, one per refresh: v-sync, as on OpenGL. Also the
                // only mode every driver must have.
                .presentMode(VK_PRESENT_MODE_FIFO_KHR)
                .clipped(true)
                .oldSwapchain(handle);   // lets the driver go on showing the last image meanwhile
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreateSwapchainKHR(device, info, null, created), "creating the window's images");

            destroyImages();
            handle   = created.get(0);
            size     = wanted;
            fittedTo = framebuffer;
            stale    = false;
            describeImages(stack);
            Logger.debug(Logger.System.RENDERER, "Swapchain: %d images of %dx%d.", views.length, size.width(), size.height());
            return true;
        }
    }

    /** Makes what goes with each image: how it is looked at, its framebuffer and its semaphore. */
    private void describeImages(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        Vk.check(vkGetSwapchainImagesKHR(device, handle, count, null), "counting the window's images");
        LongBuffer images = stack.mallocLong(count.get(0));   // the driver may make more than asked
        Vk.check(vkGetSwapchainImagesKHR(device, handle, count, images), "listing the window's images");

        views             = new long[count.get(0)];
        framebuffers      = new long[count.get(0)];
        presentSemaphores = new long[count.get(0)];
        LongBuffer created = stack.mallocLong(1);
        VkImageViewCreateInfo view = VkImageViewCreateInfo.calloc(stack).sType$Default()
            .viewType(VK_IMAGE_VIEW_TYPE_2D)
            .format(format.format())
            .subresourceRange(r -> r.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1));
        VkSemaphoreCreateInfo semaphore = VkSemaphoreCreateInfo.calloc(stack).sType$Default();
        for (int i = 0; i < views.length; i++) {
            Vk.check(vkCreateImageView(device, view.image(images.get(i)), null, created), "describing a window's image");
            views[i] = created.get(0);

            VkFramebufferCreateInfo framebuffer = VkFramebufferCreateInfo.calloc(stack).sType$Default()
                .renderPass(renderPass)
                .pAttachments(stack.longs(views[i]))
                .width(size.width()).height(size.height()).layers(1);
            Vk.check(vkCreateFramebuffer(device, framebuffer, null, created), "creating a window's framebuffer");
            framebuffers[i] = created.get(0);

            Vk.check(vkCreateSemaphore(device, semaphore, null, created), "creating a semaphore");
            presentSemaphores[i] = created.get(0);
        }
    }

    private long createRenderPass(MemoryStack stack) {
        // Colour only: the interface is all that is drawn into the window, and it needs no depth.
        VkAttachmentDescription.Buffer color = VkAttachmentDescription.calloc(1, stack)
            .format(format.format())
            .samples(VK_SAMPLE_COUNT_1_BIT)
            .loadOp(VK_ATTACHMENT_LOAD_OP_CLEAR)
            .storeOp(VK_ATTACHMENT_STORE_OP_STORE)
            .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE)
            .stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
            .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED)          // what it held is not needed
            .finalLayout(VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);     // ready to be shown
        VkAttachmentReference.Buffer drawnInto = VkAttachmentReference.calloc(1, stack)
            .attachment(0).layout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
        VkSubpassDescription.Buffer subpass = VkSubpassDescription.calloc(1, stack)
            .pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS)
            .colorAttachmentCount(1)
            .pColorAttachments(drawnInto);
        // The image is the program's only once its semaphore is signalled, which the frame waits
        // for at colour output. The change of layout must wait there too, not happen before.
        VkSubpassDependency.Buffer afterAcquiring = VkSubpassDependency.calloc(1, stack)
            .srcSubpass(VK_SUBPASS_EXTERNAL).dstSubpass(0)
            .srcStageMask(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT)
            .dstStageMask(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT)
            .srcAccessMask(0)
            .dstAccessMask(VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT);
        VkRenderPassCreateInfo info = VkRenderPassCreateInfo.calloc(stack).sType$Default()
            .pAttachments(color).pSubpasses(subpass).pDependencies(afterAcquiring);
        LongBuffer created = stack.mallocLong(1);
        Vk.check(vkCreateRenderPass(device, info, null, created), "creating the window's render pass");
        return created.get(0);
    }

    private List<Format> offeredFormats(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        Vk.check(vkGetPhysicalDeviceSurfaceFormatsKHR(gpu.physical(), surface, count, null), "counting the window's formats");
        VkSurfaceFormatKHR.Buffer formats = VkSurfaceFormatKHR.malloc(count.get(0), stack);
        Vk.check(vkGetPhysicalDeviceSurfaceFormatsKHR(gpu.physical(), surface, count, formats), "listing the window's formats");
        return formats.stream().map(f -> new Format(f.format(), f.colorSpace())).toList();
    }

    /** Opaque, so the desktop does not show through; else the first way the window offers. */
    private static int chooseAlpha(int supported) {
        return (supported & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR) != 0
            ? VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR : Integer.lowestOneBit(supported);
    }

    private static Size size(VkExtent2D extent) { return new Size(extent.width(), extent.height()); }

    long handle()     { return handle; }
    Size size()       { return size; }
    long renderPass() { return renderPass; }

    long framebuffer(int image) { return framebuffers[image]; }

    /**
     * The semaphore that says an image is drawn and may be shown. One per image, not per frame:
     * nothing tells when the window has finished waiting for it, except getting that image again.
     */
    long presentSemaphore(int image) { return presentSemaphores[image]; }

    private void destroyImages() {
        for (long semaphore : presentSemaphores) vkDestroySemaphore(device, semaphore, null);
        for (long framebuffer : framebuffers)    vkDestroyFramebuffer(device, framebuffer, null);
        for (long view : views)                  vkDestroyImageView(device, view, null);
        vkDestroySwapchainKHR(device, handle, null);   // the images go with it
    }

    /** Destroys the images and what goes with them. The GPU must be idle. */
    void cleanup() {
        destroyImages();
        vkDestroyRenderPass(device, renderPass, null);
    }
}
