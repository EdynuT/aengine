package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisWidgets;
import com.aengine.graphics.GraphicsAPI;
import com.aengine.graphics.RenderContext;
import com.aengine.utils.Logger;

/**
 * Choosing the graphics API. The window is made for one of them, so a choice is for the next
 * start, and a dialog offers that start now.
 */
final class GraphicsChooser {

    private final AegisWidgets ae;
    private final Runnable restart;
    private final int dialogRestart, buttonLater, buttonCancel, buttonNow;
    private GraphicsAPI next;

    /**
     * @param ae      the interface's widgets
     * @param layout  its layout
     * @param restart closes the editor and opens it again
     */
    GraphicsChooser(AegisWidgets ae, AegisLayout layout, Runnable restart) {
        this.ae = ae;
        this.restart = restart;
        GraphicsAPI kept = ShellFiles.readGraphicsApi();
        next = kept == null ? GraphicsAPI.OPENGL : kept;

        // Cancel comes first, so focus lands on it: Enter pressed by habit loses nothing.
        dialogRestart = ae.dialog("dialogRestart", "Restart the editor?");
        ae.label(dialogRestart, "labelRestart", "The scene is saved, and the graphics API changes when the editor opens again.");
        int buttons = layout.row(dialogRestart);
        layout.setGap(buttons, 8.0f);
        buttonCancel = ae.button(buttons, "buttonCancel", "Cancel");
        buttonLater  = ae.button(buttons, "buttonRestartLater", "Restart later");
        buttonNow    = ae.button(buttons, "buttonRestartSave", "Restart now");
    }

    /** @return the API the next start uses */
    GraphicsAPI next() { return next; }

    /**
     * Keeps the API the next start uses, and offers that start now unless this run has it already.
     *
     * @param api the API
     */
    void choose(GraphicsAPI api) {
        keep(api);
        if (api != RenderContext.getAPI()) ae.openDialog(dialogRestart);
    }

    private void keep(GraphicsAPI api) {
        next = api;
        ShellFiles.saveGraphicsApi(api);
        Logger.info(Logger.System.UI, "The next start draws with %s.", api);
    }

    /** Acts on the answer to the restart question, if it came this frame. */
    void update() {
        boolean now = ae.wasActivated(buttonNow);
        boolean cancelled = ae.wasActivated(buttonCancel) || ae.wasCancelled(dialogRestart);   // Esc and the x too
        if (now || cancelled || ae.wasActivated(buttonLater)) ae.closeDialog(dialogRestart);
        if (cancelled) keep(RenderContext.getAPI());   // back to the one in use
        if (now) restart.run();
    }
}
