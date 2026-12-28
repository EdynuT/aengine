package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisWidgets;

/**
 * The menu bar. Its items are the editor's actions, so nothing here knows what a command does;
 * see {@link com.aengine.editor.EditorActions}.
 */
final class MenuBar {

    /** View, and its two lists of files, which {@link LookChooser} fills. */
    final int menuView, menuTheme, menuLayout;

    MenuBar(AegisScreens screens, AegisWidgets ae, AegisLayout layout) {
        int panel = screens.rowPanel("menu");
        layout.setPadding(panel, 2.0f);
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
        ae.actionItem(menuEdit, "menuItemDelete", "edit.delete");

        int menuCreate = ae.menu(bar, "menuCreate", "Create");
        ae.actionItem(menuCreate, "menuItemCreateCube", "create.cube");
        ae.actionItem(menuCreate, "menuItemCreateQuad", "create.quad");

        menuView = ae.menu(bar, "menuView", "View");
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
    }
}
