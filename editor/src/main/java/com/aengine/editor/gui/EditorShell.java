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
    private final EditorActions.Commands commands;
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
    private final int toggleSelect, toggleMove, toggleRotate, toggleScale;
    private final int labelEditing, labelPlaying, labelPaused;
    private final int labelFpsValue, labelEntitiesValue, labelProject;

    /**
     * Which theme and which layout are in use, and whose — the user's, the installation's or
     * the factory's — shown on the status bar, so a copy of the user's hiding the installed
     * file is never a surprise. The names are code's text; the origins, three translatable
     * labels each, of which one is shown, as the scene's state is.
     */
    private final int labelThemeName, labelLayoutName;
    private final int[] labelThemeOrigin = new int[3], labelLayoutOrigin = new int[3];

    /** Reused every frame to write the status bar's numbers into: §9, nothing allocated. */
    private final StringBuilder statusText = new StringBuilder(16);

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
        this.commands = commands;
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

        look = new LookChooser(aegis, new MenuBar(screens, ae, layout), this::lookChanged);

        // The docks' tabs (4f): a secondary click on one, or Shift+F10 on its bar, offers to
        // close it, as the tabs of Unity's and Godot's docks do. Given to the bars once the
        // screen is built, since the layout makes them.
        menuDock = ae.contextMenu("menuDock");
        menuItemCloseDock = ae.menuItem(menuDock, "menuItemClose", "Close");

        // Toolbar (4b): the tools on the left, Play, Pause and Stop in the middle, as Unity's
        // and Godot's. Each is an icon alone, so each has a tooltip saying what it does.
        int toolbar = screens.barPanel("toolbar");
        layout.setPadding(toolbar, 4.0f);
        layout.setGap(toolbar, 2.0f);
        layout.setAlignY(toolbar, AegisLayout.Align.CENTER);

        // The tools: toggle buttons in a group, one pressed at a time — Swing's ButtonGroup.
        toggleSelect = ae.toggleButton(toolbar, "toggleSelect", "");
        ae.setIcon(toggleSelect, "toolSelect");
        ae.setTooltip(toggleSelect, "Select");
        toggleMove = ae.toggleButton(toolbar, "toggleMove", "");
        ae.setIcon(toggleMove, "toolMove");
        ae.setTooltip(toggleMove, "Move");
        toggleRotate = ae.toggleButton(toolbar, "toggleRotate", "");
        ae.setIcon(toggleRotate, "toolRotate");
        ae.setTooltip(toggleRotate, "Rotate");
        toggleScale = ae.toggleButton(toolbar, "toggleScale", "");
        ae.setIcon(toggleScale, "toolScale");
        ae.setTooltip(toggleScale, "Scale");
        ae.groupToggles(toggleSelect, toggleMove, toggleRotate, toggleScale);
        ae.setChecked(toggleSelect, true);

        // Play, Pause and Stop. A box that grows on each side keeps them in the middle. The spacers
        // are named, as boxes are (§7, Conventions), so a layout file can place them.
        int spaceBefore = layout.box(toolbar);
        layout.setNodeName(spaceBefore, "boxSpaceBefore");
        layout.setGrow(spaceBefore, 1.0f);
        ae.actionToggle(toolbar, "togglePlay",  "play.toggle");
        ae.actionToggle(toolbar, "togglePause", "play.pause");
        ae.actionButton(toolbar, "buttonStop",  "play.stop");
        int spaceAfter = layout.box(toolbar);
        layout.setNodeName(spaceAfter, "boxSpaceAfter");
        layout.setGrow(spaceAfter, 1.0f);

        // The hierarchy: the scene's entities, in a tree that scrolls when they outgrow it.
        int hierarchy = screens.columnPanel("hierarchy");
        layout.setPadding(hierarchy, 4.0f);
        layout.setAlignX(hierarchy, AegisLayout.Align.STRETCH);
        layout.setScrollable(hierarchy, true);
        screens.setPanelTitle("hierarchy", "Hierarchy");
        treeScene = ae.treeView(hierarchy, "treeScene");

        // The other docks. Empty for now, each showing its title on its tab.
        emptyDock(screens, "assets",    "Assets");
        emptyDock(screens, "console",   "Console");
        inspector = new InspectorPanel(screens, ae, layout, tree);

        // Viewport: a surface showing the scene, filling the panel. A press on it focuses it,
        // and while it has focus the camera takes the keys.
        int viewport = screens.columnPanel("viewport");
        layout.setPadding(viewport, 1.0f);   // the panel's edge stays visible around the scene
        layout.setAlignX(viewport, AegisLayout.Align.STRETCH);
        surfaceScene = ae.surface(viewport, "surfaceScene");
        layout.setGrow(surfaceScene, 1.0f);
        screens.setPanelTitle("viewport", "Viewport");

        // Status bar (4d): what the scene is doing, the frame rate, how many entities, and the
        // project. The words are labels of their own, so a locale translates them; the numbers
        // are set every frame with setLabel, which copies into the label and allocates nothing.
        // Of the three state words one is shown at a time: the others are hidden.
        int status = screens.barPanel("status");
        layout.setPadding(status, 2.0f);
        layout.setGap(status, 6.0f);
        layout.setAlignY(status, AegisLayout.Align.CENTER);
        labelEditing = ae.label(status, "labelEditing", "Editing");
        labelPlaying = ae.label(status, "labelPlaying", "Playing");
        labelPaused  = ae.label(status, "labelPaused",  "Paused");
        ae.separator(status, "separatorState");
        ae.label(status, "labelFps", "FPS");
        labelFpsValue = ae.label(status, "labelFpsValue", "0");
        ae.separator(status, "separatorFps");
        ae.label(status, "labelEntities", "Entities");
        labelEntitiesValue = ae.label(status, "labelEntitiesValue", "0");
        ae.setLabel(labelFpsValue, "0");        // numbers are code's text from the start:
        ae.setLabel(labelEntitiesValue, "0");   // nothing for a locale to translate
        int statusSpace = layout.box(status);
        layout.setNodeName(statusSpace, "boxStatusSpace");
        layout.setGrow(statusSpace, 1.0f);
        ae.label(status, "labelTheme", "Theme");
        labelThemeName = ae.label(status, "labelThemeName", "");
        labelThemeOrigin[0] = ae.label(status, "labelThemeYours",     "(yours)");
        labelThemeOrigin[1] = ae.label(status, "labelThemeInstalled", "(installed)");
        labelThemeOrigin[2] = ae.label(status, "labelThemeFactory",   "(factory)");
        ae.separator(status, "separatorTheme");
        ae.label(status, "labelLayout", "Layout");
        labelLayoutName = ae.label(status, "labelLayoutName", "");
        labelLayoutOrigin[0] = ae.label(status, "labelLayoutYours",     "(yours)");
        labelLayoutOrigin[1] = ae.label(status, "labelLayoutInstalled", "(installed)");
        labelLayoutOrigin[2] = ae.label(status, "labelLayoutFactory",   "(factory)");
        ae.separator(status, "separatorLayout");
        labelProject = ae.label(status, "labelProject", "");
        // Titles for the bars too, shown only when a layout puts them in tabs.
        screens.setPanelTitle("toolbar", "Toolbar");
        screens.setPanelTitle("status", "Status bar");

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
     * given the docks' context menu, and the status bar says which are in use, and whose.
     */
    private void lookChanged() {
        for (String dock : DOCKS) {
            int pane = screens.paneOf(dock);
            if (pane != AegisLayout.NONE) ae.setContextMenu(layout.firstChild(pane), menuDock);
        }
        ae.setLabel(labelThemeName, look.themeName());
        ae.setLabel(labelLayoutName, look.layoutName());
        for (int i = 0; i < 3; i++) {
            layout.setHidden(labelThemeOrigin[i],  i != look.themeOrigin().ordinal());
            layout.setHidden(labelLayoutOrigin[i], i != look.layoutOrigin().ordinal());
        }
    }

    /** A dock's panel with nothing in it yet but its title. */
    private void emptyDock(AegisScreens screens, String name, String title) {
        int panel = screens.columnPanel(name);
        layout.setPadding(panel, 8.0f);
        layout.setGap(panel, 6.0f);
        layout.setAlignX(panel, AegisLayout.Align.STRETCH);
        screens.setPanelTitle(name, title);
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
        showPlayState();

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

    /** Shows whether the scene is being edited, plays or is paused. */
    private void showPlayState() {
        boolean playing = commands.isPlaying(), paused = commands.isPaused();
        layout.setHidden(labelEditing, playing);
        layout.setHidden(labelPlaying, !playing || paused);
        layout.setHidden(labelPaused,  !paused);
    }

    /**
     * Shows the frame rate and the entity count on the status bar. Call every frame: nothing
     * is allocated, and a number that did not change costs a comparison.
     *
     * @param fps      frames per second
     * @param entities how many entities the scene holds
     */
    public void showStats(int fps, int entities) {
        statusText.setLength(0);
        statusText.append(fps);
        ae.setLabel(labelFpsValue, statusText);
        statusText.setLength(0);
        statusText.append(entities);
        ae.setLabel(labelEntitiesValue, statusText);
    }

    /**
     * Shows the project being edited on the status bar.
     *
     * @param path the project's directory
     */
    public void showProject(String path) { ae.setLabel(labelProject, path); }

    /**
     * The tool chosen on the toolbar.
     *
     * @return {@code "select"}, {@code "move"}, {@code "rotate"} or {@code "scale"}
     */
    public String tool() {
        if (ae.isChecked(toggleMove))   return "move";
        if (ae.isChecked(toggleRotate)) return "rotate";
        if (ae.isChecked(toggleScale))  return "scale";
        return "select";
    }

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
