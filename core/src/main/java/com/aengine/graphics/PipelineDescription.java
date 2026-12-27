package com.aengine.graphics;

import java.util.List;

/**
 * Everything the GPU must know to run a kind of draw besides the data drawn: the shader, the
 * shape of a vertex and the fixed state. Immutable; {@link RenderContext#createPipeline} turns
 * it into a {@link PipelineAPI}.
 *
 * <p>Starts plain with {@link #of} — no depth, no blending, both sides of every triangle, the
 * whole target — and each {@code with...} method returns a copy that adds one thing:</p>
 * <pre>{@code
 * PipelineDescription.of(shader, Primitives.LAYOUT).withDepth().withCull(CullMode.BACK)
 * }</pre>
 *
 * @param shader  the program that runs; not owned, so several pipelines may share it
 * @param layout  the attributes of one vertex, in shader-location order; must match the meshes
 *                drawn. OpenGL reads it from the mesh instead; other backends need it here
 * @param depth   whether fragments behind what is drawn already are dropped, and the others
 *                recorded; without it, what is drawn last is on top
 * @param blend   whether colour mixes with what is behind it by its alpha, what is
 *                opaque staying so; without it, it replaces it
 * @param cull    the faces left out
 * @param scissor whether drawing is limited to the rectangle {@link GraphicsDevice#setScissor} sets
 */
public record PipelineDescription(ShaderAPI shader, List<VertexAttribute> layout,
                                  boolean depth, boolean blend, CullMode cull, boolean scissor) {

    /** Copies the layout, so the description cannot change afterwards. */
    public PipelineDescription {
        layout = List.copyOf(layout);
    }

    /**
     * Describes a pipeline with no state turned on.
     *
     * @param shader the program that runs
     * @param layout the attributes of one vertex, in shader-location order
     * @return the description
     */
    public static PipelineDescription of(ShaderAPI shader, VertexAttribute... layout) {
        return new PipelineDescription(shader, List.of(layout), false, false, CullMode.NONE, false);
    }

    /** @return a copy that tests and records depth */
    public PipelineDescription withDepth() {
        return new PipelineDescription(shader, layout, true, blend, cull, scissor);
    }

    /** @return a copy that blends by alpha */
    public PipelineDescription withBlend() {
        return new PipelineDescription(shader, layout, depth, true, cull, scissor);
    }

    /**
     * Chooses the faces left out.
     *
     * @param mode the faces to leave out
     * @return a copy that culls them
     */
    public PipelineDescription withCull(CullMode mode) {
        return new PipelineDescription(shader, layout, depth, blend, mode, scissor);
    }

    /** @return a copy limited to the scissor rectangle */
    public PipelineDescription withScissor() {
        return new PipelineDescription(shader, layout, depth, blend, cull, true);
    }
}
