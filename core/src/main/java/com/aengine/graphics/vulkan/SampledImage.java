package com.aengine.graphics.vulkan;

import com.aengine.graphics.TextureFormat;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanBuffer;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * An image on the GPU that shaders read and nothing changes: what is behind the backend's textures.
 *
 * <p>The pixels go to a buffer the CPU can write, and commands copy them from there with the frame's
 * uploads, which run before all of its drawing. So one can be made in the middle of a pass and drawn
 * with at once. Its smaller versions, the mipmaps, which OpenGL makes when asked, are made by
 * commands too.</p>
 */
final class SampledImage {

    private final VulkanDevice owner;
    private final VulkanImage image;
    private final long view;

    /**
     * Copies pixels to the GPU, with this frame's uploads.
     *
     * @param owner   the device to make it on
     * @param width   in pixels
     * @param height  in pixels
     * @param format  how a pixel is stored
     * @param mipmaps whether it is also kept at half the size, a quarter, and so on, to be drawn small
     * @param pixels  the rows without gaps, bottom first; copied before this returns
     */
    SampledImage(VulkanDevice owner, int width, int height, TextureFormat format, boolean mipmaps, ByteBuffer pixels) {
        long bytes = (long) width * height * format.bytesPerPixel;
        if (pixels.remaining() < bytes) {
            throw new IllegalArgumentException("An image of " + width + "x" + height + " takes " + bytes + " bytes, and there are " + pixels.remaining());
        }
        this.owner = owner;
        int stored = format == TextureFormat.R8 ? VK_FORMAT_R8_UNORM : VK_FORMAT_R8G8B8A8_UNORM;
        int levels = mipmaps ? levels(width, height) : 1;
        image = owner.memory().image(width, height, levels, stored,
            VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
        view = view(owner, image, stored, VK_IMAGE_ASPECT_COLOR_BIT, levels);

        VulkanBuffer staging = owner.memory().buffer(bytes, VK_BUFFER_USAGE_TRANSFER_SRC_BIT, true);
        MemoryUtil.memByteBuffer(staging.address(), (int) bytes).put(pixels.duplicate().limit(pixels.position() + (int) bytes));
        copy(owner.frames().uploads(), staging.handle(), width, height, levels);
        owner.frames().retire(() -> owner.memory().free(staging));
    }

    /** @return how many times an image can be halved until it is one pixel, itself included */
    static int levels(int width, int height) { return 32 - Integer.numberOfLeadingZeros(Math.max(width, height)); }

    /** @return what shaders read it through */
    long view() { return view; }

    private void copy(VkCommandBuffer uploads, long from, int width, int height, int levels) {
        try (MemoryStack stack = stackPush()) {
            layout(uploads, image.handle(), 0, levels, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, 0, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT);
            VkBufferImageCopy.Buffer whole = VkBufferImageCopy.calloc(1, stack)
                .imageSubresource(level(0))
                .imageExtent(size -> size.set(width, height, 1));
            vkCmdCopyBufferToImage(uploads, from, image.handle(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, whole);

            // Each level is a smaller copy of the one before, which is written first and then read.
            for (int level = 1; level < levels; level++) {
                layout(uploads, image.handle(), level - 1, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_READ_BIT);
                VkImageBlit.Buffer half = VkImageBlit.calloc(1, stack)
                    .srcSubresource(level(level - 1))
                    .dstSubresource(level(level));
                half.srcOffsets(1).set(Math.max(1, width >> level - 1), Math.max(1, height >> level - 1), 1);
                half.dstOffsets(1).set(Math.max(1, width >> level), Math.max(1, height >> level), 1);
                vkCmdBlitImage(uploads, image.handle(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    image.handle(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, half, VK_FILTER_LINEAR);
            }

            // The last level was never read from, so it is in another layout than the rest.
            if (levels > 1) {
                layout(uploads, image.handle(), 0, levels - 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                    VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_READ_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK_ACCESS_SHADER_READ_BIT);
            }
            layout(uploads, image.handle(), levels - 1, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, VK_ACCESS_SHADER_READ_BIT);
        }
    }

    private static java.util.function.Consumer<VkImageSubresourceLayers> level(int level) {
        return layers -> layers.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(level).layerCount(1);
    }

    /** Destroys it, once no frame uses it. */
    void cleanup() {
        owner.frames().retire(() -> {
            vkDestroyImageView(owner.gpu().device(), view, null);
            owner.memory().free(image);
        });
    }

    // --- For every image of the backend ---

    /**
     * Makes a view of a whole image, which is what shaders and passes reach it through.
     *
     * @param aspect whether it holds colour or depth, {@code VK_IMAGE_ASPECT} flags
     * @param levels how many mipmap levels it has, itself included
     */
    static long view(VulkanDevice owner, VulkanImage image, int format, int aspect, int levels) {
        try (MemoryStack stack = stackPush()) {
            VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default()
                .image(image.handle())
                .viewType(VK_IMAGE_VIEW_TYPE_2D)
                .format(format)
                .subresourceRange(whole -> whole.aspectMask(aspect).levelCount(levels).layerCount(1));
            LongBuffer created = stack.mallocLong(1);
            Vk.check(vkCreateImageView(owner.gpu().device(), info, null, created), "creating an image view");
            return created.get(0);
        }
    }

    /**
     * Changes a colour image's layout, after some work and before some other.
     *
     * @param firstLevel the largest mipmap level that changes; 0 is the image itself
     * @param levels     how many change
     * @param from       its layout now
     * @param to         its layout from here on
     * @param afterStage the work to wait for, a {@code VK_PIPELINE_STAGE}, and what it wrote
     * @param nextStage  the work that waits, and what it does
     */
    static void layout(VkCommandBuffer commands, long image, int firstLevel, int levels, int from, int to,
                       int afterStage, int wrote, int nextStage, int does) {
        try (MemoryStack stack = stackPush()) {
            VkImageMemoryBarrier.Buffer change = VkImageMemoryBarrier.calloc(1, stack).sType$Default()
                .srcAccessMask(wrote).dstAccessMask(does)
                .oldLayout(from).newLayout(to)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image)
                .subresourceRange(some -> some.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseMipLevel(firstLevel).levelCount(levels).layerCount(1));
            vkCmdPipelineBarrier(commands, afterStage, nextStage, 0, null, null, change);
        }
    }
}
