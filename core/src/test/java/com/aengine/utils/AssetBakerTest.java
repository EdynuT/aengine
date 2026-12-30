package com.aengine.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AssetBakerTest {

    @TempDir Path project;

    private void image(String name, String format, int width, int height) throws IOException {
        Path file = project.resolve("src/textures").resolve(name);
        Files.createDirectories(file.getParent());
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, file.toFile());
    }

    /** Both were written at once, and the file could end with parts of each. */
    @Test
    void ofTwoImagesOfOneNameTheFirstIsBakedWhole() throws IOException {
        image("box.png", "png", 900, 900);
        image("box.jpg", "jpg", 300, 1500);
        image("inside/box.png", "png", 8, 4);
        for (int i = 0; i < 20; i++) {
            int before = Logger.warnings();
            AssetBaker.bakeDirectory(project.resolve("src").toString(), project.resolve("baked").toString());
            assertEquals(1, Logger.warnings() - before, "the one left out is told");
            isWhole("textures/box.atex", 300, 1500);
            isWhole("textures/inside/box.atex", 8, 4);
        }
    }

    private void isWhole(String file, int width, int height) throws IOException {
        ByteBuffer baked = ByteBuffer.wrap(Files.readAllBytes(project.resolve("baked").resolve(file))).order(ByteOrder.nativeOrder());
        assertEquals(width, baked.getInt(8));
        assertEquals(height, baked.getInt(12));
        assertEquals(20 + width * height * 4, baked.capacity());
    }
}
