package com.aengine.editor;

import com.aengine.editor.handles.Tool;
import com.aengine.graphics.GraphicsAPI;
import java.util.ArrayList;
import java.util.List;

/** An editor that only writes down what it was asked. */
public final class FakeEditor implements EditorActions.Commands, EditorActions.Screen {
    public final List<String> done = new ArrayList<>();
    public boolean playing, paused, undoable, redoable, selected, inside, sceneFocused, colliders, grid = true;
    /** Whether the scene has a camera, the Game shares the Scene's tabs, and has the focus. */
    public boolean camera, gameInTabs = true, gameFocused;
    /** The tab in front, of the Scene and the Game. */
    public String front = "viewport";

    @Override public void save()           { done.add("save"); }
    @Override public void saveAndQuit()    { done.add("saveAndQuit"); }
    @Override public void quit()           { done.add("quit"); }
    @Override public void quitNow()        { done.add("quitNow"); }
    @Override public void restart()        { done.add("restart"); }
    @Override public void undo()           { done.add("undo"); }
    @Override public void redo()           { done.add("redo"); }
    @Override public boolean canUndo()     { return undoable; }
    @Override public boolean canRedo()     { return redoable; }
    @Override public void delete()         { done.add("delete"); }
    @Override public void duplicate()      { done.add("duplicate"); }
    @Override public void rename()         { done.add("rename"); }
    @Override public void takeOut()        { done.add("takeOut"); }
    @Override public boolean isSelectionInside() { return inside; }
    @Override public void createEmpty()    { done.add("empty"); }
    @Override public void createChild()    { done.add("child"); }
    @Override public void createCamera()   { done.add("camera"); }
    @Override public void clearSelection() { done.add("clearSelection"); }
    @Override public boolean hasSelection() { return selected; }
    @Override public void createCube()     { done.add("cube"); }
    @Override public boolean isGroundSolid() { return ground; }
    @Override public void toggleSolidGround() { ground = !ground; }
    private boolean ground;
    @Override public void createQuad()     { done.add("quad"); }
    @Override public boolean isGridShown() { return grid; }
    @Override public void toggleGrid()     { grid = !grid; }
    @Override public boolean areCollidersShown() { return colliders; }
    @Override public void toggleColliders()      { colliders = !colliders; }
    @Override public void play()           { done.add("play"); playing = true; }
    @Override public void stopPlaying()    { done.add("stop"); playing = false; }
    @Override public void togglePause()    { paused = !paused; }
    @Override public boolean isPlaying()   { return playing; }
    @Override public boolean isPaused()    { return paused; }

    @Override public boolean isSceneFocused()              { return sceneFocused; }
    @Override public boolean isPanelOpen(String panel)     { return !closed.contains(panel); }
    public final List<String> closed = new ArrayList<>();
    @Override public boolean isPanelShown(String panel)    { return !gameInTabs || panel.equals(front); }
    @Override public String showPanel(String panel) {
        gameFocused = panel.equals("game");
        String covered = isPanelShown(panel) ? null : front;
        front = panel;
        return covered;
    }
    @Override public boolean isGameFocused()               { return gameFocused; }
    @Override public Tool tool()                           { return tool; }
    @Override public void useTool(Tool tool)               { this.tool = tool; }
    @Override public boolean isHolding()                   { return holding; }
    @Override public void giveUpHolding()                  { done.add("giveUp"); holding = false; }
    @Override public boolean isLookingAround()             { return lookingAround; }
    @Override public boolean isSnapping()                  { return snapping; }
    @Override public void toggleSnapping()                 { snapping = !snapping; }
    @Override public boolean areAxesLocal()                { return localAxes; }
    @Override public void toggleLocalAxes()                { localAxes = !localAxes; }
    @Override public void focusSelection()                 { done.add("focus"); }
    @Override public boolean areBeamsShown()               { return beams; }
    @Override public void toggleBeams()                    { beams = !beams; }
    public boolean snapping, localAxes, beams = true;
    public Tool tool = Tool.MOVE;
    public boolean holding, lookingAround;
    @Override public boolean hasCamera()                   { return camera; }
    @Override public boolean isPanelClosable(String panel) { return true; }
    @Override public void togglePanel(String panel)        { done.add(panel); }
    @Override public void reloadTheme()                    { done.add("reloadTheme"); }
    @Override public void undoArrangement()                { done.add("undoArrangement"); }
    @Override public void factoryLook()                    { done.add("factoryLook"); }
    @Override public GraphicsAPI nextGraphicsApi()         { return GraphicsAPI.OPENGL; }
    @Override public void useGraphicsApi(GraphicsAPI api)  { done.add(api.name()); }
}
