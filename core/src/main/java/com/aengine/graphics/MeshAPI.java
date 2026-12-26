package com.aengine.graphics;

/**
 * A mesh whose vertices and indices are uploaded once and drawn many times: a cube, a
 * model loaded from a file. For geometry rebuilt every frame see {@link DynamicMeshAPI}.
 *
 * <p>Created through {@link RenderContext#createMesh}, so code that draws a mesh never names
 * the graphics backend. Every method must run on the render thread.</p>
 */
public interface MeshAPI {

    /** Draws every triangle of the mesh with the {@linkplain PipelineAPI#bind() bound pipeline}. */
    void draw();

    /** @return how many indices the mesh has, three per triangle */
    int indexCount();

    /** Frees the mesh's buffers on the GPU. The mesh cannot be drawn afterwards. */
    void cleanup();
}
