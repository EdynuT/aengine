package com.aengine.editor;

import com.aengine.aegis.AegisActions;
import com.aengine.core.Keys;
import com.aengine.editor.handles.Tool;
import com.aengine.graphics.GraphicsAPI;

/**
 * What the editor can do, each as an action with a name: the one place a command is defined,
 * whether a menu, a button or a key asks for it. Layout files and the user's shortcuts write
 * these names, so one that has been released is not renamed.
 *
 * <p>What an action does is behind {@link Commands}, for the scene, and {@link Screen}, for the
 * interface, so this list needs no window.</p>
 */
public final class EditorActions {

    private EditorActions() { }

    /** What the editor does to the project and its scene. */
    public interface Commands {
       /** Saves the scene. */
       void save();
       /** Saves the scene and closes the editor. */
       void saveAndQuit();
       /** Closes the editor. */
       void quit();
       /** Closes the editor without asking: what was not saved is lost. */
       void quitNow();
       /** Saves the scene, closes the editor and opens it again. */
       void restart();

       /** Takes back the last change. */
       void undo();
       /** Makes again the last change taken back. */
       void redo();
       /** @return whether there is a change to take back */
       boolean canUndo();
       /** @return whether there is a change to make again */
       boolean canRedo();
       /** Takes the selected entity out of the scene. */
       void delete();
       /** Copies the selected entity, with what is inside it, beside it. */
       void duplicate();
       /** Lets the user type another name for the selected entity. */
       void rename();
       /** Takes the selected entity out of the one it is inside. */
       void takeOut();
       /** @return whether an entity is selected and is inside another */
       boolean isSelectionInside();
       /** Leaves nothing selected. */
       void clearSelection();
       /** @return whether an entity is selected */
       boolean hasSelection();

       /** Puts a cube in front of the camera. */
       void createCube();
       /** Puts a quad in front of the camera. */
       void createQuad();
       /** Puts an entity with nothing but a place and a name in front of the camera. */
       void createEmpty();
       /** The same, inside the selected entity. */
       void createChild();
       /** Creates a camera of the game that sees what the editor's view sees. */
       void createCamera();
       /** @return whether the editor draws a grid under the scene */
       boolean isGridShown();
       /** Draws it, or no longer does. */
       void toggleGrid();
       /** @return whether the scene has a ground that bodies stop on */
       boolean isGroundSolid();
       /** Gives it one, or takes it away. */
       void toggleSolidGround();
       /** @return whether every collider is drawn over the scene, and not only the selected entity's */
       boolean areCollidersShown();
       /** Draws them, or no longer does. */
       void toggleColliders();

       /** Starts the scene. */
       void play();
       /** Stops it and puts it back as it was. */
       void stopPlaying();
       /** Freezes the scene where it is, or lets it go on. */
       void togglePause();
       /** @return whether the scene plays, paused or not */
       boolean isPlaying();
       /** @return whether it plays and is paused */
       boolean isPaused();
       /** @return whether the scene has a camera for the game to be seen through */
       boolean hasCamera();

       /** @return what the pointer does to the selected entity in the scene */
       Tool tool();
       /** Uses another. */
       void useTool(Tool tool);
       /** @return whether what each camera of the scene sees is drawn over it */
       boolean areBeamsShown();
       /** Draws it, or no longer does. */
       void toggleBeams();
       /** @return whether drags go by steps */
       boolean isSnapping();
       /** Has them do so, or no longer. */
       void toggleSnapping();
       /** @return whether the handles go by the entity's own axes, and not by the world's */
       boolean areAxesLocal();
       /** Changes between them. */
       void toggleLocalAxes();
       /** Goes to where the selected entity is seen whole. */
       void focusSelection();
       /** @return whether the pointer holds an entity, or a handle of one */
       boolean isHolding();
       /** Puts back what is held, and lets go of it. */
       void giveUpHolding();
       /** @return whether the right button is held to look around, and letters fly the camera */
       boolean isLookingAround();
    }

    /** What the editor does to its own interface. */
    public interface Screen {
       /** @return whether the keys are the scene's: it has the focus and nothing is open over it */
       boolean isSceneFocused();

       /**
        * @param panel a panel's name
        * @return whether it is open
        */
       boolean isPanelOpen(String panel);

       /** @return whether the Game has the focus and nothing is open over it */
       boolean isGameFocused();

       /**
        * @param panel a panel's name
        * @return whether it can be seen: not closed, nor behind another tab
        */
       boolean isPanelShown(String panel);

       /**
        * Brings a panel forward and gives it the focus.
        *
        * @param panel its name
        * @return the panel it now covers, or null if it covers none
        */
       String showPanel(String panel);

       /**
        * @param panel a panel's name
        * @return whether the layout lets it be closed
        */
       boolean isPanelClosable(String panel);

       /**
        * Closes a panel, or opens it again.
        *
        * @param panel its name
        */
       void togglePanel(String panel);

       /** Reads the theme's file again. */
       void reloadTheme();
       /** Puts the layout in use back as its file has it. */
       void undoArrangement();
       /** Goes back to the factory's theme and layout. */
       void factoryLook();

       /** @return the graphics API the next start uses */
       GraphicsAPI nextGraphicsApi();

       /**
        * Chooses the graphics API of the next start.
        *
        * @param api the API
        */
       void useGraphicsApi(GraphicsAPI api);
    }

    /**
     * Registers every action of the editor.
     *
     * @param actions  where to
     * @param commands what they do to the scene
     * @param screen   what they do to the interface
     */
    public static void register(AegisActions actions, Commands commands, Screen screen) {
       actions.add("scene.save", "Save scene", "save", "Ctrl+S", commands::save)
              .enabledWhen(() -> !commands.isPlaying());   // what plays is not what was edited
       actions.add("editor.quit",    "Quit", null, null, commands::quit);
       actions.add("editor.restart", "Restart the editor", null, null, commands::restart);

       // In a text field, Ctrl+Z, Ctrl+Y and Delete are the field's, for what is typed.
       actions.add("edit.undo", "Undo", "undo", "Ctrl+Z", commands::undo)
              .enabledWhen(() -> !commands.isPlaying() && commands.canUndo()).yieldsToTyping();
       actions.add("edit.redo", "Redo", "redo", "Ctrl+Y, Ctrl+Shift+Z", commands::redo)
              .enabledWhen(() -> !commands.isPlaying() && commands.canRedo()).yieldsToTyping();
       actions.add("edit.delete", "Delete", null, "Delete", commands::delete)
              .enabledWhen(() -> !commands.isPlaying() && commands.hasSelection()).yieldsToTyping();
       actions.add("edit.duplicate", "Duplicate", null, "Ctrl+D", commands::duplicate)
              .enabledWhen(() -> !commands.isPlaying() && commands.hasSelection()).yieldsToTyping();
       actions.add("edit.rename", "Rename", null, "F2", commands::rename)
              .enabledWhen(() -> !commands.isPlaying() && commands.hasSelection()).yieldsToTyping();
       actions.add("edit.takeOut", "Take out of its parent", null, null, commands::takeOut)
              .enabledWhen(() -> !commands.isPlaying() && commands.isSelectionInside());
       actions.add("edit.clearSelection", "Clear the selection", null, "Escape", commands::clearSelection)
              .enabledWhen(() -> commands.hasSelection() && screen.isSceneFocused()).yieldsToTyping();

       actions.add("scene.solidGround", "Solid ground", null, null, commands::toggleSolidGround)
              .enabledWhen(() -> !commands.isPlaying()).checkedWhen(commands::isGroundSolid);

       tool(actions, commands, "tool.select", "Select", "toolSelect", "Q", Tool.SELECT);
       tool(actions, commands, "tool.move",   "Move",   "toolMove",   "W", Tool.MOVE);
       tool(actions, commands, "tool.rotate", "Rotate", "toolRotate", "E", Tool.ROTATE);
       tool(actions, commands, "tool.scale",  "Scale",  "toolScale",  "R", Tool.SCALE);

       // What is created while the scene plays would vanish when it stops.
       actions.add("create.cube", "Cube", "cube", null, commands::createCube)
              .enabledWhen(() -> !commands.isPlaying());
       actions.add("create.quad", "Quad", "quad", null, commands::createQuad)
              .enabledWhen(() -> !commands.isPlaying());
       actions.add("create.camera", "Camera", "camera", null, commands::createCamera)
              .enabledWhen(() -> !commands.isPlaying());
       actions.add("create.empty", "Empty entity", null, null, commands::createEmpty)
              .enabledWhen(() -> !commands.isPlaying());
       actions.add("create.child", "Empty entity inside the selected one", null, null, commands::createChild)
              .enabledWhen(() -> !commands.isPlaying() && commands.hasSelection());

       // Play, asked for while the scene plays, stops it, as in Unity.
       Playing playing = new Playing(commands, screen);
       actions.add("play.toggle", "Play", "play", "F5", () -> {
           if (commands.isPlaying()) playing.stop(); else playing.start();
       }).checkedWhen(commands::isPlaying);
       actions.add("play.pause", "Pause", "pause", null, commands::togglePause)
              .enabledWhen(commands::isPlaying).checkedWhen(commands::isPaused);
       actions.add("play.stop", "Stop", "stop", null, playing::stop)
              .enabledWhen(commands::isPlaying);

       actions.add("view.grid", "Grid", "grid", null, commands::toggleGrid).checkedWhen(commands::isGridShown);
       actions.add("view.colliders", "All colliders", null, null, commands::toggleColliders).checkedWhen(commands::areCollidersShown);

       actions.add("view.beams", "Camera beams", null, null, commands::toggleBeams).checkedWhen(commands::areBeamsShown);
       actions.add("view.snap", "Snap to steps", "snap", null, commands::toggleSnapping).checkedWhen(commands::isSnapping);
       actions.add("view.localAxes", "The entity's own axes", "axesLocal", "X", commands::toggleLocalAxes)
              .checkedWhen(commands::areAxesLocal).yieldsToTyping();
       actions.add("view.focus", "Go to the selected entity", null, "F", commands::focusSelection)
              .enabledWhen(commands::hasSelection).yieldsToTyping();

       panel(actions, screen, "hierarchy", "Hierarchy");
       panel(actions, screen, "game",      "Game");
       panel(actions, screen, "assets",    "Assets");
       panel(actions, screen, "inspector", "Inspector");
       panel(actions, screen, "console",   "Console");

       actions.add("look.reloadTheme",     "Reload the theme", null, "Ctrl+R", screen::reloadTheme);
       actions.add("look.undoArrangement", "Undo my changes to this layout", null, null, screen::undoArrangement);
       // The way out of a theme or layout that leaves the interface unusable: its key is always this.
       actions.add("look.factory", "Factory theme and layout", null, "Ctrl+Shift+F12", screen::factoryLook).fixed();

       graphics(actions, screen, "graphics.useOpenGL", "OpenGL", GraphicsAPI.OPENGL);
       graphics(actions, screen, "graphics.useVulkan", "Vulkan", GraphicsAPI.VULKAN);
    }

    /** @return whether the keys are the game's: it plays, in focus. Only shortcuts that no typing uses still work */
    public static boolean gameTakesKeys(Commands commands, Screen screen) {
       return commands.isPlaying() && screen.isGameFocused();
    }

    /**
     * Gives a key to the first that has a use for it. While something is held it is only Esc's, which
     * gives the drag up: Ctrl held for the drag must not become Ctrl+S. While the camera flies,
     * or the game has the focus, letters are theirs.
     *
     * @param typing whether a text field or an open menu has a use for keys now
     * @return whether it is left for the widgets
     */
    public static boolean key(AegisActions actions, Commands commands, Screen screen, int key, int mods, boolean typing) {
       if (commands.isHolding()) {
           if (key == Keys.ESCAPE) commands.giveUpHolding();
           return false;
       }
       boolean toGame = gameTakesKeys(commands, screen);
       return !actions.key(key, mods, typing || toGame || commands.isLookingAround()) && !toGame;
    }

    /** Playing starts in the Game's tab, if the scene has a camera to see it through, and Stop goes back to the tab before it. */
    private static final class Playing {
       private final Commands commands;
       private final Screen screen;
       /** The panel the Game was brought in front of, or null. */
       private String covered;

       Playing(Commands commands, Screen screen) {
           this.commands = commands;
           this.screen = screen;
       }

       void start() {
           commands.play();
           // A Game tab the user closed stays closed.
           covered = commands.hasCamera() && screen.isPanelOpen("game") ? screen.showPanel("game") : null;
       }

       void stop() {
           commands.stopPlaying();
           // Another tab chosen meanwhile is what the user wants to see.
           if (covered != null && screen.isPanelShown("game")) screen.showPanel(covered);
           covered = null;
       }
    }

    private static void tool(AegisActions actions, Commands commands, String name, String text, String icon, String key, Tool tool) {
       actions.add(name, text, icon, key, () -> commands.useTool(tool))
              .checkedWhen(() -> commands.tool() == tool).yieldsToTyping();
    }

    private static void panel(AegisActions actions, Screen screen, String panel, String text) {
       actions.add("view." + panel, text, null, null, () -> screen.togglePanel(panel))
              .enabledWhen(() -> screen.isPanelClosable(panel)).checkedWhen(() -> screen.isPanelOpen(panel));
    }

    private static void graphics(AegisActions actions, Screen screen, String name, String text, GraphicsAPI api) {
       actions.add(name, text, null, null, () -> screen.useGraphicsApi(api))
              .checkedWhen(() -> screen.nextGraphicsApi() == api);
    }
}
