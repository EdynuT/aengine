package com.aengine.graphics;

/**
 * The graphics backend as a whole: what belongs to no single mesh, shader or renderer — the
 * window's surface, what the GPU can do, and the state every draw shares. Each
 * {@link GraphicsAPI} has one; {@link RenderContext#device()} returns it.
 *
 * <p>Nothing outside a backend's package calls the graphics library directly: it goes through
 * this, or through the objects {@link RenderContext} creates.</p>
 *
 * <p>Order of use: {@link #prepareWindow()} before the window is created, {@link #attach}
 * once it exists, then the rest, on that thread only.</p>
 */
public interface GraphicsDevice {

    /** Sets the window-system hints this backend needs, before the window is created. */
    void prepareWindow();

    /**
     * Takes the window for drawing: creates what draws into it, with v-sync on, and sets the
     * default state — depth testing on, the default clear colour. The calling thread becomes
     * the one that draws.
     *
     * @param windowHandle the GLFW window handle
     */
    void attach(long windowHandle);

    /** Shows the frame drawn into the window, and waits for v-sync. */
    void present();

    /**
     * Sets the colour {@link #clear()} fills with.
     *
     * @param r red, 0 to 1
     * @param g green
     * @param b blue
     * @param a alpha
     */
    void setClearColor(float r, float g, float b, float a);

    /** Clears colour and depth of whatever is being drawn into: the window or a {@link FrameBufferAPI}. */
    void clear();

    /**
     * Sets the part of the target drawn into, in pixels from its bottom-left corner.
     *
     * @param x      left
     * @param y      bottom
     * @param width  width
     * @param height height
     */
    void setViewport(int x, int y, int width, int height);

    /**
     * Turns depth testing on or off.
     *
     * @param enabled whether a fragment behind what is drawn already is dropped
     */
    void setDepthTest(boolean enabled);

    /**
     * Sets which faces are left out; {@link CullMode#NONE} by default.
     *
     * @param mode the faces to leave out
     */
    void setCullMode(CullMode mode);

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
