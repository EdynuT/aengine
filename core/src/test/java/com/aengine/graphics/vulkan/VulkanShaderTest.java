package com.aengine.graphics.vulkan;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The compiler shared by all shaders. What the engine's own compile to is in {@link GlslTranslatorTest}. */
class VulkanShaderTest {

    private static final String GOOD = "#version 450\nvoid main() { gl_Position = vec4(0.0); }";

    @AfterEach
    void release() { VulkanShader.releaseCompiler(); }

    @Test
    void aMistakeDoesNotSpoilTheNextShader() {
        assertThrows(IllegalStateException.class, () -> VulkanShader.compile("#version 450\nvoid main() { x }", true));
        assertEquals(0x07230203, ByteBuffer.wrap(compile()).order(java.nio.ByteOrder.nativeOrder()).getInt(), "SPIR-V's number");
    }

    @Test
    void compilesAgainAfterTheCompilerIsReleased() {
        byte[] first = compile();
        VulkanShader.releaseCompiler();
        VulkanShader.releaseCompiler();   // nothing to release
        assertArrayEquals(first, compile());
    }

    private static byte[] compile() {
        ByteBuffer code = VulkanShader.compile(GOOD, true);
        byte[] bytes = new byte[code.remaining()];
        code.get(bytes);
        MemoryUtil.memFree(code.rewind());
        return bytes;
    }
}
