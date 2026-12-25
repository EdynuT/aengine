package com.aengine.graphics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What a {@link PipelineDescription} says; what a backend does with it needs a GPU. */
class PipelineDescriptionTest {

    private static final VertexAttribute[] LAYOUT = { VertexAttribute.FLOAT3, VertexAttribute.RGBA8 };

    @Test
    void startsWithNoStateTurnedOn() {
        PipelineDescription plain = PipelineDescription.of(null, LAYOUT);
        assertFalse(plain.depth());
        assertFalse(plain.blend());
        assertFalse(plain.scissor());
        assertEquals(CullMode.NONE, plain.cull());
    }

    @Test
    void eachStepAddsOneThingAndKeepsTheRest() {
        PipelineDescription all = PipelineDescription.of(null, LAYOUT)
            .withDepth().withBlend().withCull(CullMode.FRONT).withScissor();
        assertEquals(new PipelineDescription(null, java.util.List.of(LAYOUT), true, true, CullMode.FRONT, true), all);
    }

    @Test
    void aVariantLeavesTheOriginalAlone() {
        PipelineDescription plain = PipelineDescription.of(null, LAYOUT);
        plain.withDepth();
        assertFalse(plain.depth());
    }

    @Test
    void theLayoutIsCopied() {
        VertexAttribute[] layout = LAYOUT.clone();
        PipelineDescription described = PipelineDescription.of(null, layout);
        layout[0] = VertexAttribute.FLOAT1;
        assertEquals(VertexAttribute.FLOAT3, described.layout().get(0));
    }
}
