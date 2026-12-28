package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.aegis.AegisActions;
import com.aengine.core.Keys;
import com.aengine.graphics.GraphicsAPI;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The editor's actions: when each can be used, what its key does, and that each is translated. */
class EditorActionsTest {

    private final AegisActions actions = new AegisActions();
    private final Fake editor = new Fake();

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

    @Test
    void nothingChangesTheSceneWhilePlaying() {
        editor.undoable = editor.redoable = editor.selected = true;
        String[] changing = { "scene.save", "edit.undo", "edit.redo", "edit.delete", "create.cube", "create.quad" };
        for (String name : changing) assertTrue(actions.find(name).isEnabled(), name + " while editing");
        editor.playing = true;
        for (String name : changing) assertFalse(actions.find(name).isEnabled(), name + " while playing");
    }

    @Test
    void theCubeNeeds3D() {
        editor.scene3D = false;
        assertFalse(actions.find("create.cube").isEnabled());
        assertTrue(actions.find("create.quad").isEnabled());
    }

    @Test
    void playStartsTheSceneAndThenStopsIt() {
        press(Keys.F5, 0);
        press(Keys.F5, 0);
        assertEquals(List.of("play", "stop"), editor.done);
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

    /** An editor that only writes down what it was asked. */
    private static final class Fake implements EditorActions.Commands, EditorActions.Screen {
        final List<String> done = new ArrayList<>();
        boolean playing, paused, undoable, redoable, selected, sceneFocused, scene3D = true;

        @Override public void save()           { done.add("save"); }
        @Override public void quit()           { done.add("quit"); }
        @Override public void restart()        { done.add("restart"); }
        @Override public void undo()           { done.add("undo"); }
        @Override public void redo()           { done.add("redo"); }
        @Override public boolean canUndo()     { return undoable; }
        @Override public boolean canRedo()     { return redoable; }
        @Override public void delete()         { done.add("delete"); }
        @Override public void clearSelection() { done.add("clearSelection"); }
        @Override public boolean hasSelection() { return selected; }
        @Override public void createCube()     { done.add("cube"); }
        @Override public void createQuad()     { done.add("quad"); }
        @Override public boolean is3D()        { return scene3D; }
        @Override public void play()           { done.add("play"); playing = true; }
        @Override public void stopPlaying()    { done.add("stop"); playing = false; }
        @Override public void togglePause()    { paused = !paused; }
        @Override public boolean isPlaying()   { return playing; }
        @Override public boolean isPaused()    { return paused; }

        @Override public boolean isSceneFocused()              { return sceneFocused; }
        @Override public boolean isPanelOpen(String panel)     { return true; }
        @Override public boolean isPanelClosable(String panel) { return true; }
        @Override public void togglePanel(String panel)        { done.add(panel); }
        @Override public void reloadTheme()                    { done.add("reloadTheme"); }
        @Override public void undoArrangement()                { done.add("undoArrangement"); }
        @Override public void factoryLook()                    { done.add("factoryLook"); }
        @Override public GraphicsAPI nextGraphicsApi()         { return GraphicsAPI.OPENGL; }
        @Override public void useGraphicsApi(GraphicsAPI api)  { done.add(api.name()); }
    }
}
