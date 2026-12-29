package com.aengine.aegis;

import com.aengine.core.Keys;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keys written as text, in the code and in the user's preferences. */
class AegisShortcutTest {

    @Test
    void aShortcutIsReadFromItsText() {
        assertEquals(List.of(new AegisShortcut(Keys.S, Keys.MOD_CONTROL)), AegisShortcut.parse("Ctrl+S"));
        assertEquals(List.of(new AegisShortcut(Keys.F5, 0)), AegisShortcut.parse("F5"));
        assertEquals(List.of(new AegisShortcut(Keys.F12, Keys.MOD_CONTROL | Keys.MOD_SHIFT)), AegisShortcut.parse("ctrl + shift + f12"));
    }

    @Test
    void severalAreSeparatedByCommas() {
        assertEquals(List.of(new AegisShortcut(Keys.Y, Keys.MOD_CONTROL), new AegisShortcut(Keys.Z, Keys.MOD_CONTROL | Keys.MOD_SHIFT)),
            AegisShortcut.parse("Ctrl+Y, Ctrl+Shift+Z"));
    }

    @Test
    void everyKeyIsWrittenAsItIsRead() {
        for (String text : List.of("A", "0", "F1", "Delete", "Escape", "Space", "PageUp", "Comma", "Ctrl+Shift+Alt+Home")) {
            assertEquals(text, AegisShortcut.parse(text).getFirst().toString());
        }
    }

    @Test
    void whatIsNotAKeyIsRefusedByName() {
        for (String wrong : List.of("Ctrl+Banana", "Ctrl+", "Ctrl", "", "S+Ctrl", "Ctrl+S,", "Ctrl+Ctrl+S")) {
            String message = assertThrows(IllegalArgumentException.class, () -> AegisShortcut.parse(wrong), wrong).getMessage();
            assertTrue(message.contains("\"" + wrong + "\""), message);
        }
    }

    @Test
    void theModifiersAreExactlyTheOnesWritten() {
        AegisShortcut ctrlR = AegisShortcut.parse("Ctrl+R").getFirst();
        assertTrue(ctrlR.matches(Keys.R, Keys.MOD_CONTROL));
        assertTrue(ctrlR.matches(Keys.R, Keys.MOD_CONTROL | 0x10), "Caps Lock on is not a key held");
        assertFalse(ctrlR.matches(Keys.R, Keys.MOD_CONTROL | Keys.MOD_ALT), "AltGr+R types a character");
        assertFalse(ctrlR.matches(Keys.R, Keys.MOD_CONTROL | Keys.MOD_SUPER), "the system's own shortcuts");
        assertFalse(ctrlR.matches(Keys.R, 0));
        assertFalse(ctrlR.matches(Keys.T, Keys.MOD_CONTROL));
    }
}
