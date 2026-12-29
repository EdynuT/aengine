package com.aengine.aegis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The draw list's clip stack. */
class AegisDrawListTest {

    @Test
    void clipsPushedPastTheLimitKeepThePopsPaired() {
        // KNOWN_ISSUES #19
        AegisDrawList list = new AegisDrawList(64);
        list.begin(800, 600);
        list.pushClipRect(0, 0, 100, 100);                 // the panel
        for (int i = 0; i < 40; i++) list.pushClipRect(10, 10, 50, 50);
        for (int i = 0; i < 40; i++) list.popClipRect();
        list.addRoundedRect(5, 5, 200, 200, 0, 1, 1, 1, 1);  // still inside the panel
        list.end();

        int last = list.commandCount() - 1;
        assertEquals(100, list.commandClipW(last), "clipped to the panel, not the window");
        assertEquals(100, list.commandClipH(last));
    }

    @Test
    void aLineCoversItsLengthWidthAndSoftEdge() {
        AegisDrawList list = new AegisDrawList(4);
        list.begin(800, 600);
        list.addLine(100, 100, 100, 200, 4, 1, 1, 1, 1);   // straight down
        list.end();
        assertEquals(6, list.indexCount());
        assertEquals(96, corner(list, 0, true), 1e-3f);    // half its width, and two pixels to fade in
        assertEquals(104, corner(list, 0, false), 1e-3f);
        assertEquals(96, corner(list, 1, true), 1e-3f);    // its ends are round, past the points
        assertEquals(204, corner(list, 1, false), 1e-3f);
    }

    @Test
    void aLineOfNoLengthIsADot() {
        AegisDrawList list = new AegisDrawList(4);
        list.begin(800, 600);
        list.addLine(50, 60, 50, 60, 4, 1, 1, 1, 1);
        list.end();
        assertEquals(46, corner(list, 0, true), 1e-3f);
        assertEquals(64, corner(list, 1, false), 1e-3f);
    }

    @Test
    void aQuadIsItsFourCorners() {
        AegisDrawList list = new AegisDrawList(1);
        list.begin(800, 600);
        list.addQuad(10, 20, 60, 30, 50, 90, 15, 70, 1, 1, 1, 1);
        list.addQuad(0, 0, 1, 0, 1, 1, 0, 1, 1, 1, 1, 1);   // past the room there is
        list.end();
        assertEquals(6, list.indexCount());
        assertEquals(10, corner(list, 0, true));
        assertEquals(60, corner(list, 0, false));
        assertEquals(20, corner(list, 1, true));
        assertEquals(90, corner(list, 1, false));
    }

    /** The least or the most of the vertices' X (0) or Y (1). */
    private static float corner(AegisDrawList list, int axis, boolean least) {
        float found = least ? Float.MAX_VALUE : -Float.MAX_VALUE;
        for (int i = axis; i < list.vertexWords(); i += AegisDrawList.WORDS_PER_VERTEX) {
            float at = Float.intBitsToFloat(list.vertices()[i]);
            found = least ? Math.min(found, at) : Math.max(found, at);
        }
        return found;
    }
}
