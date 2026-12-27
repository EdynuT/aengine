package com.aengine.graphics;

import javax.imageio.ImageIO;
import java.io.File;
import java.io.IOException;

/**
 * Compares what {@link RenderScenes} drew with each backend: {@code ./gradlew :core:compareBackends}.
 * Takes the two directories.
 */
public final class CompareImages {

    /** How far apart a colour may be, of 255: the two drivers round shading differently. */
    private static final int TOLERANCE = 4;

    /**
     * The same, for the scene with the ground. Its lines are thinner than a pixel in the distance,
     * so how a driver rounds the ground's corners changes how dark each pixel of a line is. With
     * OpenGL running on the Vulkan driver (Mesa's Zink) most of the difference goes away: it is the
     * drivers', not the backends'.
     */
    private static final int GRID_TOLERANCE = 16;

    /** A cube's side seen almost edge-on may reach a single pixel with one driver, and none with the other. */
    private static final int MOST_PIXELS = 5;

    private CompareImages() {}

    public static void main(String[] args) throws IOException {
        File first = new File(args[0]), second = new File(args[1]);
        boolean same = true;
        for (String scene : RenderScenes.COMPARED) {
            int unmatched = ImageDiff.unmatched(ImageIO.read(new File(first, scene + ".png")),
                                                ImageIO.read(new File(second, scene + ".png")), scene.equals("grid") ? GRID_TOLERANCE : TOLERANCE);
            System.out.printf("%-8s %s%n", scene, unmatched == 0 ? "the same" : unmatched + (unmatched == 1 ? " pixel differs" : " pixels differ"));
            same &= unmatched <= MOST_PIXELS;
        }
        System.out.println("Images: " + first.getParentFile().getAbsolutePath());
        if (!same) System.exit(1);
    }
}
