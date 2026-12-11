package com.aengine.graphics;

/**
 * An image drawn into instead of the window — a colour texture with a depth buffer — as the
 * editor's scene is, to be shown inside its viewport. Created by
 * {@link RenderContext#createFrameBuffer}.
 */
public interface FrameBufferAPI {

    /** @return the width in pixels */
    int getWidth();

    /** @return the height in pixels */
    int getHeight();

    /**
     * Makes it a new size; its content is lost. Does nothing if the size is the same.
     *
     * @param width  the new width in pixels
     * @param height the new height in pixels
     */
    void resize(int width, int height);

    /** Directs drawing into it, and sets the viewport to its full size. */
    void bind();

    /**
     * Directs drawing back to the window. The viewport is not restored: set it to the window's
     * size before drawing there.
     */
    void unbind();

    /**
     * Returns the colour texture, to show what was drawn, e.g. through
     * {@link RendererAPI#bindTexture(int, int)}.
     *
     * @return the backend's texture handle; changes on every {@link #resize}
     */
    int getTextureID();

    /** Releases the image, its colour texture and its depth buffer. */
    void cleanup();
}
