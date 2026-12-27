package com.aengine.graphics;

import com.aengine.utils.FileSystem;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/** Image files for the programs that look at the backends, in a project folder of their own. */
final class TestImages {

    /** Gives a pixel's colour, as {@code 0xAARRGGBB}; the origin is the bottom left. */
    interface Painter { int colour(int x, int y); }

    private static Path project;

    private TestImages() {}

    /** Makes the project folder, and mounts it. */
    static void init() throws IOException {
        project = Files.createTempDirectory("aengine-test-images");
        FileSystem.mountProject(project.toString());
    }

    /** Writes an image as the asset baker does, over the one before if there was one. */
    static void write(String name, int width, int height, Painter painter) throws IOException {
        ByteBuffer file = ByteBuffer.allocate(20 + width * height * 4).order(ByteOrder.nativeOrder());
        file.putInt(0x41544558).putInt(1).putInt(width).putInt(height).putInt(4);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = painter.colour(x, y);
                file.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
            }
        }
        Files.write(project.resolve(name), file.array());
    }

    /**
     * Waits for a texture's file to be read. It reaches the GPU the next time it is drawn.
     *
     * @param width the width the file has, other than the one shown until now
     */
    static void await(TextureAPI texture, int width) {
        for (long end = System.nanoTime() + 5_000_000_000L; texture.getWidth() != width; Thread.onSpinWait()) {
            if (System.nanoTime() > end) throw new IllegalStateException("The image was not read in 5 seconds.");
        }
    }

    static void cleanup() throws IOException {
        try (var files = Files.list(project)) {
            for (Path file : files.toList()) Files.delete(file);
        }
        Files.delete(project);
    }
}
