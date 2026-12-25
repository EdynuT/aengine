package com.aengine.graphics;

import org.joml.Vector4f;

/**
 * The graphics backend as a whole: what belongs to no single mesh, shader or renderer — the
 * window's surface, and what the GPU can do. State that belongs to draws is in a {@link PipelineAPI}. Each
 * {@link GraphicsAPI} has one; {@link RenderContext#device()} returns it.
 *
 * <p>Nothing outside a backend's package calls the graphics library directly: it goes through
 * this, or through the objects {@link RenderContext} creates.</p>
 *
 * <p>Order of use: {@link #prepareWindow()} before the window is created, {@link #attach}
 * once it exists, then the rest, on that thread only. Each frame is one or more passes, then
 * {@link #present()}.</p>
 */
public interface GraphicsDevice {

    /** Sets the window-system hints this backend needs, before the window is created. */
    void prepareWindow();

    /**
     * Takes the window for drawing: creates what draws into it, with v-sync on. The calling
     * thread becomes the one that draws.
     *
     * @param windowHandle the GLFW window handle
     */
    void attach(long windowHandle);

    /** Shows the frame drawn into the window, and waits for v-sync. */
    void present();

    /**
     * Starts drawing into an image: everything drawn until {@link #endPass()} lands there, over
     * its whole size, in place of what it held.
     *
     * <p>All drawing happens inside a pass, and passes do not nest. A pass starts with no
     * pipeline bound.</p>
     *
     * @param target     the image
     * @param clearColor RGBA from 0 to 1, what the image starts filled with; read, not kept
     * @throws IllegalStateException if the last pass was not ended
     */
    void beginPass(FrameBufferAPI target, Vector4f clearColor);

    /**
     * Starts drawing into the window, as {@link #beginPass} does into an image.
     *
     * @param clearColor RGBA from 0 to 1, what the window starts filled with; read, not kept
     * @throws IllegalStateException if the last pass was not ended
     */
    void beginWindowPass(Vector4f clearColor);

    /**
     * Ends the pass. What an image pass drew can be shown from now on.
     *
     * @throws IllegalStateException if no pass was started
     */
    void endPass();

    /** @return the GPU's maker, e.g. "AMD" */
    String vendor();

    /** @return the GPU's name, as the driver gives it */
    String renderer();

    /** @return the graphics library's version, as the driver gives it */
    String apiVersion();

    /** @return how many textures one draw can sample */
    int maxTextureSlots();

    /** @return the widest or tallest texture, in pixels */
    int maxTextureSize();

    /** @return the widest or tallest render target, in pixels */
    int maxRenderTargetSize();
}
