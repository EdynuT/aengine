package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisWidgets;
import com.aengine.editor.EditorActions;

/** Asks what to do with changes that were not saved, before the editor closes. */
final class QuitDialog {

    private final AegisWidgets ae;
    private final EditorActions.Commands commands;
    private final int dialogQuit, buttonCancel, buttonDiscard, buttonSave;

    QuitDialog(AegisWidgets ae, AegisLayout layout, EditorActions.Commands commands) {
        this.ae = ae;
        this.commands = commands;

        dialogQuit = ae.dialog("dialogQuit", "Save before closing?");
        ae.label(dialogQuit, "labelQuit", "The scene has changes that were not saved.");
        int buttons = layout.row(dialogQuit);
        layout.setGap(buttons, 8.0f);
        // Cancel comes first, so focus lands on it: Enter pressed by habit loses nothing.
        buttonCancel  = ae.button(buttons, "buttonCancel", "Cancel");
        buttonDiscard = ae.button(buttons, "buttonQuitDiscard", "Close without saving");
        buttonSave    = ae.button(buttons, "buttonQuitSave", "Save and close");
    }

    /** Opens the question. */
    void ask() { ae.openDialog(dialogQuit); }

    /** Acts on the answer, if it came this frame. */
    void update() {
        boolean save      = ae.wasActivated(buttonSave);
        boolean discard   = ae.wasActivated(buttonDiscard);
        boolean cancelled = ae.wasActivated(buttonCancel) || ae.wasCancelled(dialogQuit);   // Esc and the x too
        if (save || discard || cancelled) ae.closeDialog(dialogQuit);
        if (save) commands.saveAndQuit();
        if (discard) commands.quitNow();
    }
}
