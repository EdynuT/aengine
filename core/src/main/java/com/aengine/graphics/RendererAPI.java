package com.aengine.graphics;

/**
 * What changes between draws of one pipeline: the scissor rectangle and the textures. The rest
 * of a draw is elsewhere — its state in a {@link PipelineAPI}, its geometry in a
 * {@link MeshAPI} or {@link DynamicMeshAPI}.
 *
 * <p>The UI framework in {@code :ui} needs both: it clips per panel and draws with many
 * textures. See docs/UI_FRAMEWORK_ARCHITECTURE.md.</p>
 */
public interface RendererAPI {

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
     * <p>Leaves {@code slot} as the active texture unit.</p>
     *
     * @param slot          texture unit to bind to
     * @param textureHandle backend texture handle, e.g. from {@link TextureAPI#getID()}
     *                      or {@link FrameBufferAPI#getTextureID()}
     */
    void bindTexture(int slot, int textureHandle);
}
