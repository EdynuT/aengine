package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisWidgets;

/**
 * The menu bar. Its items are the editor's actions, so nothing here knows what a command does;
 * see {@link com.aengine.editor.EditorActions}. Beside the menus, the scene and the layout in use.
 */
final class MenuBar {

    /** View, and its two lists of files, which {@link LookChooser} fills. */
    final int menuView, menuTheme, menuLayout;

    private final AegisWidgets ae;
    private final int labelScene, labelLayoutName;
    private final MiddleOfBar middle;

    MenuBar(AegisScreens screens, AegisWidgets ae, AegisLayout layout) {
        this.ae = ae;
        int panel = screens.barPanel("menu");
        layout.setPadding(panel, 3.0f);
        layout.setGap(panel, 6.0f);
        layout.setAlignY(panel, AegisLayout.Align.STRETCH);
        screens.setPanelTitle("menu", "Menu");   // shown only if a layout puts it in tabs
        int bar = ae.menuBar(panel, "menuBarMain");

        int menuFile = ae.menu(bar, "menuFile", "File");
        ae.actionItem(menuFile, "menuItemSaveScene", "scene.save");
        ae.separator(menuFile, "separatorFile");
        ae.actionItem(menuFile, "menuItemQuit", "editor.quit");

        int menuEdit = ae.menu(bar, "menuEdit", "Edit");
        ae.actionItem(menuEdit, "menuItemUndo", "edit.undo");
        ae.actionItem(menuEdit, "menuItemRedo", "edit.redo");
        ae.separator(menuEdit, "separatorEdit");
        ae.actionItem(menuEdit, "menuItemRename", "edit.rename");
        ae.actionItem(menuEdit, "menuItemDuplicate", "edit.duplicate");
        ae.actionItem(menuEdit, "menuItemTakeOut", "edit.takeOut");
        ae.actionItem(menuEdit, "menuItemDelete", "edit.delete");
        ae.separator(menuEdit, "separatorGround");
        ae.actionItem(menuEdit, "menuItemSolidGround", "scene.solidGround");

        int menuCreate = ae.menu(bar, "menuCreate", "Create");
        ae.actionItem(menuCreate, "menuItemCreateEmpty", "create.empty");
        ae.actionItem(menuCreate, "menuItemCreateChild", "create.child");
        ae.actionItem(menuCreate, "menuItemCreateCube", "create.cube");
        ae.actionItem(menuCreate, "menuItemCreateQuad", "create.quad");
        ae.actionItem(menuCreate, "menuItemCreateCamera", "create.camera");

        menuView = ae.menu(bar, "menuView", "View");
        ae.actionItem(menuView, "menuItemGrid", "view.grid");
        ae.actionItem(menuView, "menuItemColliders", "view.colliders");
        ae.actionItem(menuView, "menuItemBeams", "view.beams");
        ae.actionItem(menuView, "menuItemSnap",      "view.snap");
        ae.actionItem(menuView, "menuItemLocalAxes", "view.localAxes");
        ae.actionItem(menuView, "menuItemFocus",     "view.focus");
        ae.separator(menuView, "separatorScene");
        ae.actionItem(menuView, "menuItemGame",      "view.game");
        ae.actionItem(menuView, "menuItemHierarchy", "view.hierarchy");
        ae.actionItem(menuView, "menuItemAssets",    "view.assets");
        ae.actionItem(menuView, "menuItemInspector", "view.inspector");
        ae.actionItem(menuView, "menuItemConsole",   "view.console");
        ae.separator(menuView, "separatorView");
        menuTheme  = ae.subMenu(menuView, "menuTheme", "Theme");
        menuLayout = ae.subMenu(menuView, "menuLayout", "Layout");
        ae.actionItem(menuView, "menuItemRestoreLayout", "look.undoArrangement");
        ae.actionItem(menuView, "menuItemFactoryLook",   "look.factory");
        ae.separator(menuView, "separatorGraphics");
        int menuGraphics = ae.subMenu(menuView, "menuGraphics", "Graphics API");
        ae.setEnabled(ae.menuItem(menuGraphics, "menuItemGraphicsNext", "From the next start"), false);
        ae.actionItem(menuGraphics, "menuItemOpenGL", "graphics.useOpenGL");
        ae.actionItem(menuGraphics, "menuItemVulkan", "graphics.useVulkan");

        // The scene's name in the middle, and the layout in use at the right.
        int before = MiddleOfBar.box(layout, panel, "boxMenuSpaceBefore");
        labelScene = ae.label(panel, "labelScene", "");
        ae.setDim(labelScene, true);
        int after = MiddleOfBar.box(layout, panel, "boxMenuSpaceAfter");
        middle = new MiddleOfBar(layout, panel, before, after);
        ae.setDim(ae.label(panel, "labelLayout", "Layout:"), true);
        labelLayoutName = ae.label(panel, "labelLayoutName", "");
        int margin = layout.box(panel);
        layout.setNodeName(margin, "boxMenuRight");
        layout.setWidth(margin, 2.0f);
    }

    /** Call each frame, before the layout is solved. */
    void beginFrame() { middle.keep(); }

    /**
     * Shows which scene is being edited.
     *
     * @param scene   its file's name
     * @param project the project's directory, shown while the pointer is on the name
     */
    void showScene(String scene, String project) {
        ae.setLabel(labelScene, scene);
        ae.setTooltip(labelScene, project);
    }

    /** Shows the name of the layout in use. */
    void showLayout(String name) { ae.setLabel(labelLayoutName, name); }
}
