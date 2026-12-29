package com.aengine.aegis;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.core.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A button that opens a menu under itself. */
class AegisMenuButtonTest {

    private final TestShell    shell  = new TestShell();
    private final AegisLayout  layout = shell.layout;
    private final AegisWidgets ae     = shell.ae;
    private int button, menu, empty, cube;

    @BeforeEach
    void build() {
        button = ae.menuButton(shell.root, "buttonCreate", "Create");
        menu   = ae.contextMenu("menuCreateHere");
        empty  = ae.menuItem(menu, "menuItemEmpty", "Empty");
        cube   = ae.menuItem(menu, "menuItemCube", "Cube");
        ae.setButtonMenu(button, menu);
        shell.frame();
    }

    private void click(int node) {
        shell.pointerAt(layout.x(node) + 10.0f, layout.y(node) + layout.height(node) * 0.5f);
        shell.frame();
        shell.press();
        shell.frame();
        shell.release();
        shell.frame();
    }

    @Test
    void aClickOpensTheMenuUnderIt() {
        click(button);
        assertTrue(ae.isMenuOpen(menu));
        assertFalse(ae.wasActivated(button));
        assertEquals(layout.y(button) + layout.height(button), layout.y(menu));
        assertEquals(layout.x(button), layout.x(menu));
        assertEquals(button, ae.contextTarget());
        click(cube);
        assertTrue(ae.wasActivated(cube));
        assertFalse(ae.isMenuOpen(menu));
    }

    @Test
    void aClickOnItWithTheMenuOpenClosesIt() {
        click(button);
        click(button);
        assertFalse(ae.isMenuOpen(menu));
        click(button);
        assertTrue(ae.isMenuOpen(menu));
    }

    @Test
    void theKeyboardOpensItOnTheFirstItem() {
        for (int key : new int[] { Keys.SPACE, Keys.ENTER }) {
            shell.tree.focus(button);
            ae.key(key, 0, false);
            shell.frame();
            assertTrue(ae.isMenuOpen(menu));
            ae.key(Keys.ENTER, 0, false);
            shell.frame();
            assertTrue(ae.wasActivated(empty));
            assertFalse(ae.isMenuOpen(menu));
        }
    }

    /** One menu serves many buttons, as each component's does. */
    @Test
    void aMenuSharedByButtonsSaysWhichOpenedIt() {
        int other = ae.menuButton(shell.root, "buttonOther", "Other");
        ae.setButtonMenu(other, menu);
        shell.frame();
        click(other);
        assertEquals(other, ae.contextTarget());
        click(empty);
        assertEquals(other, ae.contextTarget(), "still, as the item is reported");
    }

    @Test
    void onlyAContextMenuCanBeGiven() {
        assertThrows(IllegalArgumentException.class, () -> ae.setButtonMenu(button, button));
        assertThrows(IllegalArgumentException.class, () -> ae.setButtonMenu(menu, menu));
    }
}
