package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisLook;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisWidgets;

/**
 * The toolbar: saving, the history, the tools and creating on the left; Play, Pause and Stop in the middle, as
 * Unity's and Godot's. Each is an action, shown by its icon, with its text and key in a tooltip.
 */
final class Toolbar {

    private final MiddleOfBar middle;

    Toolbar(AegisScreens screens, AegisWidgets ae, AegisLayout layout) {
        int panel = screens.barPanel("toolbar");
        layout.setPadding(panel, 6.0f);
        layout.setGap(panel, 2.0f);
        layout.setAlignY(panel, AegisLayout.Align.CENTER);
        screens.setPanelTitle("toolbar", "Toolbar");   // shown only if a layout puts it in tabs

        button(ae, panel, "buttonSave", "scene.save");
        ae.separator(panel, "separatorSave");
        button(ae, panel, "buttonUndo", "edit.undo");
        button(ae, panel, "buttonRedo", "edit.redo");
        ae.separator(panel, "separatorHistory");
        ae.actionToggle(panel, "toggleSelect", "tool.select");
        ae.actionToggle(panel, "toggleMove",   "tool.move");
        ae.actionToggle(panel, "toggleRotate", "tool.rotate");
        ae.actionToggle(panel, "toggleScale",  "tool.scale");
        ae.actionToggle(panel, "toggleSnap",      "view.snap");
        ae.actionToggle(panel, "toggleLocalAxes", "view.localAxes");
        ae.separator(panel, "separatorTools");
        button(ae, panel, "buttonCreateCube", "create.cube");
        button(ae, panel, "buttonCreateQuad", "create.quad");
        ae.separator(panel, "separatorCreate");
        ae.actionToggle(panel, "toggleGrid", "view.grid");

        int before = MiddleOfBar.box(layout, panel, "boxSpaceBefore");
        ae.setLook(ae.actionToggle(panel, "togglePlay", "play.toggle"), AegisLook.PRIMARY);
        ae.actionToggle(panel, "togglePause", "play.pause");
        button(ae, panel, "buttonStop", "play.stop");
        int after = MiddleOfBar.box(layout, panel, "boxSpaceAfter");
        middle = new MiddleOfBar(layout, panel, before, after);
    }

    private static void button(AegisWidgets ae, int panel, String name, String action) {
        ae.setLook(ae.actionButton(panel, name, action), AegisLook.FLAT);
    }

    /** Call each frame, before the layout is solved. */
    void beginFrame() { middle.keep(); }
}
