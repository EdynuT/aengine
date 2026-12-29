package com.aengine.aegis;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.core.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A title that folds the column under it. */
class AegisFoldoutTest {

    private final TestShell    shell  = new TestShell();
    private final AegisLayout  layout = shell.layout;
    private final AegisWidgets ae     = shell.ae;
    private int section, field, more, after;

    @BeforeEach
    void build() {
        section = ae.foldout(shell.root, "sectionTransform", "Transform");
        field   = ae.textField(ae.foldoutContent(section), "fieldName");
        more    = ae.button(ae.foldoutHeader(section), "buttonMore", "...");
        after   = ae.button(shell.root, "buttonAfter", "After");
        shell.frame();
    }

    private void click(int node) {
        shell.pointerAt(layout.x(node) + layout.width(node) * 0.5f, layout.y(node) + layout.height(node) * 0.5f);
        shell.frame();
        shell.press();
        shell.frame();
        shell.release();
        shell.frame();
    }

    @Test
    void aClickFoldsItAndAnotherOpensIt() {
        float open = layout.y(after);
        assertTrue(ae.isFoldoutOpen(section));
        click(section);
        assertTrue(ae.wasChanged(section));
        shell.frame();
        assertFalse(ae.isFoldoutOpen(section));
        assertTrue(layout.y(after) < open, "what is after it moves up");
        click(section);
        shell.frame();
        assertEquals(open, layout.y(after));
    }

    @Test
    void spaceAndEnterFoldItToo() {
        shell.tree.focus(section);
        ae.key(Keys.SPACE, 0, false);
        shell.frame();
        assertFalse(ae.isFoldoutOpen(section));
        ae.key(Keys.ENTER, 0, false);
        shell.frame();
        assertTrue(ae.isFoldoutOpen(section));
    }

    @Test
    void aFoldedSectionTakesNoRoomAndNoTabStop() {
        ae.setFoldoutOpen(section, false);
        shell.frame();
        assertEquals(layout.height(ae.foldoutHeader(section)), layout.height(ae.foldoutColumn(section)));
        shell.tree.focus(section);
        for (int stop : new int[] { more, after }) {
            ae.key(Keys.TAB, 0, false);
            shell.frame();
            assertEquals(stop, shell.tree.focused());
        }
    }

    @Test
    void foldedWithTheFocusInsideTheTitleTakesIt() {
        shell.tree.focus(field);
        ae.setFoldoutOpen(section, false);
        assertEquals(section, shell.tree.focused());
    }

    /** The button at the right of the title is a button: pressing it folds nothing. */
    @Test
    void aButtonInTheHeaderIsNotTheTitle() {
        assertTrue(layout.x(more) >= layout.x(section) + layout.width(section));
        click(more);
        assertTrue(ae.wasActivated(more));
        assertTrue(ae.isFoldoutOpen(section));
    }

    @Test
    void itsNameIsItsAddressAndItsPartsHaveNone() {
        assertEquals("sectionTransform", ae.addressOf(section));
        assertEquals("fieldName", ae.addressOf(field));
        assertThrows(IllegalArgumentException.class, () -> ae.foldout(shell.root, "Transform", "Transform"));
    }
}
