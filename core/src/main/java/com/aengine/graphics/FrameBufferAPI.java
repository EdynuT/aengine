package com.aengine.graphics;

/**
 * An image drawn into instead of the window — a colour texture with a depth buffer — as the
 * editor's scene is, to be shown inside its viewport. Created by
 * {@link RenderContext#createFrameBuffer}, drawn into with {@link GraphicsDevice#beginPass}.
 */
public interface FrameBufferAPI {

    /** @return the width in pixels */
    int getWidth();

    /** @return the height in pixels */
    int getHeight();

    /**
     * Makes it a new size; its content is lost. Does nothing if the size is the same.
     * Not while a pass draws into it.
     *
     * @param width  the new width in pixels
     * @param height the new height in pixels
     */
    void resize(int width, int height);

    /**
     * Returns the colour texture, to show what was drawn, e.g. through
     * {@link GraphicsDevice#bindTexture(int, int)}.
     *
     * @return the backend's texture handle; changes on every {@link #resize}
     */
    int getTextureID();

    /** Releases the image, its colour texture and its depth buffer. */
    void cleanup();
}
