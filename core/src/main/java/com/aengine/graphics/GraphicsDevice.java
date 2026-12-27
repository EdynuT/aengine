package com.aengine.graphics;

import org.joml.Vector4f;

/**
 * The graphics backend as a whole: what belongs to no single mesh, shader or renderer — the
 * window's surface, and what the GPU can do. A draw's state is in a
 * {@link PipelineAPI}, all but what changes between draws of one: the scissor rectangle and the
 * textures. Each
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

    /**
     * Lets go of the window and releases what the device holds. Called before the window is
     * destroyed, with everything the backend made already cleaned up; the device is not used
     * again.
     */
    void detach();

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
     * Starts drawing into the window, as {@link #beginPass} does into an image. Once a frame: the
     * next time after {@link #present()}.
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

    /**
     * Sets the rectangle that pipelines made {@linkplain PipelineDescription#withScissor() with
     * a scissor} draw within; fragments outside it are discarded. Others ignore it.
     *
     * <p>Coordinates are in pixels with the origin at the <strong>top-left</strong> of the
     * render target, which is how interface code addresses the screen. Backends with a
     * bottom-left origin convert internally.</p>
     *
     * <p>This is how a UI clips its panels: a scrolling list draws every row and lets the
     * rectangle cut away what falls outside the visible area.</p>
     *
     * <p>Stays in effect until set again. Only inside a pass, whose target it is measured on.</p>
     *
     * @param x      left edge in pixels
     * @param y      top edge in pixels, measured down from the top of the target
     * @param width  rectangle width in pixels; negative is treated as 0
     * @param height rectangle height in pixels; negative is treated as 0
     */
    void setScissor(int x, int y, int width, int height);

    /**
     * Binds a texture to a sampler slot for subsequent draws.
     *
     * <p>Takes a raw backend texture handle rather than a {@link TextureAPI}, because the
     * textures a UI draws with are usually not assets: a glyph atlas it generated, or the
     * scene FrameBuffer's colour attachment being presented as the viewport.</p>
     *
     * <p>Only inside a pass, and only until it ends: the next one starts with none bound.</p>
     *
     * <p>Leaves {@code slot} as the active texture unit.</p>
     *
     * @param slot          texture unit to bind to
     * @param textureHandle backend texture handle, e.g. from {@link TextureAPI#getID()}
     *                      or {@link FrameBufferAPI#getTextureID()}; 0 for none, when what is drawn
     *                      does not read it
     */
    void bindTexture(int slot, int textureHandle);

    /** @return the GPU's maker, e.g. "AMD" */
    String vendor();

    /** @return the GPU's name, as the driver gives it */
    String renderer();

    /** @return the graphics library and its version, as the driver gives it, e.g. "Vulkan 1.4.363" */
    String apiVersion();

    /** @return how many textures one draw can sample */
    int maxTextureSlots();

    /** @return the widest or tallest texture, in pixels */
    int maxTextureSize();

    /** @return the widest or tallest render target, in pixels */
    int maxRenderTargetSize();
}
