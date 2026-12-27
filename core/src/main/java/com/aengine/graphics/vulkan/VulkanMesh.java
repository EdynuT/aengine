package com.aengine.graphics.vulkan;

import com.aengine.graphics.MeshAPI;
import com.aengine.graphics.VertexAttribute;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkBufferCopy;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * {@link MeshAPI} on Vulkan: one buffer with the vertices and then the indices, in the GPU's own
 * memory. The CPU cannot write there on most GPUs, so the data goes through a <em>staging</em>
 * buffer that it can, and the GPU copies it before it draws the frame.
 */
final class VulkanMesh implements MeshAPI {

    private final VulkanDevice owner;
    private final VulkanBuffer buffer;
    private final long indexOffset;
    private final int indexCount;

    /**
     * Uploads a mesh.
     *
     * @param owner    the device to make it on
     * @param vertices interleaved vertex data, laid out as {@code layout} says
     * @param indices  three per triangle, counter-clockwise seen from the front
     * @param layout   the attributes of one vertex. Only float attributes are supported here.
     */
    VulkanMesh(VulkanDevice owner, float[] vertices, int[] indices, VertexAttribute[] layout) {
        for (VertexAttribute attribute : layout) {
            if (attribute == VertexAttribute.RGBA8) throw new IllegalArgumentException("VulkanMesh takes float attributes only");
        }
        this.owner = owner;
        this.indexOffset = (long) vertices.length * Float.BYTES;
        this.indexCount = indices.length;
        long bytes = indexOffset + (long) indices.length * Integer.BYTES;
        VulkanBuffer staging = owner.memory().buffer(bytes, VK_BUFFER_USAGE_TRANSFER_SRC_BIT, true);
        MemoryUtil.memFloatBuffer(staging.address(), vertices.length).put(vertices);
        MemoryUtil.memIntBuffer(staging.address() + indexOffset, indices.length).put(indices);
        this.buffer = onGpu(owner, staging, bytes);
    }

    /**
     * Copies a buffer to the GPU's memory, with this frame's uploads.
     *
     * @param owner   the device
     * @param staging what to copy; it is freed once that is done
     * @param bytes   its size
     * @return the copy, for vertices and indices
     */
    static VulkanBuffer onGpu(VulkanDevice owner, VulkanBuffer staging, long bytes) {
        VulkanBuffer copy = owner.memory().buffer(bytes,
            VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT, false);
        try (MemoryStack stack = stackPush()) {
            vkCmdCopyBuffer(owner.frames().uploads(), staging.handle(), copy.handle(), VkBufferCopy.calloc(1, stack).size(bytes));
        }
        owner.frames().retire(() -> owner.memory().free(staging));
        return copy;
    }

    @Override
    public void draw() { owner.draws().draw(buffer.handle(), 0, buffer.handle(), indexOffset, 0, indexCount); }

    @Override
    public int indexCount() { return indexCount; }

    @Override
    public void cleanup() { owner.frames().retire(() -> owner.memory().free(buffer)); }
}
