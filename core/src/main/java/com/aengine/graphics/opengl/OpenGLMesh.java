package com.aengine.graphics.opengl;

import com.aengine.graphics.MeshAPI;
import com.aengine.graphics.VertexAttribute;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;

/**
 * {@link MeshAPI} on OpenGL: one VAO over a static vertex buffer and its index buffer.
 */
public final class OpenGLMesh implements MeshAPI {

    private final int vertexBuffer, indexBuffer;
    private final OpenGLVAO vao;
    private final int indexCount;

    /**
     * Uploads a mesh.
     *
     * @param vertices interleaved vertex data, laid out as {@code layout} says
     * @param indices  three per triangle, counter-clockwise seen from the front
     * @param layout   the attributes of one vertex, in order; attribute {@code i} is shader
     *                 location {@code i}. Only float attributes are supported here.
     */
    public OpenGLMesh(float[] vertices, int[] indices, VertexAttribute[] layout) {
        for (VertexAttribute attribute : layout) {
            if (attribute == VertexAttribute.RGBA8) {
                throw new IllegalArgumentException("OpenGLMesh takes float attributes only");
            }
        }
        vertexBuffer = OpenGLVAO.staticVertices(vertices);
        indexBuffer  = OpenGLVAO.staticIndices(indices);
        vao = new OpenGLVAO(vertexBuffer, indexBuffer, layout);
        indexCount = indices.length;
    }

    @Override
    public void draw() {
        vao.bind();
        glDrawElements(GL_TRIANGLES, indexCount, GL_UNSIGNED_INT, 0);
    }

    @Override
    public int indexCount() { return indexCount; }

    @Override
    public void cleanup() {
        vao.cleanup();
        glDeleteBuffers(vertexBuffer);
        glDeleteBuffers(indexBuffer);
    }
}
