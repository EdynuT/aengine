package com.aengine.aegis;

import com.aengine.core.Keys;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the editor can do, by name: asked for by widgets and keys, run once the input is read. */
class AegisActionsTest {

    private final AegisActions actions = new AegisActions();
    private final List<String> ran = new ArrayList<>();
    private boolean canUndo = true;

    private AegisActions.Action save, undo, delete, play;

    @BeforeEach
    void register() {
        save   = actions.add("scene.save",  "Save scene", "save", "Ctrl+S", () -> ran.add("save"));
        undo   = actions.add("edit.undo",   "Undo",       "undo", "Ctrl+Z", () -> ran.add("undo")).enabledWhen(() -> canUndo).yieldsToTyping();
        delete = actions.add("edit.delete", "Delete",     null,   "Delete", () -> ran.add("delete"));
        play   = actions.add("play.toggle", "Play",       "play", "F5",     () -> ran.add("play"));
    }

    // ── Running ──────────────────────────────────────────────────────────────────────

    @Test
    void anActionRunsOnlyWhenAskedActionsRun() {
        actions.ask(save);
        assertEquals(List.of(), ran);
        actions.runAsked();
        assertEquals(List.of("save"), ran);
        actions.runAsked();
        assertEquals(List.of("save"), ran, "once");
    }

    @Test
    void actionsRunInTheOrderAsked() {
        actions.ask(undo);
        actions.ask(save);
        actions.ask(undo);
        actions.runAsked();
        assertEquals(List.of("undo", "save", "undo"), ran);
    }

    @Test
    void aDisabledActionDoesNotRunEvenIfAskedBefore() {
        actions.ask(undo);
        canUndo = false;
        actions.runAsked();
        assertEquals(List.of(), ran);
    }

    @Test
    void anActionAskedByAnActionRunsInTheNextRun() {
        AegisActions.Action both = actions.add("scene.saveAndPlay", "Save and play", null, null, () -> { ran.add("both"); actions.ask(play); });
        actions.ask(both);
        actions.runAsked();
        assertEquals(List.of("both"), ran);
        actions.runAsked();
        assertEquals(List.of("both", "play"), ran);
    }

    @Test
    void anActionThatFailsDoesNotRunAgainNorTakeTheOthersAway() {
        AegisActions.Action broken = actions.add("test.broken", "Broken", null, null, () -> { throw new IllegalStateException("broken"); });
        actions.ask(broken);
        actions.ask(save);
        assertThrows(IllegalStateException.class, actions::runAsked);
        actions.runAsked();
        assertEquals(List.of("save"), ran);
    }

    // ── Names ────────────────────────────────────────────────────────────────────────

    @Test
    void anActionIsFoundByItsName() {
        assertSame(save, actions.find("scene.save"));
        assertNull(actions.find("scene.burn"));
        assertEquals(List.of(save, undo, delete, play), List.copyOf(actions.all()), "in the order they were added");
    }

    @Test
    void twoActionsWithOneNameAreRefused() {
        assertThrows(IllegalStateException.class, () -> actions.add("scene.save", "Save", null, null, () -> { }));
    }

    @Test
    void aNameWithoutAGroupIsRefused() {
        for (String wrong : List.of("save", ".save", "scene.", "Scene.save", "scene save", "scene.save.all")) {
            assertThrows(IllegalArgumentException.class, () -> actions.add(wrong, "Save", null, null, () -> { }), wrong);
        }
    }

    // ── Keys ─────────────────────────────────────────────────────────────────────────

    @Test
    void aKeyAsksForItsAction() {
        assertTrue(actions.key(Keys.S, Keys.MOD_CONTROL, false));
        assertFalse(actions.key(Keys.S, 0, false), "S alone is not Ctrl+S");
        actions.runAsked();
        assertEquals(List.of("save"), ran);
    }

    @Test
    void theKeyOfAnActionThatCannotRunIsLeftToTheWidgets() {
        canUndo = false;
        assertFalse(actions.key(Keys.Z, Keys.MOD_CONTROL, false));
    }

    @Test
    void aPlainKeyAndAnActionThatYieldsAreLeftToTheTextField() {
        assertFalse(actions.key(Keys.DELETE, 0, true), "it deletes a letter");
        assertFalse(actions.key(Keys.Z, Keys.MOD_CONTROL, true), "it undoes the typing");
        assertTrue(actions.key(Keys.DELETE, 0, false));
        assertTrue(actions.key(Keys.Z, Keys.MOD_CONTROL, false));
    }

    @Test
    void ctrlSAndF5WorkWhileTyping() {
        assertTrue(actions.key(Keys.S, Keys.MOD_CONTROL, true));
        assertTrue(actions.key(Keys.F5, 0, true));
    }

    @Test
    void altGrAsksForNothing() {
        assertFalse(actions.key(Keys.S, Keys.MOD_CONTROL | Keys.MOD_ALT, true));
    }

    @Test
    void twoDefaultsOnOneKeyAreRefused() {
        assertThrows(IllegalStateException.class, () -> actions.add("scene.send", "Send", null, "Ctrl+S", () -> { }));
    }

    // ── The user's own keys ──────────────────────────────────────────────────────────

    /** Null values too, which {@link Map#of} refuses. */
    private static Map<String, String> chosen(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    @Test
    void aChosenShortcutReplacesTheDefault() {
        assertEquals(List.of(), actions.setShortcuts(chosen("scene.save", "Ctrl+Shift+S")));
        assertEquals("Ctrl+Shift+S", save.shortcutText());
        assertFalse(actions.key(Keys.S, Keys.MOD_CONTROL, false));
        assertTrue(actions.key(Keys.S, Keys.MOD_CONTROL | Keys.MOD_SHIFT, false));
    }

    @Test
    void nullTakesTheShortcutAway() {
        assertEquals(List.of(), actions.setShortcuts(chosen("scene.save", null)));
        assertNull(save.shortcutText());
        assertFalse(actions.key(Keys.S, Keys.MOD_CONTROL, false));
    }

    @Test
    void theChosenShortcutWinsOverADefaultOnTheSameKey() {
        List<String> warnings = actions.setShortcuts(chosen("play.toggle", "Ctrl+S"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("scene.save") && warnings.getFirst().contains("play.toggle"), warnings.getFirst());
        actions.key(Keys.S, Keys.MOD_CONTROL, false);
        actions.runAsked();
        assertEquals(List.of("play"), ran);
        assertNull(save.shortcutText());
    }

    @Test
    void ofTwoChosenOnOneKeyTheFirstWins() {
        List<String> warnings = actions.setShortcuts(chosen("scene.save", "F9", "play.toggle", "F9"));
        assertEquals(1, warnings.size());
        assertEquals("F9", save.shortcutText());
        assertNull(play.shortcutText());
    }

    @Test
    void twoActionsMaySwapTheirKeys() {
        assertEquals(List.of(), actions.setShortcuts(chosen("scene.save", "F5", "play.toggle", "Ctrl+S")));
        assertEquals("F5", save.shortcutText());
        assertEquals("Ctrl+S", play.shortcutText());
    }

    @Test
    void aFixedShortcutCannotBeChangedNorTaken() {
        AegisActions.Action rescue = actions.add("look.factory", "Factory look", null, "Ctrl+Shift+F12", () -> ran.add("rescue")).fixed();
        List<String> warnings = actions.setShortcuts(chosen("look.factory", "F1", "scene.save", "Ctrl+Shift+F12"));
        assertEquals(2, warnings.size(), warnings.toString());
        assertEquals("Ctrl+Shift+F12", rescue.shortcutText());
        assertEquals("Ctrl+S", save.shortcutText(), "a choice that cannot be is as if not made");
    }

    @Test
    void eachWrongEntryIsAWarningAndTheRestIsApplied() {
        List<String> warnings = actions.setShortcuts(chosen("scene.burn", "F1", "edit.undo", "Ctrl+Banana", "scene.save", "F2"));
        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("scene.burn"), warnings.get(0));
        assertTrue(warnings.get(1).contains("Banana"), warnings.get(1));
        assertEquals("Ctrl+Z", undo.shortcutText(), "keeps its own");
        assertEquals("F2", save.shortcutText());
    }

    @Test
    void choosingAgainStartsFromTheDefaults() {
        actions.setShortcuts(chosen("scene.save", "F2"));
        actions.setShortcuts(chosen());
        assertEquals("Ctrl+S", save.shortcutText());
    }

    // ── State ────────────────────────────────────────────────────────────────────────

    @Test
    void anActionIsCheckableOnlyIfItSaysWhen() {
        boolean[] shown = { false };
        AegisActions.Action grid = actions.add("view.grid", "Grid", "grid", null, () -> { }).checkedWhen(() -> shown[0]);
        assertTrue(grid.isCheckable());
        assertFalse(grid.isChecked());
        shown[0] = true;
        assertTrue(grid.isChecked());
        assertFalse(save.isCheckable());
        assertFalse(save.isChecked());
    }
}
