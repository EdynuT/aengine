package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.GlslTranslator.Program;
import com.aengine.graphics.vulkan.GlslTranslator.Sampler;
import com.aengine.utils.FileUtils;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The engine's GLSL, written once, becomes what Vulkan accepts. */
class GlslTranslatorTest {

    private static final String VERTEX = """
        #version 330 core
        layout (location = 0) in vec3 a_Position;
        layout (std140, binding = 0) uniform Scene { mat4 u_ViewProjection; };
        layout (std140, binding = 1) uniform Draw { mat4 u_Transform; };
        out vec3 v_Normal;
        flat out float v_Index;
        void main() {
            v_Normal = a_Position;
            v_Index = 1.0;
            gl_Position = u_ViewProjection * u_Transform * vec4(a_Position, 1.0);
        }""";

    private static final String FRAGMENT = """
        #version 330 core
        flat in float v_Index;
        in vec3 v_Normal;
        layout (std140, binding = 1) uniform Draw { mat4 u_Transform; };
        layout (binding = 0) uniform sampler2D u_Textures[32];
        out vec4 color;
        void main() { color = texture(u_Textures[0], v_Normal.xy) * v_Index; }""";

    private final Program program = GlslTranslator.translate(VERTEX, FRAGMENT);

    @Test
    void theDrawBlockBecomesPushConstants() {
        for (String stage : List.of(program.vertex(), program.fragment())) {
            assertTrue(stage.contains("layout (push_constant, std140) uniform Draw {"), stage);
            assertFalse(stage.contains("binding = 1"), stage);
        }
    }

    @Test
    void theSceneBlockAndSamplersGoToTheirOwnSets() {
        assertTrue(program.vertex().contains("layout (std140, set = 0, binding = 0) uniform Scene {"), program.vertex());
        assertTrue(program.fragment().contains("layout (set = 1, binding = 0) uniform sampler2D u_Textures[32];"), program.fragment());
        assertTrue(program.usesScene());
        assertEquals(List.of(new Sampler("u_Textures", 0, 32)), program.samplers());
    }

    @Test
    void bothStagesNumberTheirSharedValuesByName() {
        assertTrue(program.vertex().contains("layout (location = 0) out vec3 v_Normal;"), program.vertex());
        assertTrue(program.vertex().contains("layout (location = 1) flat out float v_Index;"), program.vertex());
        assertTrue(program.fragment().contains("layout (location = 0) in vec3 v_Normal;"), program.fragment());
        assertTrue(program.fragment().contains("layout (location = 1) flat in float v_Index;"), program.fragment());
    }

    @Test
    void aFragmentInputTheVertexStageDoesNotWriteIsNamed() {
        String reads = FRAGMENT.replace("in vec3 v_Normal;", "in vec3 v_Normal;\nin vec2 v_Missing;");
        assertTrue(refusal(VERTEX, reads).contains("'v_Missing'"));
        assertTrue(refusal(VERTEX, FRAGMENT.replace("in vec3 v_Normal;", "in vec4 v_Normal;")).contains("'v_Normal'"));
    }

    @Test
    void aMatrixBetweenStagesIsRefusedByName() {
        assertTrue(refusal(VERTEX.replace("out vec3 v_Normal;", "out mat3 v_Normal;"), FRAGMENT).contains("'v_Normal'"));
        assertTrue(refusal(VERTEX.replace("out vec3 v_Normal;", "out vec3 v_Normal[2];"), FRAGMENT).contains("'v_Normal'"));
    }

    @Test
    void theFragmentColourGetsALocationOnlyIfItHasNone() {
        assertTrue(program.fragment().contains("layout (location = 0) out vec4 color;"), program.fragment());
        String numbered = FRAGMENT.replace("out vec4 color;", "layout (location = 0) out vec4 color;");
        assertEquals(program.fragment(), GlslTranslator.translate(VERTEX, numbered).fragment());
    }

    @Test
    void theVertexShaderEndsByConvertingClipSpace() {
        String vertex = program.vertex();
        assertTrue(vertex.contains("void aengine_main() {"), vertex);
        assertTrue(vertex.indexOf("constant_id = 0") > vertex.indexOf("void aengine_main()"), vertex);
        String end = vertex.substring(vertex.indexOf("void main()"));
        assertTrue(end.contains("aengine_main();"), end);
        assertTrue(end.contains("gl_Position.y *= aengine_Up;"), end);
        assertTrue(end.contains("gl_Position.z = (gl_Position.z + gl_Position.w) * 0.5;"), end);
        assertFalse(program.fragment().contains("aengine_main"), program.fragment());
    }

    @Test
    void aLooseUniformIsRefusedAsOnOpenGL() {
        assertTrue(refusal(VERTEX.replace("out vec3 v_Normal;", "out vec3 v_Normal;\nuniform vec4 u_Color;"), FRAGMENT)
            .contains("'u_Color'"));
        assertTrue(refusal(VERTEX, FRAGMENT.replace("layout (binding = 0) uniform", "uniform")).contains("'u_Textures'"));
    }

    @Test
    void aBlockWithANumberNoOneFillsIsRefused() {
        assertTrue(refusal(VERTEX.replace("binding = 1", "binding = 2"), FRAGMENT).contains("'Draw'"));
    }

    @Test
    void linesKeepTheirNumbers() {
        assertEquals(lineOf(VERTEX, "gl_Position = u_ViewProjection"), lineOf(program.vertex(), "gl_Position = u_ViewProjection"));
        assertEquals(lineOf(FRAGMENT, "void main"), lineOf(program.fragment(), "void main"));
    }

    @Test
    void everyShaderOfTheEngineCompiles() {
        compiles(VERTEX, FRAGMENT);
        compiles(FileUtils.readResource("/shaders/engine/grid.vert"), FileUtils.readResource("/shaders/engine/grid.frag"));
        compiles(FileUtils.readResource("/shaders/engine/texture.vert"),
                 FileUtils.readAndInjectResource("/shaders/engine/texture.frag", 32));
    }

    @Test
    void codeInCommentsIsNotTranslated() {
        String vertex = VERTEX.replace("void main() {", """
            /* Kept for later:
            uniform float u_Old;
            */
            // Runs before void main() ends.
            void main() {""");
        String fragment = FRAGMENT.replace("void main() {", """
            /*
            in vec3 v_Old;
            */
            void main() {""");
        compiles(vertex, fragment);
        Program commented = GlslTranslator.translate(vertex, fragment);
        assertEquals(lineOf(vertex, "gl_Position = u_ViewProjection"), lineOf(commented.vertex(), "gl_Position = u_ViewProjection"));
        assertEquals(lineOf(fragment, "color = texture"), lineOf(commented.fragment(), "color = texture"));
    }

    @Test
    void aMistakeIsReportedOnItsLine() {
        Program broken = GlslTranslator.translate(VERTEX.replace("v_Index = 1.0;", "v_Index = nothing;"), FRAGMENT);
        String message = assertThrows(IllegalStateException.class,
            () -> VulkanShader.compile(broken.vertex(), true)).getMessage();
        assertTrue(message.contains(":" + (lineOf(VERTEX, "v_Index = 1.0;") + 1) + ":") && message.contains("nothing"), message);
    }

    private static void compiles(String vertex, String fragment) {
        Program program = GlslTranslator.translate(vertex, fragment);
        for (boolean first : new boolean[] { true, false }) {
            ByteBuffer code = VulkanShader.compile(first ? program.vertex() : program.fragment(), first);
            assertEquals(0x07230203, code.getInt(0), "SPIR-V's magic number");
            MemoryUtil.memFree(code);
        }
    }

    private static String refusal(String vertex, String fragment) {
        return assertThrows(IllegalArgumentException.class, () -> GlslTranslator.translate(vertex, fragment)).getMessage();
    }

    private static int lineOf(String source, String text) {
        return (int) source.substring(0, source.indexOf(text)).chars().filter(c -> c == '\n').count();
    }
}
