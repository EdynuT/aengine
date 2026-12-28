package com.aengine.editor.gui;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisText;
import com.aengine.aegis.AegisTree;
import com.aengine.aegis.AegisWidgets;
import com.aengine.core.Input;
import com.aengine.core.Window;
import com.aengine.editor.EditorActions;
import com.aengine.graphics.GraphicsAPI;
import com.aengine.utils.Logger;

import java.util.Arrays;
import java.util.function.IntFunction;
import java.util.List;

/**
 * The editor's interface, drawn by Aegis — Phase 4.
 *
 * <p>Registers the editor's panels, builds the {@code editor} screen from the layouts in line
 * — the user's, the installation's, then {@link FactoryLayout} — dresses it in a theme and
 * shows it in the user's language. Each frame, {@link #frame} hands Aegis the input, solves,
 * updates and draws, and keeps what the editor needs to know: where the viewport is, whether it
 * has focus, where it was pressed.</p>
 *
 * <p>Panels are registered empty, with their title, and filled as each is designed; the
 * viewport is the first, a surface showing the scene. Where each is, is the layout's: see
 * {@link FactoryLayout} and {@link LookChooser}.</p>
 *
 * <p>What a menu, a button or a key does is an action's, defined in {@link EditorActions} and run
 * by {@link #runActions}, once the frame's input has been read.</p>
 */
public final class EditorShell {

    /** One quad per glyph and per shape: a full editor with text in every panel. */
    private static final int MAX_QUADS = 8192;

    private final Aegis aegis;
    private final Window window;

    /** This frame's pixels per interface unit, and the pointer in units. */
    private float pixelScale = 1.0f;
    private float pointerX, pointerY;
    private final AegisLayout layout;
    private final AegisTree tree;
    private final AegisWidgets ae;

    private final AegisScreens screens;
    private final MenuBar menus;
    private final Toolbar toolbar;
    private final StatusBar status;
    private final LookChooser look;
    private final GraphicsChooser graphics;

    /** The panels the View menu closes and opens. */
    private static final List<String> DOCKS = List.of("hierarchy", "assets", "inspector", "console");

    /** The docks' tabs' context menu (4f), and the dock it was last opened for. */
    private final int menuDock, menuItemCloseDock;
    private String dockMenuFor;

    /**
     * Hierarchy: the tree, and the entity each of its items stands for, item {@code i} being
     * {@code itemEntity[i]}; and what the user chose in it this frame.
     */
    private final int treeScene;

    /** The Inspector dock: the selected entity's fields. */
    private final InspectorPanel inspector;
    private int[] itemEntity = new int[64];
    private int itemCount;
    private boolean hierarchyChanged;
    private int hierarchyChoice = -1;

    private final int surfaceScene;
    // This frame's outcome.
    private boolean viewportPressed;
    private float pressNdcX, pressNdcY;
    private float viewportWheel;
    private boolean rightWasDown;

    /**
     * Builds the interface. Call once, after the window opens.
     *
     * @param window   the editor's window, for the clipboard
     * @param commands what the editor does to the scene when an action asks
     */
    public EditorShell(Window window, EditorActions.Commands commands) {
        this.window   = window;
        aegis = new Aegis(MAX_QUADS);
        aegis.bakeFor(window.getContentScale());   // text and icons baked once, for this screen's scale
        // At 17, IBM Plex's letters are 13 pixels to the em. Latin-1 is 224 glyphs, 90 rows of the
        // atlas or fewer; 128 leaves room.
        aegis.loadFont("/fonts/IBMPlex/IBMPlexSans-Regular.ttf", 17.0f, 512, 128);
        aegis.loadFont(AegisText.TITLE,  "/fonts/IBMPlex/IBMPlexSans-SemiBold.ttf", 17.0f, 512, 128);
        aegis.loadFont(AegisText.NUMBER, "/fonts/IBMPlex/IBMPlexMono-Regular.ttf",  17.0f, 512, 128);
        // The icons, by the engine's names — a provisional set until the designer's (4b).
        aegis.loadIcons("/icons/icons.json", 18.0f);
        layout = aegis.layout();
        tree   = aegis.tree();
        ae     = aegis.widgets();
        screens = aegis.screens();
        ae.setClipboard(window);

        // ── What the editor can do, before the menus and buttons that ask for it; then the keys the
        //    user chose for it, in editor.json.
        graphics = new GraphicsChooser(ae, layout, () -> aegis.actions().ask(aegis.actions().find("editor.restart")));
        EditorActions.register(aegis.actions(), commands, new Screen());
        for (String wrong : aegis.actions().setShortcuts(ShellFiles.readShortcuts())) {
            Logger.warn(Logger.System.UI, "%s: %s", ShellFiles.settingsFile(), wrong);
        }

        // ── Panels. Each is registered under its name, which the layout file and the theme
        //    write; what is set here is its inside — padding, gap, alignment. How big it is,
        //    and where, is the layout's.

        menus   = new MenuBar(screens, ae, layout);
        toolbar = new Toolbar(screens, ae, layout);
        status  = new StatusBar(screens, ae, layout, commands);
        look    = new LookChooser(aegis, menus, this::lookChanged);

        // The docks' tabs (4f): a secondary click on one, or Shift+F10 on its bar, offers to
        // close it, as the tabs of Unity's and Godot's docks do. Given to the bars once the
        // screen is built, since the layout makes them.
        menuDock = ae.contextMenu("menuDock");
        menuItemCloseDock = ae.menuItem(menuDock, "menuItemClose", "Close");

        // The hierarchy: the scene's entities, in a tree that scrolls when they outgrow it.
        int hierarchy = screens.columnPanel("hierarchy");
        layout.setPadding(hierarchy, 4.0f);
        layout.setAlignX(hierarchy, AegisLayout.Align.STRETCH);
        layout.setScrollable(hierarchy, true);
        screens.setPanelTitle("hierarchy", "Hierarchy");
        treeScene = ae.treeView(hierarchy, "treeScene");

        // The docks still to be filled, each saying so.
        emptyDock("assets",  "Assets",  "labelAssetsLater",  "The project's files will be listed here.");
        emptyDock("console", "Console", "labelConsoleLater", "The log will be shown here. For now it is in the terminal.");
        screens.retirePanel("output", "the Console will show the whole log");
        inspector = new InspectorPanel(screens, ae, layout, tree);

        // Viewport: a surface showing the scene, filling the panel. A press on it focuses it,
        // and while it has focus the camera takes the keys.
        int viewport = screens.columnPanel("viewport");
        layout.setPadding(viewport, 1.0f);   // the edge that shows it has the focus stays clear of the scene
        layout.setAlignX(viewport, AegisLayout.Align.STRETCH);
        surfaceScene = ae.surface(viewport, "surfaceScene");
        layout.setGrow(surfaceScene, 1.0f);
        screens.setPanelTitle("viewport", "Scene");

        look.open();
    }

    /** What the actions do to the interface. */
    private final class Screen implements EditorActions.Screen {
        @Override public boolean isSceneFocused()              { return viewportFocused() && !ae.isAnyOverlayOpen(); }
        @Override public boolean isPanelOpen(String panel)     { return screens.isPanelOpen(panel); }
        @Override public boolean isPanelClosable(String panel) { return screens.isPanelClosable(panel); }
        @Override public void togglePanel(String panel)        { look.setPanelOpen(panel, !screens.isPanelOpen(panel)); }
        @Override public void reloadTheme()                    { look.reloadTheme(); }
        @Override public void undoArrangement()                { look.undoArrangement(); }
        @Override public void factoryLook()                    { look.factoryLook(); }
        @Override public GraphicsAPI nextGraphicsApi()         { return graphics.next(); }
        @Override public void useGraphicsApi(GraphicsAPI api)  { graphics.choose(api); }
    }

    /**
     * After the theme or the layout is applied: the bar of every tabbed pane holding a dock is
     * given the docks' context menu, and the menu bar says which layout is in use.
     */
    private void lookChanged() {
        for (String dock : DOCKS) {
            int pane = screens.paneOf(dock);
            if (pane != AegisLayout.NONE) ae.setContextMenu(layout.firstChild(pane), menuDock);
        }
        menus.showLayout(look.layoutName());
    }

    /** A dock's panel with nothing in it yet but a line that says what is to come. */
    private void emptyDock(String name, String title, String label, String text) {
        int panel = screens.columnPanel(name);
        layout.setPadding(panel, 8.0f);
        screens.setPanelTitle(name, title);
        ae.setDim(ae.label(panel, label, text), true);
    }

    /**
     * One frame of the interface: input in, solve, update, draw.
     *
     * @param width            the framebuffer's width in pixels
     * @param height           the framebuffer's height in pixels
     * @param sceneTexture     the scene framebuffer's colour texture, for the viewport
     */
    public void frame(int width, int height, int sceneTexture) {
        hierarchyChanged = false;
        viewportPressed = false;
        viewportWheel = 0.0f;

        look.beginFrame();
        menus.beginFrame();
        toolbar.beginFrame();

        // The interface is laid out in units, the system's scale apart from the framebuffer's
        // pixels, so it is the size the system asks for on a screen at 150 % as at 100 %. The
        // pointer comes in window coordinates: framebuffer pixels per coordinate, over pixels
        // per unit, turns it into units on every platform.
        pixelScale = window.getContentScale();
        aegis.begin(width, height, pixelScale);
        float unitsW = aegis.width(), unitsH = aegis.height();
        layout.solve(look.root(), 0.0f, 0.0f, unitsW, unitsH);

        float toUnits = window.getPixelRatio() / aegis.scale();
        float mouseX = (float) Input.getMouseX() * toUnits;
        float mouseY = (float) Input.getMouseY() * toUnits;
        pointerX = mouseX;
        pointerY = mouseY;
        tree.update(look.root(), mouseX, mouseY, Input.isMouseButtonPressed(0));

        // The right button looks around with the camera, so a right press on the viewport
        // focuses it as a left press does.
        boolean rightDown = Input.isMouseButtonPressed(1);
        if (rightDown && !rightWasDown && tree.hovered() == surfaceScene) tree.focus(surfaceScene);
        rightWasDown = rightDown;
        ae.secondaryButton(rightDown);   // a click with it opens context menus

        for (int i = 0; i < Input.eventCount(); i++) {
            Input.EventType type = Input.eventType(i);
            if (type == Input.EventType.SCROLL) {
                // Over the viewport the wheel is the camera's; anywhere else it scrolls.
                if (tree.hovered() == surfaceScene) viewportWheel += Input.eventScrollY(i);
                else ae.scroll(Input.eventScrollY(i));
                continue;
            }
            switch (type) {
                case CHAR -> ae.character(Input.eventCode(i));
                case KEY_PRESS -> {
                    int key = Input.eventCode(i), mods = Input.eventMods(i);
                    // The editor's own keys come first, so the way out of an unusable interface
                    // works whatever the theme and the layout have done to it.
                    if (aegis.actions().key(key, mods, ae.isTyping() || ae.isAnyOverlayOpen())) continue;
                    ae.key(key, mods, false);
                }
                case KEY_REPEAT -> ae.key(Input.eventCode(i), Input.eventMods(i), true);
                default -> { }   // releases and mouse buttons: the tree already has them
            }
        }

        ae.update(look.root());
        // A drag that reached the window's edge wraps the pointer round to the other side.
        if (ae.pointerWarpAsked()) {
            Input.setMousePosition(ae.pointerWarpX() / toUnits, ae.pointerWarpY() / toUnits);
        }

        inspector.readChanges();
        if (ae.wasChanged(treeScene)) {
            int item = ae.selectedTreeItem(treeScene);
            hierarchyChoice = item == AegisWidgets.NO_ITEM ? -1 : itemEntity[item];
            hierarchyChanged = true;
        }
        graphics.update();

        // A dock's tab: Close is offered for a dock the View menu can open again — not for the
        // viewport, which can share a pane with them.
        if (ae.wasContextMenuOpened(menuDock)) {
            dockMenuFor = screens.panelShownIn(ae.contextTarget());
            ae.setEnabled(menuItemCloseDock, dockMenuFor != null && DOCKS.contains(dockMenuFor) && screens.isPanelClosable(dockMenuFor));
        }
        if (ae.wasActivated(menuItemCloseDock) && dockMenuFor != null) look.setPanelOpen(dockMenuFor, false);

        // Another layout is built after this frame's input is read, and solved here, so nothing is
        // drawn from the old one.
        if (look.update()) layout.solve(look.root(), 0.0f, 0.0f, unitsW, unitsH);

        // A press on the scene: where, in the viewport's normalised coordinates, Y up.
        if (tree.pointerWentDown() && tree.hovered() == surfaceScene) {
            viewportPressed = true;
            pressNdcX =  ((mouseX - layout.x(surfaceScene)) / layout.width(surfaceScene)) * 2.0f - 1.0f;
            pressNdcY = -((mouseY - layout.y(surfaceScene)) / layout.height(surfaceScene)) * 2.0f + 1.0f;
        }

        ae.setSurfaceTexture(surfaceScene, sceneTexture, true);   // a framebuffer: bottom row first
        ae.draw(look.root());
        aegis.end();
    }

    /** Runs what the menus, the buttons and the keys asked for. Call after {@link #frame}. */
    public void runActions() { aegis.actions().runAsked(); }

    // -----------------------------------------------------------------------------------
    // What the frame found
    // -----------------------------------------------------------------------------------

    /**
     * Shows the scene's entities in the hierarchy, and which is selected. Call every frame,
     * before {@link #frame}: the tree is rebuilt only when the entities listed change, and an
     * item renamed only when its name does.
     *
     * @param entities the entities to list, in the order shown; only the first {@code count}
     * @param count    how many
     * @param names    the name of an entity, by its ID
     * @param selected the selected entity, or -1
     */
    public void showScene(int[] entities, int count, IntFunction<String> names, int selected) {
        if (count != itemCount || !Arrays.equals(itemEntity, 0, count, entities, 0, count)) {
            ae.clearTreeItems(treeScene);
            if (itemEntity.length < count) itemEntity = new int[Math.max(count, itemEntity.length * 2)];
            for (int i = 0; i < count; i++) {
                ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, names.apply(entities[i]));
            }
            System.arraycopy(entities, 0, itemEntity, 0, count);
            itemCount = count;
        } else {
            for (int i = 0; i < count; i++) ae.setTreeItemText(treeScene, i, names.apply(entities[i]));
        }

        int item = AegisWidgets.NO_ITEM;
        for (int i = 0; i < itemCount; i++) {
            if (itemEntity[i] == selected) { item = i; break; }
        }
        if (ae.selectedTreeItem(treeScene) != item) ae.selectTreeItem(treeScene, item);
    }

    /**
     * Shows the selected entity in the inspector — call every frame, before {@link #frame} —
     * or, with {@code entity} -1, that nothing is selected.
     *
     * @param entity   the selected entity, or -1
     * @param name     its name
     * @param position its position, or null if it has no transform
     * @param rotation its rotation in degrees
     * @param scale    its scale
     * @param color    its colour, or null if it has none
     */
    public void showInspector(int entity, String name, org.joml.Vector3f position, org.joml.Vector3f rotation,
                              org.joml.Vector3f scale, org.joml.Vector4f color) {
        inspector.show(entity, name, position, rotation, scale);
        inspector.showColor(color);
    }

    /** @return the inspector, to read after {@link #frame} what the user changed in it */
    public InspectorPanel inspector() { return inspector; }

    /** @return whether the user chose an entity in the hierarchy this frame; see {@link #hierarchyChoice()} */
    public boolean hierarchyChanged() { return hierarchyChanged; }

    /** @return the entity chosen in the hierarchy, when {@link #hierarchyChanged()} */
    public int hierarchyChoice() { return hierarchyChoice; }

    /**
     * Shows the frame rate, the entity count and the selection on the status bar. Call every
     * frame: nothing is allocated, and what did not change costs a comparison.
     *
     * @param fps      frames per second
     * @param entities how many entities the scene holds
     * @param selected the selected entity's name, or null when none is
     */
    public void showStatus(int fps, int entities, String selected) { status.show(fps, entities, selected); }

    /**
     * Shows which scene is being edited, on the menu bar.
     *
     * @param scene   its file's name
     * @param project the project's directory
     */
    public void showScene(String scene, String project) { menus.showScene(scene, project); }

    /** @return whether the viewport has focus: while it does, the camera takes the keys */
    public boolean viewportFocused() { return tree.focused() == surfaceScene; }

    /** @return whether the left button went down on the scene this frame */
    public boolean viewportPressed() { return viewportPressed; }

    /** @return where that press was, across the viewport, from -1 at its left to 1 at its right */
    public float pressNdcX() { return pressNdcX; }

    /** @return where that press was, up the viewport, from -1 at its bottom to 1 at its top */
    public float pressNdcY() { return pressNdcY; }

    /** @return how far the wheel turned over the viewport this frame */
    public float viewportWheel() { return viewportWheel; }

    /** @return the viewport's width in interface units, as last solved; times {@link #pixelScale} for pixels */
    public float viewportWidth() { return layout.width(surfaceScene); }

    /** @return the viewport's height in interface units, as last solved */
    public float viewportHeight() { return layout.height(surfaceScene); }

    /** @return framebuffer pixels per interface unit this frame: the system's display scale */
    public float pixelScale() { return pixelScale; }

    /** @return the pointer across the window, in interface units, as this frame read it */
    public float pointerX() { return pointerX; }

    /**
     * @return where the pointer is over the viewport, in its normalised coordinates: X from -1
     *         at its left edge to 1 at its right, as {@link #pressNdcX()}; past -1 or 1 when the
     *         pointer is outside it, as it can be during a drag
     */
    public float pointerNdcX() {
        return ((pointerX - layout.x(surfaceScene)) / layout.width(surfaceScene)) * 2.0f - 1.0f;
    }

    /** @return the pointer's Y over the viewport, -1 at its bottom to 1 at its top; see {@link #pointerNdcX()} */
    public float pointerNdcY() {
        return -((pointerY - layout.y(surfaceScene)) / layout.height(surfaceScene)) * 2.0f + 1.0f;
    }

    /** @return the pointer down the window, in interface units */
    public float pointerY() { return pointerY; }

    /** Writes down an arrangement change not yet written, and releases what Aegis holds. */
    public void cleanup() {
        look.close();
        aegis.cleanup();
    }
}
