package com.aengine.core;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** What the mouse buttons are said to be, from what the window reports. */
class InputTest {

    private static final int LEFT = Keys.MOUSE_LEFT, RIGHT = Keys.MOUSE_RIGHT;

    @AfterEach
    void letGo() {
        Input.mouseButton(LEFT, GLFW_RELEASE, 0);
        Input.beginFrame();
    }

    @Test
    void aClickShorterThanAFrameIsSeenForOneFrame() {
        Input.beginFrame();
        Input.mouseButton(LEFT, GLFW_PRESS, 0);
        Input.mouseButton(LEFT, GLFW_RELEASE, 0);
        assertTrue(Input.isMouseButtonPressed(LEFT));
        assertFalse(Input.isMouseButtonPressed(RIGHT));
        assertEquals(2, Input.eventCount());

        Input.beginFrame();
        assertFalse(Input.isMouseButtonPressed(LEFT));
    }

    @Test
    void aButtonHeldIsSeenUntilTheFrameItIsLetGoIn() {
        Input.beginFrame();
        Input.mouseButton(LEFT, GLFW_PRESS, 0);
        assertTrue(Input.isMouseButtonPressed(LEFT));
        Input.beginFrame();
        assertTrue(Input.isMouseButtonPressed(LEFT));
        Input.beginFrame();
        Input.mouseButton(LEFT, GLFW_RELEASE, 0);
        assertFalse(Input.isMouseButtonPressed(LEFT));
    }
}
