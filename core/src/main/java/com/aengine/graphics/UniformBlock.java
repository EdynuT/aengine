package com.aengine.graphics;

/**
 * The blocks of data a shader reads besides its vertices and textures. A shader declares the
 * ones it uses with the {@code std140} layout and their {@link #binding}.
 */
public enum UniformBlock {
    /**
     * What every draw of a scene shares — the camera, then the light — uploaded once a frame
     * through a {@link UniformBufferAPI}. A shader may declare only the first members.
     */
    SCENE(0),
    /** What changes with each draw, given to {@link PipelineAPI#push}; each shader has its own. */
    DRAW(1);

    /** The number shaders declare the block with. */
    public final int binding;

    UniformBlock(int binding) { this.binding = binding; }
}
