package com.aengine.graphics.vulkan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The engine measures from the top left; Vulkan refuses rectangles that start outside the target. */
class ScissorTest {

    @Test
    void theWindowIsMeasuredFromTheTop() {
        assertEquals(new Scissor(10, 20, 30, 40), on(PassKind.WINDOW, 10, 20, 30, 40));
    }

    @Test
    void anImageIsFlipped() {
        assertEquals(new Scissor(10, 40, 30, 40), on(PassKind.IMAGE, 10, 20, 30, 40));
    }

    @Test
    void whatFallsOutsideIsCutOff() {
        assertEquals(new Scissor(0, 0, 20, 35),     on(PassKind.WINDOW, -10, -5, 30, 40));
        assertEquals(new Scissor(190, 90, 10, 10),  on(PassKind.WINDOW, 190, 90, 30, 40));
        assertEquals(new Scissor(0, 65, 20, 35),    on(PassKind.IMAGE, -10, -5, 30, 40));
        assertEquals(new Scissor(0, 0, 200, 100),   on(PassKind.WINDOW, -5, -5, Integer.MAX_VALUE, Integer.MAX_VALUE));
    }

    @Test
    void whollyOutsideIsEmpty() {
        for (int x : new int[] { 300, -300 }) {
            Scissor empty = on(PassKind.WINDOW, x, 20, 30, 40);
            assertEquals(0, empty.width());
            assertTrue(empty.x() >= 0 && empty.x() <= 200, empty.toString());
        }
        assertEquals(0, on(PassKind.IMAGE, 10, 20, -5, 40).width());
        assertEquals(0, on(PassKind.IMAGE, 10, 20, 30, -5).height());
    }

    private static Scissor on(PassKind kind, int x, int y, int width, int height) {
        return Scissor.of(x, y, width, height, 200, 100, kind);
    }
}
