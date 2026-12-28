package com.aengine.aegis;

import com.aengine.core.Keys;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Buttons, toggle buttons and menu items that belong to an action, and take everything from it. */
class AegisActionWidgetsTest {

    private final TestShell    shell   = new TestShell();
    private final AegisWidgets ae      = shell.ae;
    private final AegisActions actions = shell.aegis.actions();
    private final List<String> ran     = new ArrayList<>();
    private boolean canSave = true, gridShown;

    @BeforeEach
    void register() {
        shell.aegis.loadIcons("/icons/icons.json", 18.0f);
        actions.add("scene.save", "Save scene", "save", "Ctrl+S", () -> ran.add("save")).enabledWhen(() -> canSave);
        actions.add("view.grid", "Grid", null, null, () -> gridShown = !gridShown).checkedWhen(() -> gridShown);
    }

    /** A frame as the editor runs one: the widgets, then what they asked for. */
    private void frameAndRun() {
        shell.frame();
        actions.runAsked();
    }

    @Test
    void clickingAnActionButtonAsksForItsAction() {
        int button = ae.actionButton(shell.root, "buttonSave", "scene.save");
        shell.click(button);
        assertEquals(List.of(), ran, "not in the middle of the frame");
        actions.runAsked();
        assertEquals(List.of("save"), ran);
    }

    @Test
    void theKeyboardAsksToo() {
        int button = ae.actionButton(shell.root, "buttonSave", "scene.save");
        shell.frame();
        shell.tree.focus(button);
        shell.key(Keys.SPACE);
        actions.runAsked();
        assertEquals(List.of("save"), ran);
    }

    @Test
    void aButtonShowsTheIconAndSaysTheRestInItsTooltip() {
        int button = ae.actionButton(shell.root, "buttonSave", "scene.save");
        shell.frame();
        assertEquals("", ae.shownText(button));
        assertEquals("Save scene (Ctrl+S)", ae.shownTooltip(button));
    }

    @Test
    void aButtonOfAnActionWithNoIconShowsItsText() {
        int button = ae.actionButton(shell.root, "buttonGrid", "view.grid");
        shell.frame();
        assertEquals("Grid", ae.shownText(button));
        assertNull(ae.shownTooltip(button), "it would only repeat the text");
    }

    @Test
    void aButtonIsDisabledWhileItsActionIs() {
        int button = ae.actionButton(shell.root, "buttonSave", "scene.save");
        canSave = false;
        shell.click(button);
        assertFalse(ae.isEnabled(button));
        actions.runAsked();
        assertEquals(List.of(), ran);
        canSave = true;
        shell.frame();
        assertTrue(ae.isEnabled(button));
    }

    @Test
    void aToggleFollowsCheckedWhenAndNotTheClick() {
        int toggle = ae.actionToggle(shell.root, "toggleGrid", "view.grid");
        shell.click(toggle);
        actions.runAsked();
        shell.frame();
        assertTrue(gridShown);
        assertTrue(ae.isChecked(toggle));

        actions.find("view.grid").enabledWhen(() -> true).checkedWhen(() -> false);   // the click changes nothing
        shell.click(toggle);
        shell.frame();
        assertFalse(ae.isChecked(toggle));
    }

    @Test
    void aToggleNeedsAnActionThatIsOnOrOff() {
        assertThrows(IllegalArgumentException.class, () -> ae.actionToggle(shell.root, "toggleSave", "scene.save"));
    }

    @Test
    void aMenuItemShowsTheActionsTextShortcutAndTick() {
        int menu = ae.menu(ae.menuBar(shell.root, "menuBarMain"), "menuFile", "File");
        int save = ae.actionItem(menu, "menuItemSave", "scene.save"), grid = ae.actionItem(menu, "menuItemGrid", "view.grid");
        gridShown = true;
        frameAndRun();
        assertEquals("Save scene", ae.shownText(save));
        assertEquals("Ctrl+S", ae.shownShortcut(save));
        assertTrue(ae.isChecked(grid));
        assertNull(ae.shownTooltip(save));
    }

    @Test
    void aMenuItemChosenAsksForItsAction() {
        int menu = ae.menu(ae.menuBar(shell.root, "menuBarMain"), "menuFile", "File");
        ae.actionItem(menu, "menuItemSave", "scene.save");
        shell.frame();
        shell.key(Keys.F10);
        shell.key(Keys.DOWN);
        shell.key(Keys.ENTER);
        actions.runAsked();
        assertEquals(List.of("save"), ran);
    }

    @Test
    void changingAShortcutChangesTheMenuAndTheTooltip() {
        int button = ae.actionButton(shell.root, "buttonSave", "scene.save");
        int item   = ae.actionItem(ae.menu(ae.menuBar(shell.root, "menuBarMain"), "menuFile", "File"), "menuItemSave", "scene.save");
        shell.frame();
        actions.setShortcuts(Map.of("scene.save", "F2"));
        shell.frame();
        assertEquals("Save scene (F2)", ae.shownTooltip(button));
        assertEquals("F2", ae.shownShortcut(item));
    }

    @Test
    void anUnknownActionIsRefusedByName() {
        String message = assertThrows(IllegalArgumentException.class,
            () -> ae.actionButton(shell.root, "buttonBurn", "scene.burn")).getMessage();
        assertTrue(message.contains("scene.burn"), message);
    }

    @Test
    void oneTranslationReachesTheButtonTheMenuAndTheTooltip() throws Exception {
        int button = ae.actionButton(shell.root, "buttonSave", "scene.save"), grid = ae.actionButton(shell.root, "buttonGrid", "view.grid");
        int item   = ae.actionItem(ae.menu(ae.menuBar(shell.root, "menuBarMain"), "menuFile", "File"), "menuItemSave", "scene.save");
        AegisLocale locale = AegisLocale.parse(new StringReader("""
            { "name": "Português", "format": 1, "action.scene.save": "Salvar cena", "action.view.grid": "Grade" }"""), "test");
        ae.applyLocale(locale);
        shell.frame();
        assertEquals("Salvar cena (Ctrl+S)", ae.shownTooltip(button));
        assertEquals("Salvar cena", ae.shownText(item));
        assertEquals("Grade", ae.shownText(grid));
        assertEquals(java.util.Set.of(), locale.unused());
        assertEquals(java.util.Set.of("menuBarMain.menuFile"), locale.missing().keySet(), "the action's widgets have no text of their own to translate");

        ae.applyLocale(AegisLocale.english());
        shell.frame();
        assertEquals("Save scene (Ctrl+S)", ae.shownTooltip(button));
    }

    @Test
    void aFrameWhereNothingIsAskedAllocatesNothing() {
        ae.actionButton(shell.root, "buttonSave", "scene.save");
        ae.actionToggle(shell.root, "toggleGrid", "view.grid");
        for (int i = 0; i < 20_000; i++) frameAndRun();
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000; i++) frameAndRun();
        long each = (threads.getCurrentThreadAllocatedBytes() - before) / 1_000;
        assertEquals(0, each, "bytes a frame");
    }
}
