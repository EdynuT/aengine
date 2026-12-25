package com.aengine.graphics;

/**
 * The hardware command driver interface.
 *
 * <p>Everything above this line — the 2D and 3D renderers, and the UI framework in
 * {@code :ui} — issues drawing through this contract and never touches a graphics API
 * directly, which is what allows the OpenGL backend to be swapped for Vulkan without
 * changing a line of calling code.</p>
 *
 * <p>State a draw needs — shader, depth, blending, culling — is not set here but bound whole
 * with a {@link PipelineAPI}. What remains changes between draws of one pipeline: the
 * scissor rectangle and the textures.</p>
 */
public interface RendererAPI {

    /**
     * Creates the buffers used by {@link #drawBatch}: a vertex buffer, and an index buffer
     * pre-filled with the quad pattern {@code 0,1,2, 2,3,0} repeated for every group of
     * four vertices.
     *
     * <p>The vertex layout is fixed at ten floats per vertex: position (3), texture
     * coordinates (2), colour (4) and texture slot index (1), at attribute locations
     * 0 to 3.</p>
     *
     * @param maxVertices      how many vertices one batch can hold
     * @param maxIndices       how many indices one batch can hold; must be a multiple of 6
     * @param vertexSizeFloats floats per vertex; must match the fixed layout, i.e. 10
     */
    void initBatchBuffers(int maxVertices, int maxIndices, int vertexSizeFloats);

    /**
     * Uploads a batch of quads and draws it as triangles, using the
     * {@linkplain PipelineAPI#bind() bound pipeline} and textures.
     *
     * @param vertices    vertex data in the layout set by {@link #initBatchBuffers}
     * @param vertexCount how many <em>floats</em> of {@code vertices} to upload (not vertices,
     *                    despite the name)
     * @param indexCount  how many indices of the pre-built quad pattern to draw; 0 draws nothing
     */
    void drawBatch(float[] vertices, int vertexCount, int indexCount);

    /** Deletes the batch buffers and frees the staging memory. */
    void cleanup();

    // -------------------------------------------------------------------------------------
    // Set between draws of one pipeline
    //
    // Added for the UI framework, which clips per panel and draws with many textures.
    // See docs/UI_FRAMEWORK_ARCHITECTURE.md.
    // -------------------------------------------------------------------------------------

    /**
     * Tells the backend the size of the surface currently being drawn into.
     *
     * <p>Required before {@link #setScissor}, which is expressed in top-left coordinates and
     * therefore needs the height to convert for backends whose framebuffer origin is at the
     * bottom-left. Set this whenever the render target changes — window resize, or binding a
     * FrameBuffer of a different size.</p>
     *
     * @param width  target width in pixels
     * @param height target height in pixels
     */
    void setRenderTargetSize(int width, int height);

    /**
     * Sets the rectangle that pipelines made {@linkplain PipelineDescription#withScissor() with
     * a scissor} draw within; fragments outside it are discarded. Others ignore it.
     *
     * <p>Coordinates are in pixels with the origin at the <strong>top-left</strong> of the
     * render target, which is how interface code addresses the screen. Backends with a
     * bottom-left origin convert internally using {@link #setRenderTargetSize}.</p>
     *
     * <p>This is how a UI clips its panels: a scrolling list draws every row and lets the
     * rectangle cut away what falls outside the visible area.</p>
     *
     * <p>Stays in effect until set again.</p>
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
