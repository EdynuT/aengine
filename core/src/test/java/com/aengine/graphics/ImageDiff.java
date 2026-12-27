package com.aengine.graphics;

import java.awt.image.BufferedImage;

/** Compares two backends' images of the same scene. */
final class ImageDiff {

    private ImageDiff() {}

    /**
     * Counts the pixels, of either image, that match none of the nine around them in the other: a
     * triangle's edge may be rounded to the pixel beside it, but nothing may be missing or added.
     *
     * @param tolerance how far apart red, green, blue and alpha may each be, of 255
     * @throws IllegalArgumentException if the sizes differ
     */
    static int unmatched(BufferedImage a, BufferedImage b, int tolerance) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
            throw new IllegalArgumentException("Sizes differ: " + a.getWidth() + "x" + a.getHeight() + " and "
                + b.getWidth() + "x" + b.getHeight() + ".");
        }
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (!isNear(a.getRGB(x, y), b, x, y, tolerance) || !isNear(b.getRGB(x, y), a, x, y, tolerance)) count++;
            }
        }
        return count;
    }

    private static boolean isNear(int colour, BufferedImage other, int x, int y, int tolerance) {
        if (isClose(colour, other.getRGB(x, y), tolerance)) return true;   // nearly always
        for (int j = Math.max(0, y - 1); j <= Math.min(other.getHeight() - 1, y + 1); j++) {
            for (int i = Math.max(0, x - 1); i <= Math.min(other.getWidth() - 1, x + 1); i++) {
                if (isClose(colour, other.getRGB(i, j), tolerance)) return true;
            }
        }
        return false;
    }

    private static boolean isClose(int a, int b, int tolerance) {
        for (int shift = 0; shift < 32; shift += 8) {
            if (Math.abs((a >>> shift & 0xFF) - (b >>> shift & 0xFF)) > tolerance) return false;
        }
        return true;
    }
}
