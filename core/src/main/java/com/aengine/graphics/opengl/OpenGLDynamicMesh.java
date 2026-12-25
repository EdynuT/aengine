package com.aengine.graphics.opengl;

import com.aengine.graphics.DynamicMeshAPI;
import com.aengine.graphics.VertexAttribute;
import com.aengine.utils.Logger;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;
import static org.lwjgl.opengl.GL32.glDrawElementsBaseVertex;

/**
 * OpenGL implementation of {@link DynamicMeshAPI}: a VAO over streamed vertices, and indices
 * that are either streamed too or fixed.
 *
 * <p>Uploads are staged off-heap in place, so a frame of geometry reaches the driver without
 * allocating.</p>
 */
public final class OpenGLDynamicMesh implements DynamicMeshAPI {

    /** How many of the largest uploads a stream holds before it takes new storage. */
    private static final int UPLOADS = 2;

    private final OpenGLVAO vao;
    private final int stride;

    private final OpenGLStream vertices;
    private final IntBuffer    vertexStaging;
    /** The same memory as {@link #vertexStaging}. */
    private final FloatBuffer  floatStaging;

    /** The streamed indices, or {@code null} when they are fixed. */
    private final OpenGLStream indices;
    private final IntBuffer    indexStaging;
    /** The fixed indices' buffer object, or 0 when they are streamed. */
    private final int fixedIndices;

    /** Where the last upload is: its first vertex, and its first index. */
    private int baseVertex, firstIndex;

    /**
     * Reserves GPU storage and off-heap staging for vertices and indices that both change.
     * Must be called on the GL thread.
     *
     * @param maxVertexWords the most vertex data in one upload, in 4-byte words
     * @param maxIndices     the most indices in one upload
     * @param layout         the attributes of one vertex, in location order —
     *                       {@code {FLOAT2, RGBA8}} declares a vec2 at location 0 and a
     *                       packed colour at location 1
     */
    public OpenGLDynamicMesh(int maxVertexWords, int maxIndices, VertexAttribute[] layout) {
        this(maxVertexWords, layout, new OpenGLStream(maxIndices * Integer.BYTES * UPLOADS),
             MemoryUtil.memAllocInt(maxIndices), 0);
    }

    /**
     * Reserves storage for vertices that change, under indices that do not.
     *
     * @param maxVertexWords the most vertex data in one upload, in 4-byte words
     * @param fixedIndices   the indices; copied
     * @param layout         the attributes of one vertex, in location order
     */
    public OpenGLDynamicMesh(int maxVertexWords, int[] fixedIndices, VertexAttribute[] layout) {
        this(maxVertexWords, layout, null, null, OpenGLVAO.staticIndices(fixedIndices));
    }

    private OpenGLDynamicMesh(int maxVertexWords, VertexAttribute[] layout,
                              OpenGLStream indices, IntBuffer indexStaging, int fixedIndices) {
        this.indices       = indices;
        this.indexStaging  = indexStaging;
        this.fixedIndices  = fixedIndices;
        this.stride        = OpenGLVAO.stride(layout);
        this.vertices      = new OpenGLStream(maxVertexWords * Integer.BYTES * UPLOADS);
        this.vertexStaging = MemoryUtil.memAllocInt(maxVertexWords);
        this.floatStaging  = MemoryUtil.memFloatBuffer(MemoryUtil.memAddress(vertexStaging), maxVertexWords);
        this.vao = new OpenGLVAO(vertices.id(), indices != null ? indices.id() : fixedIndices, layout);

        Logger.debug(Logger.System.RENDERER, "Dynamic mesh reserved: %d vertex words, stride %d bytes, %s indices.",
            maxVertexWords, stride, indices != null ? "streamed" : "fixed");
    }

    @Override
    public void upload(int[] vertexWords, int vertexWordCount, int[] indexData, int indexCount) {
        if (indices == null) throw new IllegalStateException("This mesh was created with fixed indices.");
        if (indexCount == 0) return;

        vertexStaging.clear().put(vertexWords, 0, vertexWordCount);
        pushVertices(vertexWordCount);

        indexStaging.clear().put(indexData, 0, indexCount);
        firstIndex = indices.push(MemoryUtil.memAddress0(indexStaging), indexCount * Integer.BYTES, Integer.BYTES)
                   / Integer.BYTES;
    }

    @Override
    public void uploadVertices(float[] vertexData, int floatCount) {
        if (floatCount == 0) return;
        floatStaging.clear().put(vertexData, 0, floatCount);
        pushVertices(floatCount);
    }

    private void pushVertices(int words) {
        // On a multiple of the stride, so the slice starts at a whole vertex.
        baseVertex = vertices.push(MemoryUtil.memAddress0(vertexStaging), words * Integer.BYTES, stride) / stride;
    }

    @Override
    public void draw(int indexOffset, int indexCount) {
        if (indexCount == 0) return;
        vao.bind();
        glDrawElementsBaseVertex(GL_TRIANGLES, indexCount, GL_UNSIGNED_INT,
                                 (long) (firstIndex + indexOffset) * Integer.BYTES, baseVertex);
    }

    @Override
    public void cleanup() {
        vao.cleanup();
        vertices.cleanup();
        MemoryUtil.memFree(vertexStaging);
        if (indices != null) {
            indices.cleanup();
            MemoryUtil.memFree(indexStaging);
        } else {
            glDeleteBuffers(fixedIndices);
        }
    }
}
