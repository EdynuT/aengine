package com.aengine.editor.gui;

import com.aengine.aegis.Aegis;
import com.aengine.editor.EditorActions;

/**
 * Hands each key to the one it is for: a shortcut, the interface, or the game. While the game takes
 * the keys it reads them itself, and while something is held in the scene they are nobody's.
 */
final class ShellKeys {

    private final Aegis aegis;
    private final EditorActions.Commands commands;
    private final EditorActions.Screen screen;
    /** Whether the last key pressed was a shortcut: its letter, which comes after it, is not typed too. */
    private boolean taken;

    ShellKeys(Aegis aegis, EditorActions.Commands commands, EditorActions.Screen screen) {
        this.aegis = aegis;
        this.commands = commands;
        this.screen = screen;
    }

    private boolean isInterfaces() { return !EditorActions.gameTakesKeys(commands, screen) && !commands.isHolding(); }

    /**
     * A key pressed. The editor's own come first, so the way out of an unusable interface works
     * whatever the theme and the layout have done to it.
     */
    void press(int key, int mods) {
        var ae = aegis.widgets();
        boolean typing = ae.isTyping() || ae.isAnyOverlayOpen();
        taken = !EditorActions.key(aegis.actions(), commands, screen, key, mods, typing);
        if (!taken) ae.key(key, mods, false);
    }

    /** A key still held, which repeats. */
    void repeat(int key, int mods) { if (isInterfaces()) aegis.widgets().key(key, mods, true); }

    /** A character typed: it comes right after the press of its key. */
    void character(int codepoint) { if (isInterfaces() && !taken) aegis.widgets().character(codepoint); }
}
