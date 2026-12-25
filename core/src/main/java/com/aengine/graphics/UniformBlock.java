package com.aengine.graphics;

/**
 * The blocks of data a shader reads besides its vertices and textures. A shader declares the
 * ones it uses by {@link #glslName}, with the {@code std140} layout, and the backend gives each
 * the slot its place here says.
 */
public enum UniformBlock {
    /**
     * What every draw of a scene shares — the camera, then the light — uploaded once a frame
     * through a {@link UniformBufferAPI}. A shader may declare only the first members.
     */
    SCENE("Scene"),
    /** What changes with each draw, given to {@link PipelineAPI#push}; each shader has its own. */
    DRAW("Draw");

    /** The block's name in the shader's source. */
    public final String glslName;

    UniformBlock(String glslName) { this.glslName = glslName; }
}
