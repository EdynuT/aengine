package com.aengine.graphics.opengl;

import com.aengine.graphics.VertexAttribute;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.GL_COPY_WRITE_BUFFER;

/** A vertex array object: a vertex buffer read as a layout says, and an index buffer. */
final class OpenGLVAO {

    private final int id = glGenVertexArrays();

    /**
     * Ties the buffers together.
     *
     * @param vertexBuffer the vertex buffer object
     * @param indexBuffer  the index buffer object
     * @param layout       the attributes of one vertex; attribute {@code i} is shader location {@code i}
     */
    OpenGLVAO(int vertexBuffer, int indexBuffer, VertexAttribute[] layout) {
        glBindVertexArray(id);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indexBuffer);   // the array keeps this binding
        glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
        int stride = stride(layout), offset = 0;
        for (int location = 0; location < layout.length; location++) {
            VertexAttribute attribute = layout[location];
            boolean colour = attribute == VertexAttribute.RGBA8;   // four bytes, read as 0 to 1
            glVertexAttribPointer(location, colour ? 4 : attribute.slots, colour ? GL_UNSIGNED_BYTE : GL_FLOAT,
                                  colour, stride, offset);
            glEnableVertexAttribArray(location);
            offset += attribute.slots * Integer.BYTES;
        }
        glBindVertexArray(0);
    }

    /** @return the size of one vertex, in bytes */
    static int stride(VertexAttribute[] layout) {
        int slots = 0;
        for (VertexAttribute attribute : layout) slots += attribute.slots;
        return slots * Integer.BYTES;
    }

    /** @return a new buffer object holding indices that never change */
    static int staticIndices(int[] indices) {
        int buffer = glGenBuffers();
        glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);
        glBufferData(GL_COPY_WRITE_BUFFER, indices, GL_STATIC_DRAW);
        return buffer;
    }

    /** @return a new buffer object holding vertices that never change */
    static int staticVertices(float[] vertices) {
        int buffer = glGenBuffers();
        glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);
        glBufferData(GL_COPY_WRITE_BUFFER, vertices, GL_STATIC_DRAW);
        return buffer;
    }

    void bind() { glBindVertexArray(id); }

    void cleanup() { glDeleteVertexArrays(id); }
}
