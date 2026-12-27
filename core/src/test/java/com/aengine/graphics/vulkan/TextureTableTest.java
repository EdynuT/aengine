package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.TextureTable.Texture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The API passes textures as numbers; Vulkan has none, so the backend gives them. */
class TextureTableTest {

    private final TextureTable table = new TextureTable();

    @Test
    void noHandleIsZero() {
        assertNotEquals(0, table.add(image(100L)));   // 0 is "no texture" to the renderers
    }

    @Test
    void eachHandleFindsItsOwnImage() {
        int first = table.add(image(100L)), second = table.add(image(200L));
        assertEquals(image(100L), table.get(first));
        assertEquals(image(200L), table.get(second));
    }

    @Test
    void aRemovedHandleIsUsedAgain() {
        int first = table.add(image(100L)), second = table.add(image(200L));
        table.remove(first);
        assertEquals(first, table.add(image(300L)));
        assertEquals(image(300L), table.get(first));
        assertEquals(image(200L), table.get(second));
    }

    @Test
    void anUnknownOrRemovedHandleIsRefusedByNumber() {
        int removed = table.add(image(100L));
        table.remove(removed);
        for (int handle : new int[] { removed, 0, -1, 77 }) {
            String message = assertThrows(IllegalArgumentException.class, () -> table.get(handle)).getMessage();
            assertTrue(message.contains(String.valueOf(handle)), message);
        }
        assertThrows(IllegalArgumentException.class, () -> table.remove(removed));
    }

    @Test
    void aReplacedImageKeepsItsHandle() {
        int handle = table.add(image(100L));
        table.replace(handle, image(200L));
        assertEquals(image(200L), table.get(handle));
        assertNotEquals(handle, table.add(image(300L)));
    }

    @Test
    void aFreedHandleCannotBeReplaced() {
        int removed = table.add(image(100L));
        table.remove(removed);
        assertThrows(IllegalArgumentException.class, () -> table.replace(removed, image(200L)));
    }

    private static Texture image(long view) { return new Texture(view, 7L); }
}
