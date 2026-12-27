package com.aengine.graphics.vulkan;

import com.aengine.graphics.FrameBufferAPI;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * {@link FrameBufferAPI} on Vulkan: a colour image and a depth one, and the framebuffer object that
 * ties them to the render pass.
 *
 * <p>An image is always in some <em>layout</em>, an arrangement of its memory that suits one use,
 * and changing it is a command. Between passes the colour image is kept ready to be sampled; the
 * render pass takes it out of that layout and puts it back.</p>
 */
final class VulkanFrameBuffer implements FrameBufferAPI {

    /** Four bytes without sRGB conversion, as OpenGL's. Every GPU can draw into it and sample it. */
    private static final int COLOUR = VK_FORMAT_R8G8B8A8_UNORM;

    /** What one size needs; made again when it changes. */
    private record Images(VulkanImage colour, VulkanImage depth, long colourView, long depthView, long framebuffer) {}

    private final VulkanDevice owner;
    private int width, height, texture;
    private Images images;

    VulkanFrameBuffer(VulkanDevice owner, int width, int height) {
        this.owner = owner;
        make(width, height);
    }

    @Override public int getWidth()     { return width; }
    @Override public int getHeight()    { return height; }
    @Override public int getTextureID() { return texture; }

    long framebuffer() { return images.framebuffer(); }

    /** @return the colour image, which can be copied from */
    long image() { return images.colour().handle(); }

    @Override
    public void resize(int newWidth, int newHeight) {
        if (width == newWidth && height == newHeight) return;
        cleanup();
        make(newWidth, newHeight);
    }

    private void make(int width, int height) {
        this.width = width;
        this.height = height;
        VulkanImage colour = owner.memory().image(width, height, COLOUR, VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT
            | VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT);
        VulkanImage depth = owner.memory().image(width, height, owner.gpu().depthFormat(), VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT);
        try (MemoryStack stack = stackPush()) {
            long colourView = view(colour, COLOUR, VK_IMAGE_ASPECT_COLOR_BIT, stack);
            long depthView  = view(depth, owner.gpu().depthFormat(), VK_IMAGE_ASPECT_DEPTH_BIT, stack);
            VkFramebufferCreateInfo info = VkFramebufferCreateInfo.calloc(stack).sType$Default()
                .renderPass(owner.renderPass(PassKind.IMAGE))
                .pAttachments(stack.longs(colourView, depthView))
                .width(width).height(height).layers(1);
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreateFramebuffer(owner.gpu().device(), info, null, created), "creating a frame buffer");
            images = new Images(colour, depth, colourView, depthView, created.get(0));
        }
        texture = owner.textures().add(images.colourView());
        clear(colour.handle());
    }

    private long view(VulkanImage image, int format, int aspect, MemoryStack stack) {
        VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default()
            .image(image.handle())
            .viewType(VK_IMAGE_VIEW_TYPE_2D)
            .format(format)
            .subresourceRange(whole -> whole.aspectMask(aspect).levelCount(1).layerCount(1));
        LongBuffer created = stack.mallocLong(1);
        Vk.check(vkCreateImageView(owner.gpu().device(), info, null, created), "creating an image view");
        return created.get(0);
    }

    /** New memory holds whatever was there before, and may be shown before anything is drawn into it. */
    private void clear(long image) {
        VkCommandBuffer uploads = owner.frames().uploads();
        try (MemoryStack stack = stackPush()) {
            layout(uploads, image, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, 0, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT);
            vkCmdClearColorImage(uploads, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VkClearColorValue.calloc(stack),
                VkImageSubresourceRange.calloc(stack).aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1));
            layout(uploads, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT,
                VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK_ACCESS_SHADER_READ_BIT);
        }
    }

    /**
     * Changes a colour image's layout, after some work and before some other.
     *
     * @param from       its layout now
     * @param to         its layout from here on
     * @param afterStage the work to wait for, a {@code VK_PIPELINE_STAGE}, and what it wrote
     * @param nextStage  the work that waits, and what it does
     */
    static void layout(VkCommandBuffer commands, long image, int from, int to,
                       int afterStage, int wrote, int nextStage, int does) {
        try (MemoryStack stack = stackPush()) {
            VkImageMemoryBarrier.Buffer change = VkImageMemoryBarrier.calloc(1, stack).sType$Default()
                .srcAccessMask(wrote).dstAccessMask(does)
                .oldLayout(from).newLayout(to)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image)
                .subresourceRange(whole -> whole.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1));
            vkCmdPipelineBarrier(commands, afterStage, nextStage, 0, null, null, change);
        }
    }

    /**
     * Makes the render pass that draws into images: both are cleared, and the colour kept.
     *
     * @param gpu the GPU
     * @return the render pass, which every frame buffer and every {@link PassKind#IMAGE} pipeline share
     */
    static long createRenderPass(VulkanGpu gpu) {
        try (MemoryStack stack = stackPush()) {
            VkAttachmentDescription.Buffer attachments = VkAttachmentDescription.calloc(2, stack);
            attachments.get(0).format(COLOUR).samples(VK_SAMPLE_COUNT_1_BIT)
                .loadOp(VK_ATTACHMENT_LOAD_OP_CLEAR).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
                .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
                .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED)                    // what it held is not needed
                .finalLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);      // ready to be sampled
            attachments.get(1).format(gpu.depthFormat()).samples(VK_SAMPLE_COUNT_1_BIT)
                .loadOp(VK_ATTACHMENT_LOAD_OP_CLEAR).storeOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)   // of no use after the pass
                .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
                .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED)
                .finalLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);

            VkSubpassDescription.Buffer subpass = VkSubpassDescription.calloc(1, stack)
                .pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS)
                .colorAttachmentCount(1)
                .pColorAttachments(VkAttachmentReference.calloc(1, stack).attachment(0).layout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL))
                .pDepthStencilAttachment(VkAttachmentReference.calloc(stack).attachment(1).layout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL));

            VkSubpassDependency.Buffer order = VkSubpassDependency.calloc(2, stack);
            // Both frames in flight use the same images, so wait until the one before has sampled
            // the colour, and written the colour and the depth.
            order.get(0).srcSubpass(VK_SUBPASS_EXTERNAL).dstSubpass(0)
                .srcStageMask(VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT)
                .srcAccessMask(VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT)
                .dstStageMask(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT)
                .dstAccessMask(VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_COLOR_ATTACHMENT_READ_BIT
                    | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT);
            // What samples the image waits until it is drawn.
            order.get(1).srcSubpass(0).dstSubpass(VK_SUBPASS_EXTERNAL)
                .srcStageMask(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT)
                .srcAccessMask(VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT)
                .dstStageMask(VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT)
                .dstAccessMask(VK_ACCESS_SHADER_READ_BIT);

            VkRenderPassCreateInfo info = VkRenderPassCreateInfo.calloc(stack).sType$Default()
                .pAttachments(attachments).pSubpasses(subpass).pDependencies(order);
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreateRenderPass(gpu.device(), info, null, created), "creating the image render pass");
            return created.get(0);
        }
    }

    @Override
    public void cleanup() {
        owner.textures().remove(texture);
        Images old = images;
        owner.frames().retire(() -> {
            VkDevice device = owner.gpu().device();
            vkDestroyFramebuffer(device, old.framebuffer(), null);
            vkDestroyImageView(device, old.colourView(), null);
            vkDestroyImageView(device, old.depthView(), null);
            owner.memory().free(old.colour());
            owner.memory().free(old.depth());
        });
    }
}
