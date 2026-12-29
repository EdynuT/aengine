package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayoutFile;

import java.io.StringReader;

/**
 * The editor's layout as the engine ships it, compiled in: what a screen falls back to when
 * neither the user's {@code layout.json} nor the installation's describes it (§7, <em>Two
 * files</em>).
 *
 * <p>Written in the layout file's own format and read by the same reader, so there is one way
 * a screen is described and one way it is built, and the shell's designer can copy it into a
 * file as a starting point. It names the panels the editor registers; a mistake in it is a bug
 * in the engine, and is reported like any file's.</p>
 */
public final class FactoryLayout {

    private FactoryLayout() { }

    /** Where it says it comes from, in the log. */
    public static final String SOURCE = "factory layout";

    /**
     * Raised when the arrangement below changes shape. The user's own arrangement is of one version,
     * so theirs of an earlier one is set aside, not applied to a screen it was not made for.
     */
    static final int VERSION = 2;

    /**
     * The editor screen; see {@code docs/EDITOR_INTERFACE.md}. The menu bar and the toolbar across
     * the top, the status bar across the bottom. Between them the hierarchy beside the scene,
     * whose tabs the game shares, with the assets and the console under both, and the inspector the
     * whole height on the right. Every dock is a {@code "tabs"}, so each shows its title and more
     * panels can share it, and those beside the scene are {@code "resizable"}: the user drags the edge they share with it. Sizes
     * and spacing between panels are here; spacing inside a panel is its code's.
     */
    static final String TEXT = """
        {
          "name": "Factory",
          "description": "Menu bar and toolbar on top, status bar below; the hierarchy beside the scene and the game, assets and console under both, the inspector the whole height on the right.",
          "format": 1,

          "screens": {
            "editor": {
              "root": { "type": "column", "alignX": "stretch", "children": [
                { "type": "panel", "panel": "menu",    "height": 32 },
                { "type": "panel", "panel": "toolbar", "height": 40 },
                { "type": "row", "grow": 1, "padding": 4, "gap": 4, "alignY": "stretch", "children": [
                  { "type": "column", "grow": 1, "gap": 4, "alignX": "stretch", "children": [
                    { "type": "row", "grow": 1, "gap": 4, "alignY": "stretch", "children": [
                      { "type": "tabs", "width": 262, "resizable": true, "panels": ["hierarchy"] },
                      { "type": "tabs", "grow": 1, "panels": ["viewport", "game"] }
                    ]},
                    { "type": "tabs", "height": 236, "resizable": true, "panels": ["assets", "console"] }
                  ]},
                  { "type": "tabs", "width": 336, "resizable": true, "panels": ["inspector"] }
                ]},
                { "type": "panel", "panel": "status", "height": 24 }
              ]}
            }
          }
        }
        """;

    /**
     * Reads it. A new description each call, with its own report.
     *
     * @return the factory layout
     * @throws IllegalStateException if it cannot be read at all — a bug, never the user's file
     */
    public static AegisLayoutFile read() {
        try {
            return AegisLayoutFile.parse(new StringReader(TEXT), SOURCE);
        } catch (AegisLayoutFile.Unusable e) {
            throw new IllegalStateException("The factory layout is broken: " + e.getMessage(), e);
        }
    }
}
