package com.aengine.graphics.opengl;

import com.aengine.graphics.MeshAPI;
import com.aengine.graphics.VertexAttribute;

import static org.lwjgl.opengl.GL11.GL_TRIANGLES;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_INT;
import static org.lwjgl.opengl.GL11.glDrawElements;

/**
 * {@link MeshAPI} on OpenGL: one VAO holding a static vertex buffer and its index buffer.
 */
public final class OpenGLMesh implements MeshAPI {

    private final OpenGLVAO vao = new OpenGLVAO();
    private final OpenGLVBO vbo = new OpenGLVBO();
    private final OpenGLEBO ebo = new OpenGLEBO();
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
        int stride = 0;
        for (VertexAttribute attribute : layout) stride += attribute.slots;

        vao.bind();
        vbo.uploadData(vertices);
        // The index buffer's binding is stored in the VAO, so it is bound while the VAO is.
        ebo.bind();
        ebo.uploadData(indices);

        int offset = 0;
        for (int location = 0; location < layout.length; location++) {
            VertexAttribute attribute = layout[location];
            if (attribute == VertexAttribute.RGBA8) {
                throw new IllegalArgumentException("OpenGLMesh takes float attributes only");
            }
            vao.setVertexAttrib(location, attribute.slots, stride, offset);
            offset += attribute.slots;
        }
        vao.unbind();

        this.indexCount = indices.length;
    }

    @Override
    public void draw() {
        vao.bind();
        glDrawElements(GL_TRIANGLES, indexCount, GL_UNSIGNED_INT, 0);
        vao.unbind();
    }

    @Override
    public int indexCount() { return indexCount; }

    @Override
    public void cleanup() {
        vao.cleanup();
        vbo.cleanup();
        ebo.cleanup();
    }
}
