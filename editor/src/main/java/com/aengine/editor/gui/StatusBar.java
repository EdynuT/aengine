package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisText;
import com.aengine.aegis.AegisWidgets;
import com.aengine.editor.EditorActions;
import com.aengine.graphics.RenderContext;
import com.aengine.utils.Logger;

/**
 * The status bar: what the editor is doing, how many entities there are and which is selected; then
 * the warnings in the log, the graphics API and the frame rate.
 *
 * <p>The words are labels of their own, so a locale translates them. The numbers and names are set
 * with {@code setLabel}, which copies into the label, so a frame allocates nothing.</p>
 */
final class StatusBar {

    private final AegisWidgets ae;
    private final AegisLayout layout;
    private final EditorActions.Commands commands;

    /** Of the three words one is shown at a time. */
    private final int labelEditing, labelPlaying, labelPaused;
    private final int labelEntitiesValue, separatorSelected, labelSelected, labelSelectedName;
    private final int labelWarnings, labelWarningsValue, separatorWarnings, labelFpsValue;

    private final StringBuilder number = new StringBuilder(16);

    StatusBar(AegisScreens screens, AegisWidgets ae, AegisLayout layout, EditorActions.Commands commands) {
        this.ae = ae;
        this.layout = layout;
        this.commands = commands;
        int panel = screens.barPanel("status");
        layout.setPadding(panel, 0.0f);
        layout.setGap(panel, 6.0f);
        layout.setAlignY(panel, AegisLayout.Align.CENTER);
        screens.setPanelTitle("status", "Status bar");   // shown only if a layout puts it in tabs

        margin(panel, "boxStatusLeft");
        labelEditing = ae.label(panel, "labelEditing", "Editing");
        labelPlaying = ae.label(panel, "labelPlaying", "Playing: stop it to edit");
        labelPaused  = ae.label(panel, "labelPaused",  "Paused: stop it to edit");
        ae.separator(panel, "separatorState");
        dim(ae.label(panel, "labelEntities", "Entities"));
        labelEntitiesValue = number(panel, "labelEntitiesValue");
        separatorSelected = ae.separator(panel, "separatorSelected");
        labelSelected     = ae.label(panel, "labelSelected", "Selected:");
        labelSelectedName = ae.label(panel, "labelSelectedName", "");
        dim(labelSelected);

        MiddleOfBar.box(layout, panel, "boxStatusSpace");
        labelWarnings = ae.label(panel, "labelWarnings", "Warnings");
        ae.setIcon(labelWarnings, "warning");
        labelWarningsValue = number(panel, "labelWarningsValue");
        separatorWarnings = ae.separator(panel, "separatorWarnings");
        int labelApi = ae.label(panel, "labelGraphicsApi", "");
        ae.setLabel(labelApi, switch (RenderContext.getAPI()) {
            case OPENGL    -> "OpenGL";
            case VULKAN    -> "Vulkan";
            case DIRECTX12 -> "DirectX 12";
        });
        dim(labelApi);
        ae.separator(panel, "separatorApi");
        labelFpsValue = number(panel, "labelFpsValue");
        dim(ae.label(panel, "labelFps", "FPS"));
        margin(panel, "boxStatusRight");
    }

    private void margin(int panel, String name) {
        int box = layout.box(panel);
        layout.setNodeName(box, name);
        layout.setWidth(box, 2.0f);   // with the gap, 8
    }

    private void dim(int label) { ae.setDim(label, true); }

    private int number(int panel, String name) {
        int label = ae.label(panel, name, "0");
        ae.setTextUse(label, AegisText.NUMBER);
        ae.setLabel(label, "0");   // code's text from the start: nothing for a locale to translate
        return label;
    }

    /**
     * Shows this frame's numbers.
     *
     * @param fps      frames per second
     * @param entities how many entities the scene holds
     * @param selected the selected entity's name, or null when none is
     */
    void show(int fps, int entities, String selected) {
        boolean playing = commands.isPlaying(), paused = commands.isPaused();
        layout.setHidden(labelEditing, playing);
        layout.setHidden(labelPlaying, !playing || paused);
        layout.setHidden(labelPaused,  !paused);
        write(labelFpsValue, fps);
        write(labelEntitiesValue, entities);

        layout.setHidden(separatorSelected, selected == null);
        layout.setHidden(labelSelected,     selected == null);
        layout.setHidden(labelSelectedName, selected == null);
        if (selected != null) ae.setLabel(labelSelectedName, selected);

        int warnings = Logger.warnings();
        layout.setHidden(labelWarnings,      warnings == 0);
        layout.setHidden(labelWarningsValue, warnings == 0);
        layout.setHidden(separatorWarnings,  warnings == 0);
        write(labelWarningsValue, warnings);
    }

    private void write(int label, int value) {
        number.setLength(0);
        number.append(value);
        ae.setLabel(label, number);
    }
}
