package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;

/**
 * Keeps what stands between two growing boxes in the middle of a bar, however wide what is on each
 * side of them. The bar's widgets stay its own children, which is what lets a layout file move them.
 */
final class MiddleOfBar {

    private final AegisLayout layout;
    private final int bar, before, after;

    /**
     * @param before the box to the left of what is kept in the middle
     * @param after  the box to its right
     */
    MiddleOfBar(AegisLayout layout, int bar, int before, int after) {
        this.layout = layout;
        this.bar    = bar;
        this.before = before;
        this.after  = after;
    }

    /** A box that takes the room there is. A layout file may name it. */
    static int box(AegisLayout layout, int bar, String name) {
        int box = layout.box(bar);
        layout.setNodeName(box, name);
        layout.setGrow(box, 1.0f);
        return box;
    }

    /** Makes the side that holds less as wide as the other. Call each frame, before the layout is solved. */
    void keep() {
        if (layout.parent(before) != bar || layout.parent(after) != bar) return;   // a layout file moved them
        float left  = layout.x(before) - layout.x(bar);
        float right = layout.x(bar) + layout.width(bar) - layout.x(after) - layout.width(after);
        layout.setWidth(before, Math.max(0.0f, right - left));
        layout.setWidth(after,  Math.max(0.0f, left - right));
    }
}
