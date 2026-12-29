package com.aengine.aegis;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** One font per use of text: which one a text is measured in, and that a new scale bakes them all. */
class AegisFontsTest {

    private static final String SANS = "/fonts/IBMPlex/IBMPlexSans-Regular.ttf";
    private static final String BOLD = "/fonts/IBMPlex/IBMPlexSans-SemiBold.ttf";
    private static final String MONO = "/fonts/IBMPlex/IBMPlexMono-Regular.ttf";

    private final Aegis aegis = Aegis.headless(64);

    @Test
    void aUseWithoutAFontTakesTheNormalOne() {
        assertNull(aegis.font(AegisText.TITLE), "nothing was loaded yet");
        AegisFont normal = aegis.loadFont(SANS, 17.0f, 512, 128);
        assertSame(normal, aegis.font());
        assertSame(normal, aegis.font(AegisText.TITLE));
        AegisFont title = aegis.loadFont(AegisText.TITLE, BOLD, 17.0f, 512, 128);
        assertSame(title, aegis.font(AegisText.TITLE));
        assertSame(normal, aegis.font(AegisText.NUMBER));
    }

    @Test
    void aTitleIsMeasuredWithItsOwnFont() {
        loadAll();
        AegisWidgets ae = aegis.widgets();
        int root = aegis.layout().column(AegisLayout.NONE);
        int label = ae.label(root, "labelTransform", "Transform");
        aegis.layout().solve(root, 0.0f, 0.0f, 400.0f, 300.0f);
        float normal = aegis.layout().width(label);
        ae.setTextUse(label, AegisText.TITLE);
        aegis.layout().solve(root, 0.0f, 0.0f, 400.0f, 300.0f);
        assertTrue(aegis.layout().width(label) > normal, "semi-bold is wider");
    }

    @Test
    void everyNumberIsAsWideAsAnother() {
        loadAll();
        AegisFont mono = aegis.font(AegisText.NUMBER);
        for (String text : new String[] { "111", "888", "-0.", "9 1" }) assertEquals(mono.measure("000"), mono.measure(text), 0.01f, text);
    }

    @Test
    void everyFontIsBakedAgainForANewScale() {
        loadAll();
        AegisFont[] before = fonts();
        aegis.bakeFor(1.5f);
        AegisFont[] after = fonts();
        for (int i = 0; i < before.length; i++) {
            assertNotSame(before[i], after[i], AegisText.values()[i].name());
            assertNotSame(after[i], after[(i + 1) % after.length]);
        }
    }

    @Test
    void aFontWithNoArrowsHasOursAtEveryScale() {
        for (float scale : new float[] { 1.0f, 1.25f, 1.5f, 2.0f, 3.0f }) {
            aegis.bakeFor(scale);
            AegisFont font = aegis.loadFont(SANS, 17.0f, 512, 128);
            float[] quad = new float[8];
            for (char arrow : new char[] { AegisFont.ARROW_UP, AegisFont.ARROW_DOWN, AegisFont.ARROW_LEFT, AegisFont.ARROW_RIGHT }) {
                float pen = font.placeGlyph((char) 0, arrow, 0.0f, 20.0f, quad);
                float w = quad[2] - quad[0], h = quad[3] - quad[1];
                boolean vertical = arrow == AegisFont.ARROW_UP || arrow == AegisFont.ARROW_DOWN;
                assertTrue(vertical ? w > h : h > w, arrow + " points the right way");
                assertTrue(w > 2.0f && pen > w && pen < 12.0f, arrow + " is " + w + " wide, and the pen moves " + pen);
                assertTrue(quad[1] > 20.0f - font.lineHeight() && quad[3] <= 20.5f, arrow + " stands on the line");
            }
        }
    }

    private void loadAll() {
        aegis.loadFont(SANS, 17.0f, 512, 128);
        aegis.loadFont(AegisText.TITLE, BOLD, 17.0f, 512, 128);
        aegis.loadFont(AegisText.NUMBER, MONO, 17.0f, 512, 128);
    }

    private AegisFont[] fonts() {
        AegisFont[] all = new AegisFont[AegisText.values().length];
        for (AegisText use : AegisText.values()) all[use.ordinal()] = aegis.font(use);
        return all;
    }
}
