package com.aengine.graphics.vulkan;

import com.aengine.graphics.DynamicMeshAPI;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanBuffer;
import com.aengine.graphics.vulkan.VulkanStream.Slice;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT;

/**
 * {@link DynamicMeshAPI} on Vulkan: vertices written into the frame's {@link VulkanStream}, under
 * indices that are either written there too or fixed. Each upload goes to a place of its own, so
 * draws already recorded keep the vertices they had.
 */
final class VulkanDynamicMesh implements DynamicMeshAPI {

    private final VulkanDevice owner;

    private final IntBuffer   vertexStaging;
    /** The same memory as {@link #vertexStaging}. */
    private final FloatBuffer floatStaging;
    /** Where streamed indices are gathered, or {@code null} when they are fixed. */
    private final IntBuffer    indexStaging;
    /** The fixed indices, or {@code null} when they are streamed. */
    private final VulkanBuffer fixedIndices;

    /** Where the last upload is. */
    private Slice vertices, indices;

    /** Reserves staging for at most so many 4-byte words of vertices, and so many indices, in one upload. */
    VulkanDynamicMesh(VulkanDevice owner, int maxVertexWords, int maxIndices) {
        this(owner, maxVertexWords, MemoryUtil.memAllocInt(maxIndices), null);
    }

    /** Reserves staging for at most so many 4-byte words of vertices in one upload, under indices that do not change. */
    VulkanDynamicMesh(VulkanDevice owner, int maxVertexWords, int[] indices) {
        this(owner, maxVertexWords, null, fixed(owner, indices));
    }

    private VulkanDynamicMesh(VulkanDevice owner, int maxVertexWords, IntBuffer indexStaging, VulkanBuffer fixedIndices) {
        this.owner = owner;
        this.vertexStaging = MemoryUtil.memAllocInt(maxVertexWords);
        this.floatStaging  = MemoryUtil.memFloatBuffer(MemoryUtil.memAddress(vertexStaging), maxVertexWords);
        this.indexStaging  = indexStaging;
        this.fixedIndices  = fixedIndices;
    }

    private static VulkanBuffer fixed(VulkanDevice owner, int[] indices) {
        long bytes = (long) indices.length * Integer.BYTES;
        VulkanBuffer staging = owner.memory().buffer(bytes, VK_BUFFER_USAGE_TRANSFER_SRC_BIT, true);
        MemoryUtil.memIntBuffer(staging.address(), indices.length).put(indices);
        return VulkanMesh.onGpu(owner, staging, bytes);
    }

    @Override
    public void upload(int[] vertexWords, int vertexWordCount, int[] indexData, int indexCount) {
        if (indexStaging == null) throw new IllegalStateException("This mesh was created with fixed indices.");
        if (indexCount == 0) return;
        vertexStaging.clear().put(vertexWords, 0, vertexWordCount);   // throws if it is over the capacity
        indexStaging.clear().put(indexData, 0, indexCount);
        vertices = push(vertexStaging, vertexWordCount);
        indices  = push(indexStaging, indexCount);
    }

    @Override
    public void uploadVertices(float[] vertexData, int floatCount) {
        if (floatCount == 0) return;
        floatStaging.clear().put(vertexData, 0, floatCount);
        vertices = push(vertexStaging, floatCount);
    }

    private Slice push(IntBuffer staging, int words) {
        return owner.frames().stream().push(MemoryUtil.memAddress0(staging), words * Integer.BYTES, Integer.BYTES);
    }

    @Override
    public void draw(int indexOffset, int indexCount) {
        if (indexCount == 0) return;
        if (vertices == null || vertices.frame() != owner.frames().number()) {
            throw new IllegalStateException("Nothing was uploaded to this mesh in this frame: an upload lasts until the frame ends.");
        }
        if (fixedIndices != null) {
            owner.draws().draw(vertices.buffer(), vertices.offset(), fixedIndices.handle(), 0, indexOffset, indexCount);
        } else {
            owner.draws().draw(vertices.buffer(), vertices.offset(), indices.buffer(), indices.offset(), indexOffset, indexCount);
        }
    }

    @Override
    public void cleanup() {
        MemoryUtil.memFree(vertexStaging);
        if (indexStaging != null) MemoryUtil.memFree(indexStaging);
        else                      owner.frames().retire(() -> owner.memory().free(fixedIndices));
    }
}
