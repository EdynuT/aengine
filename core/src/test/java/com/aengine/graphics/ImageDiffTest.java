package com.aengine.graphics;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/** Two backends may round an edge to the pixel beside it, and nothing more. */
class ImageDiffTest {

    @Test
    void theSameImageMatches() {
        assertEquals(0, ImageDiff.unmatched(drawn(20, 8, 10), drawn(20, 8, 10), 4));
    }

    @Test
    void anEdgeOnePixelAwayMatches() {
        assertEquals(0, ImageDiff.unmatched(drawn(20, 8, 10), drawn(21, 8, 10), 4));
        assertTrue(ImageDiff.unmatched(drawn(20, 8, 10), drawn(23, 8, 10), 4) > 0);
    }

    @Test
    void aColourWithinTheToleranceMatches() {
        BufferedImage image = drawn(20, 8, 10), other = drawn(20, 8, 10);
        other.setRGB(2, 2, new Color(4, 0, 0).getRGB());
        assertEquals(0, ImageDiff.unmatched(image, other, 4));
        other.setRGB(2, 2, new Color(5, 0, 0).getRGB());
        assertEquals(1, ImageDiff.unmatched(image, other, 4));
    }

    @Test
    void aMissingShapeDoesNotMatchWhicheverImageLacksIt() {
        BufferedImage empty = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = empty.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 64, 48);
        assertTrue(ImageDiff.unmatched(drawn(20, 8, 10), empty, 4) > 0);
        assertTrue(ImageDiff.unmatched(empty, drawn(20, 8, 10), 4) > 0);
    }

    @Test
    void aThinLineOnOneSideOnlyDoesNotMatch() {
        BufferedImage line = drawn(20, 8, 10);
        for (int y = 0; y < 48; y++) line.setRGB(50, y, Color.WHITE.getRGB());
        assertTrue(ImageDiff.unmatched(line, drawn(20, 8, 10), 4) > 0);
        assertTrue(ImageDiff.unmatched(drawn(20, 8, 10), line, 4) > 0);
    }

    @Test
    void anUpsideDownImageDoesNot() {
        assertTrue(ImageDiff.unmatched(drawn(20, 8, 10), drawn(20, 48 - 8 - 10, 10), 4) > 0);
    }

    @Test
    void anotherSizeIsAnError() {
        BufferedImage small = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        assertThrows(IllegalArgumentException.class, () -> ImageDiff.unmatched(drawn(20, 8, 10), small, 4));
    }

    private static BufferedImage drawn(int x, int y, int size) {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 64, 48);
        g.setColor(Color.ORANGE);
        g.fillRect(x, y, size, size);
        g.dispose();
        return image;
    }
}
