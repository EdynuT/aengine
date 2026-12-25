package com.aengine.graphics.opengl;

import com.aengine.graphics.RendererAPI;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glActiveTexture;

/**
 * OpenGL implementation of {@link RendererAPI}. Obtain it through
 * {@link com.aengine.graphics.RenderContext#createRenderer()} rather than directly.
 */
public class OpenGLRenderer implements RendererAPI {

    /** Knows the height drawn into, needed to flip the scissor into GL's coordinates. */
    private final OpenGLDevice device;

    /**
     * Creates the renderer; nothing happens on the GPU.
     *
     * @param device the device it draws on
     */
    public OpenGLRenderer(OpenGLDevice device) { this.device = device; }

    @Override
    public void setScissor(int x, int y, int width, int height) {
        // GL measures from the bottom-left; the interface hands us top-left coordinates.
        int glY = device.targetHeight() - (y + height);
        glScissor(x, glY, Math.max(0, width), Math.max(0, height));
    }

    @Override
    public void bindTexture(int slot, int textureHandle) {
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(GL_TEXTURE_2D, textureHandle);
    }
}
