package com.aengine.graphics;

import org.junit.jupiter.api.Test;

import static com.aengine.graphics.GraphicsAPI.OPENGL;
import static com.aengine.graphics.GraphicsAPI.VULKAN;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Reading the backend asked for, as {@code -Daengine.api} gives it. */
class GraphicsAPITest {

    @Test
    void openGLIsTheDefault() {
        assertEquals(OPENGL, GraphicsAPI.named(null));
        assertEquals(OPENGL, GraphicsAPI.named(" "));
    }

    @Test
    void theNameIsReadInAnyCase() {
        assertEquals(VULKAN, GraphicsAPI.named("Vulkan"));
        assertEquals(OPENGL, GraphicsAPI.named("OpenGL"));
    }

    @Test
    void anUnknownOrUnfinishedApiGivesOpenGL() {
        assertEquals(OPENGL, GraphicsAPI.named("vulcan"));
        assertEquals(OPENGL, GraphicsAPI.named("directx12"));
    }
}
