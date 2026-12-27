package com.aengine.graphics.vulkan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The API passes textures as numbers; Vulkan has none, so the backend gives them. */
class TextureTableTest {

    private final TextureTable table = new TextureTable();

    @Test
    void noHandleIsZero() {
        assertNotEquals(0, table.add(100L));   // 0 is "no texture" to the renderers
    }

    @Test
    void eachHandleFindsItsOwnView() {
        int first = table.add(100L), second = table.add(200L);
        assertEquals(100L, table.view(first));
        assertEquals(200L, table.view(second));
    }

    @Test
    void aRemovedHandleIsUsedAgain() {
        int first = table.add(100L), second = table.add(200L);
        table.remove(first);
        assertEquals(first, table.add(300L));
        assertEquals(300L, table.view(first));
        assertEquals(200L, table.view(second));
    }

    @Test
    void anUnknownOrRemovedHandleIsRefusedByNumber() {
        int removed = table.add(100L);
        table.remove(removed);
        for (int handle : new int[] { removed, 0, -1, 77 }) {
            String message = assertThrows(IllegalArgumentException.class, () -> table.view(handle)).getMessage();
            assertTrue(message.contains(String.valueOf(handle)), message);
        }
        assertThrows(IllegalArgumentException.class, () -> table.remove(removed));
    }
}
