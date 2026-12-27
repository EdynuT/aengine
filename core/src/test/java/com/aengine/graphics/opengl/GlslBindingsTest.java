package com.aengine.graphics.opengl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The binding numbers {@link GlslBindings} takes out of a shader's source; no GPU needed. */
class GlslBindingsTest {

    private final GlslBindings bindings = new GlslBindings();

    @Test
    void aSamplerLosesItsLayoutAndKeepsItsNumber() {
        assertEquals("uniform sampler2D u_Texture;", bindings.strip("layout (binding = 3) uniform sampler2D u_Texture;"));
        assertEquals(3, bindings.of("u_Texture"));
    }

    @Test
    void anArrayOfSamplersIsNamedWithoutItsSize() {
        assertEquals("uniform sampler2D u_Textures[32];", bindings.strip("layout(binding=0) uniform sampler2D u_Textures[32];"));
        assertEquals(0, bindings.of("u_Textures"));
    }

    @Test
    void aBlockKeepsItsOtherQualifiersInAnyOrder() {
        assertEquals("layout (std140) uniform Draw { vec2 a; };", bindings.strip("layout (std140, binding = 1) uniform Draw { vec2 a; };"));
        assertEquals("layout (std140, row_major) uniform Scene {", bindings.strip("layout (std140, binding = 0, row_major) uniform Scene {"));
        assertEquals("layout (std140) uniform Other\n{", bindings.strip("layout (binding = 2, std140) uniform Other\n{"));
        assertEquals(1, bindings.of("Draw"));
        assertEquals(0, bindings.of("Scene"));
        assertEquals(2, bindings.of("Other"));
    }

    @Test
    void theRestOfTheShaderIsUntouched() {
        String source = "#version 330 core\nlayout (location = 0) in vec3 a_Position;\nlayout (location = 0) out vec4 color;\n";
        assertEquals(source, bindings.strip(source));
    }

    @Test
    void linesKeepTheirNumbers() {
        String stripped = bindings.strip("layout (\n  binding = 0\n)\nuniform sampler2D u_A;\nvoid main() {}");
        assertEquals(5, stripped.split("\n", -1).length);
    }

    @Test
    void bothStagesMayDeclareABlockIfTheyAgree() {
        bindings.strip("layout (std140, binding = 1) uniform Draw { vec2 a; };");
        bindings.strip("layout (std140, binding = 1) uniform Draw { vec2 a; };");
        assertThrows(IllegalArgumentException.class,
            () -> bindings.strip("layout (std140, binding = 2) uniform Draw { vec2 a; };"));
    }

    @Test
    void aBindingInACommentDoesNotCount() {
        bindings.strip("// layout (binding = 3) uniform sampler2D u_A;\n/* layout (binding = 4) uniform sampler2D u_A;\n*/"
            + "layout (binding = 0) uniform sampler2D u_A;");
        assertEquals(0, bindings.of("u_A"));
    }

    @Test
    void aUniformWithoutANumberIsRefused() {
        bindings.strip("uniform vec4 u_Color;\nlayout (std140) uniform Draw { vec2 a; };");
        assertThrows(IllegalArgumentException.class, () -> bindings.of("u_Color"));
        assertThrows(IllegalArgumentException.class, () -> bindings.of("Draw"));
    }
}
