package com.aengine.graphics;

import com.aengine.graphics.StreamedImage.Pixels;
import com.aengine.utils.FileSystem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StreamedImageTest {

    @TempDir Path project;

    @BeforeEach
    void mount() { FileSystem.mountProject(project.toString()); }

    @Test
    void aDecodedImageIsTakenOnce() throws Exception {
        atex("a.atex", 2, 3, 2 * 3 * 4);
        StreamedImage image = new StreamedImage("a.atex");
        try (Pixels pixels = await(image)) {
            assertEquals(2, pixels.width());
            assertEquals(3, pixels.height());
            assertEquals(24, pixels.data().remaining());
            assertEquals(0, pixels.data().get(0), "the header is not part of the pixels");
        }
        assertNull(image.take());
    }

    @Test
    void aPngComesBottomRowFirst() throws Exception {
        BufferedImage picture = new BufferedImage(1, 2, BufferedImage.TYPE_INT_ARGB);
        picture.setRGB(0, 0, 0xFFFF0000);
        picture.setRGB(0, 1, 0xFF0000FF);
        ImageIO.write(picture, "png", project.resolve("a.png").toFile());
        try (Pixels pixels = await(new StreamedImage("a.png"))) {
            assertEquals(0, pixels.data().get(0), "red");
            assertEquals((byte) 255, pixels.data().get(2), "blue");
        }
    }

    @Test
    void aReloadGivesTheNewSize() throws Exception {
        atex("a.atex", 2, 3, 2 * 3 * 4);
        StreamedImage image = new StreamedImage("a.atex");
        await(image).close();
        atex("a.atex", 4, 4, 4 * 4 * 4);
        image.reload("a.atex");
        try (Pixels pixels = await(image)) {
            assertEquals(4, pixels.width());
            assertEquals(4, pixels.height());
            assertEquals(4, image.width());
        }
    }

    @Test
    void aFileCutShortGivesNothing() throws Exception {
        Files.write(project.resolve("a.atex"), new byte[] { 0x58, 0x45, 0x54, 0x41, 1, 0, 0, 0, 2, 0 });
        recoversFromABrokenFile();
    }

    @Test
    void aHeaderThatPromisesTooMuchGivesNothing() throws Exception {
        atex("a.atex", 100, 100, 16);
        recoversFromABrokenFile();
    }

    @Test
    void aHeaderWithoutASizeGivesNothing() throws Exception {
        atex("a.atex", -1, -4, 16);
        recoversFromABrokenFile();
    }

    @Test
    void nothingIsGivenAfterDispose() throws Exception {
        atex("a.atex", 2, 3, 2 * 3 * 4);
        StreamedImage image = new StreamedImage("a.atex");
        image.dispose();
        settle(image);
        assertNull(image.take());
    }

    private void recoversFromABrokenFile() throws Exception {
        StreamedImage image = new StreamedImage("a.atex");
        settle(image);
        assertNull(image.take());
        assertEquals(1, image.width());
        atex("a.atex", 2, 3, 2 * 3 * 4);
        image.reload("a.atex");
        try (Pixels pixels = await(image)) {
            assertEquals(2, pixels.width());
        }
    }

    private static Pixels await(StreamedImage image) throws InterruptedException {
        settle(image);
        Pixels pixels = image.take();
        assertNotNull(pixels, "nothing was decoded");
        return pixels;
    }

    private static void settle(StreamedImage image) throws InterruptedException {
        for (long end = System.nanoTime() + 5_000_000_000L; image.loading(); Thread.sleep(2)) {
            assertTrue(System.nanoTime() < end, "still loading after 5 seconds");
        }
    }

    /** Writes an image whose bytes count up from 0. */
    private void atex(String name, int width, int height, int bytes) throws IOException {
        ByteBuffer file = ByteBuffer.allocate(20 + bytes).order(ByteOrder.nativeOrder());
        file.putInt(0x41544558).putInt(1).putInt(width).putInt(height).putInt(4);
        for (int i = 0; i < bytes; i++) file.put((byte) i);
        Files.write(project.resolve(name), file.array());
    }
}
