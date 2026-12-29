package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.aegis.AegisActions;
import com.aengine.core.Keys;
import com.aengine.editor.handles.Tool;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The editor's actions: when each can be used, what its key does, and that each is translated. */
class EditorActionsTest {

    private final AegisActions actions = new AegisActions();
    private final FakeEditor editor = new FakeEditor();

    @BeforeEach
    void register() { EditorActions.register(actions, editor, editor); }

    @Test
    void everyActionHasAPortugueseText() throws Exception {
        JsonObject texts = JsonParser.parseString(Files.readString(Path.of("src/dist/lang/pt-BR.json"))).getAsJsonObject();
        for (AegisActions.Action action : actions.all()) {
            assertTrue(texts.has("action." + action.name()), "pt-BR.json has no \"action." + action.name() + "\"");
        }
        for (String key : texts.keySet()) {
            if (key.startsWith("action.")) assertNotNull(actions.find(key.substring(7)), "there is no action for \"" + key + "\"");
        }
    }

    /** What the editor's fonts are baked with: Latin-1 and the punctuation of typeset text. */
    @Test
    void everyPortugueseLetterIsInTheFonts() throws Exception {
        String texts = Files.readString(Path.of("src/dist/lang/pt-BR.json"));
        texts.chars().filter(c -> c > 255 && "–—‘’“”•…€™".indexOf(c) < 0)
             .forEach(c -> fail("the fonts are baked without \"" + (char) c + "\""));
    }

    @Test
    void nothingChangesTheSceneWhilePlaying() {
        editor.undoable = editor.redoable = editor.selected = editor.inside = true;
        String[] changing = { "scene.save", "edit.undo", "edit.redo", "edit.delete", "edit.duplicate", "edit.rename", "edit.takeOut",
            "scene.solidGround", "create.cube", "create.quad", "create.empty", "create.child" };
        for (String name : changing) assertTrue(actions.find(name).isEnabled(), name + " while editing");
        editor.playing = true;
        for (String name : changing) assertFalse(actions.find(name).isEnabled(), name + " while playing");
    }

    @Test
    void whatIsDoneToTheSelectionNeedsOne() {
        for (String name : new String[] { "edit.delete", "edit.duplicate", "edit.takeOut", "create.child" }) {
            assertFalse(actions.find(name).isEnabled(), name);
        }
        editor.selected = true;
        assertFalse(actions.find("edit.takeOut").isEnabled(), "it is inside nothing");
        press(Keys.D, Keys.MOD_CONTROL);
        assertEquals(List.of("duplicate"), editor.done);
    }

    @Test
    void theGridIsShownAsOnAndOff() {
        assertTrue(actions.find("view.grid").isChecked());
        editor.toggleGrid();
        assertFalse(actions.find("view.grid").isChecked());
    }

    @Test
    void playStartsTheSceneAndThenStopsIt() {
        press(Keys.F5, 0);
        press(Keys.F5, 0);
        assertEquals(List.of("play", "stop"), editor.done);
    }

    @Test
    void playShowsTheGameAndStopGoesBack() {
        editor.camera = true;
        press(Keys.F5, 0);
        assertEquals("game", editor.front);
        press(Keys.F5, 0);
        assertEquals("viewport", editor.front);

        // The tab that was there may be the Game itself.
        editor.front = "game";
        press(Keys.F5, 0);
        ask("play.stop");
        assertEquals("game", editor.front);
    }

    @Test
    void playWithoutACameraStaysOnTheScene() {
        press(Keys.F5, 0);
        assertEquals("viewport", editor.front);
        assertFalse(editor.gameFocused);
    }

    @Test
    void playDoesNotOpenAGameTabThatWasClosed() {
        editor.camera = true;
        editor.closed.add("game");
        press(Keys.F5, 0);
        assertEquals("viewport", editor.front);
        assertFalse(editor.gameFocused);
    }

    @Test
    void aTabChosenWhilePlayingIsNotTakenBackByStop() {
        editor.camera = true;
        editor.front = "console";
        press(Keys.F5, 0);
        editor.front = "viewport";
        press(Keys.F5, 0);
        assertEquals("viewport", editor.front);
    }

    @Test
    void sideBySidePlayOnlyMovesTheFocus() {
        editor.camera = true;
        editor.gameInTabs = false;
        press(Keys.F5, 0);
        assertTrue(editor.gameFocused);
        press(Keys.F5, 0);
        assertTrue(editor.gameFocused, "there is no tab to go back to");
    }

    @Test
    void lettersAreTheGamesWhileItPlaysInFocus() {
        int[] used = new int[1];
        actions.add("test.letter", "Letter", null, "J", () -> used[0]++);
        editor.camera = true;
        pressWithFocus(Keys.J);
        assertEquals(1, used[0], "while editing it is a shortcut");
        pressWithFocus(Keys.F5);
        pressWithFocus(Keys.J);
        assertEquals(1, used[0]);
        editor.gameFocused = false;
        pressWithFocus(Keys.J);
        assertEquals(2, used[0], "in another panel it is a shortcut again");
        editor.gameFocused = true;
        pressWithFocus(Keys.F5);
        assertFalse(editor.playing, "F5 still stops it");
        pressWithFocus(Keys.J);
        assertEquals(3, used[0], "nothing plays");
    }

    /** As the shell gives a key: the game's comes first when it has the focus. */
    private void pressWithFocus(int key) {
        EditorActions.key(actions, editor, editor, key, 0, false);
        actions.runAsked();
    }

    @Test
    void theToolsAreOnTheKeysOfUnity() {
        int[] keys = { Keys.Q, Keys.W, Keys.E, Keys.R };
        String[] names = { "tool.select", "tool.move", "tool.rotate", "tool.scale" };
        for (int i = 0; i < 4; i++) {
            press(keys[i], 0);
            assertEquals(Tool.values()[i], editor.tool);
            for (int j = 0; j < 4; j++) assertEquals(i == j, actions.find(names[j]).isChecked(), names[j]);
        }
    }

    @Test
    void lettersDoNotChangeToolWhileFlying() {
        editor.lookingAround = true;
        pressWithFocus(Keys.E);
        assertEquals(Tool.MOVE, editor.tool);
        editor.lookingAround = false;
        assertTrue(EditorActions.key(actions, editor, editor, Keys.E, 0, true), "typed in a field, it is the field's");
        actions.runAsked();
        assertEquals(Tool.MOVE, editor.tool);
        pressWithFocus(Keys.E);
        assertEquals(Tool.ROTATE, editor.tool);
    }

    @Test
    void onlyEscapeIsAKeyWhileHolding() {
        editor.holding = editor.selected = editor.sceneFocused = true;
        for (int key : new int[] { Keys.W, Keys.DELETE, Keys.F5, Keys.TAB }) {
            assertFalse(EditorActions.key(actions, editor, editor, key, 0, false), "nor is it the widgets'");
        }
        assertFalse(EditorActions.key(actions, editor, editor, Keys.S, Keys.MOD_CONTROL, false));
        actions.runAsked();
        assertEquals(List.of(), editor.done);
        pressWithFocus(Keys.ESCAPE);
        assertEquals(List.of("giveUp"), editor.done, "and the selection stays");
    }

    private void ask(String action) {
        actions.ask(actions.find(action));
        actions.runAsked();
    }

    @Test
    void escapeClearsTheSelectionOnlyWithTheSceneFocused() {
        editor.selected = true;
        assertFalse(actions.key(Keys.ESCAPE, 0, false), "the key goes on to the widgets");
        editor.sceneFocused = true;
        press(Keys.ESCAPE, 0);
        assertEquals(List.of("clearSelection"), editor.done);
    }

    @Test
    void whatIsTypedKeepsItsKeys() {
        editor.undoable = editor.redoable = editor.selected = true;
        assertFalse(actions.key(Keys.DELETE, 0, true));
        assertFalse(actions.key(Keys.F2, 0, true));
        assertFalse(actions.key(Keys.D, Keys.MOD_CONTROL, true));
        assertFalse(actions.key(Keys.Z, Keys.MOD_CONTROL, true));
        assertFalse(actions.key(Keys.Y, Keys.MOD_CONTROL, true));
        assertTrue(actions.key(Keys.S, Keys.MOD_CONTROL, true), "saving is not the field's");
        assertTrue(actions.key(Keys.F5, 0, true));
    }

    @Test
    void altGrIsNotCtrl() {
        assertFalse(actions.key(Keys.R, Keys.MOD_CONTROL | Keys.MOD_ALT, false));
    }

    @Test
    void redoHasBothOfItsKeys() {
        editor.redoable = true;
        press(Keys.Y, Keys.MOD_CONTROL);
        press(Keys.Z, Keys.MOD_CONTROL | Keys.MOD_SHIFT);
        assertEquals(List.of("redo", "redo"), editor.done);
    }

    private void press(int key, int mods) {
        assertTrue(actions.key(key, mods, false));
        actions.runAsked();
    }

    @Test
    void xChangesTheAxesAndFGoesToTheSelection() {
        press(Keys.X, 0);
        assertTrue(editor.localAxes);
        assertTrue(actions.find("view.localAxes").isChecked());
        assertFalse(actions.key(Keys.F, 0, false), "nothing is selected");
        editor.selected = true;
        press(Keys.F, 0);
        assertEquals(List.of("focus"), editor.done);
        assertFalse(actions.key(Keys.X, 0, true), "typed, they are the field's");
        assertFalse(actions.key(Keys.F, 0, true));
    }
}
