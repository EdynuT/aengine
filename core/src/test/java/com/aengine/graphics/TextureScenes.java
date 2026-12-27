package com.aengine.graphics;

import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;

import java.io.IOException;
import java.nio.ByteBuffer;

/** The scenes of {@link RenderScenes} that are about textures. */
final class TextureScenes {

    private static final int WIDTH = RenderScenes.WIDTH, HEIGHT = RenderScenes.HEIGHT;

    /** A unit is a pixel, the origin at the bottom left. */
    private static final Camera PIXELS = Camera.orthographic(0, WIDTH, 0, HEIGHT);

    private TextureScenes() {}

    static void drawAll(FrameBufferAPI target) throws IOException {
        TestImages.init();
        sprites(target);
        mipmaps(target);
        clipped(target);
        reloaded(target);
        leftover(target);
        TestImages.cleanup();
    }

    /** More textures than a batch takes, tints, see-through quads, quads without a texture, and a missing file. */
    private static void sprites(FrameBufferAPI target) throws IOException {
        TextureAPI[] textures = new TextureAPI[40];
        for (int i = 0; i < textures.length; i++) {
            int number = i;
            TestImages.write("sprite" + i + ".atex", 6 + i % 5, 7, (x, y) -> x == 0 && y == 0 ? 0xFFFFFFFF
                : 0xFF000000 | (number * 6 << 16) | ((x * 40) << 8) | (y * 36));
            textures[i] = RenderContext.createTexture("sprite" + i + ".atex");
        }
        TextureAPI missing = RenderContext.createTexture("missing.png");
        for (int i = 0; i < textures.length; i++) TestImages.await(textures[i], 6 + i % 5);
        RenderScenes.save("sprites", target, () -> {
            Renderer2D.beginScene(PIXELS);
            for (int i = 0; i < 80; i++) {
                Vector3f at = new Vector3f(60 + i % 10 * 93, 40 + i / 10 * 65, 0), size = new Vector3f(75, 50, 1);
                if (i % 9 == 8) Renderer2D.drawQuad(at, size, new Vector4f(0.9f, i / 80.0f, 0.2f, 1));
                else            Renderer2D.drawQuad(at, size, textures[i % 40], i < 40 ? new Vector4f(1) : new Vector4f(1, 0.5f, 0.7f, 1));
            }
            Renderer2D.drawQuad(new Vector3f(300, 270, 0), new Vector3f(300, 200, 1), textures[3], new Vector4f(1, 1, 1, 0.5f));
            Renderer2D.drawQuad(new Vector3f(400, 220, 0), new Vector3f(300, 200, 1), new Vector4f(0.1f, 0.2f, 1, 0.3f));
            Renderer2D.drawQuad(new Vector3f(800, 270, 0), new Vector3f(90, 90, 1), missing, new Vector4f(0, 1, 0, 1));
            Renderer2D.endScene();
        });
        for (TextureAPI texture : textures) texture.cleanup();
        missing.cleanup();
    }

    /** Images drawn smaller and smaller. Every second pixel differs, so without mipmaps they would sparkle. */
    private static void mipmaps(FrameBufferAPI target) throws IOException {
        TestImages.Painter painter = (x, y) -> 0xFF000000 | ((x + y) % 2 * 255) << 16 | (x * 2 & 255) << 8 | (x / 16 + y / 16) % 2 * 200;
        TestImages.write("square.atex", 256, 256, painter);
        TestImages.write("oblong.atex", 100, 60, painter);
        TextureAPI square = RenderContext.createTexture("square.atex"), oblong = RenderContext.createTexture("oblong.atex");
        TestImages.await(square, 256);
        TestImages.await(oblong, 100);
        RenderScenes.save("mipmaps", target, () -> {
            Renderer2D.beginScene(PIXELS);
            float left = 10;
            for (float shrunk : new float[] { 1, 2, 5, 20 }) {
                Renderer2D.drawQuad(new Vector3f(left + 128 / shrunk, 380, 0), new Vector3f(256 / shrunk, 256 / shrunk, 1), square);
                Renderer2D.drawQuad(new Vector3f(left + 128 / shrunk, 100, 0), new Vector3f(100 / shrunk, 60 / shrunk, 1), oblong);
                left += 256 / shrunk + 20;
            }
            Renderer2D.endScene();
        });
        square.cleanup();
        oblong.cleanup();
    }

    /** One byte per pixel, as glyphs are, and a width no multiple of four; seen through four rectangles. */
    private static void clipped(FrameBufferAPI target) throws IOException {
        ByteBuffer bytes = BufferUtils.createByteBuffer(37 * 21);
        for (int i = 0; i < bytes.capacity(); i++) bytes.put(i, (byte) (i % 37 * 5 + i / 37 * 3));
        TextureAPI texture = RenderContext.createTexture(37, 21, TextureFormat.R8, bytes);
        RenderScenes.save("clipped", target, () -> {
            int[][] rectangles = { { 40, 30, 200, 100 }, { -50, 400, 180, 90 }, { 700, 300, 900, 900 }, { 400, 200, 100, 7 }, { 300, 100, -5, 50 } };
            for (int[] at : rectangles) TestScenes.clippedImage(texture.getID(), at[0], at[1], at[2], at[3]);
            TestScenes.clippedImage(0, 0, 0, 0, 0);                      // no texture, and nothing that reads it
            TestScenes.image(texture.getID(), 0.5f, 0.8f, 0.6f, 0.9f);   // the next pipeline is not clipped
        });
        texture.cleanup();
    }

    /** A file saved again, with another size, while its texture is in use. */
    private static void reloaded(FrameBufferAPI target) throws IOException {
        TestImages.write("changing.atex", 8, 8, (x, y) -> 0xFF0000FF);
        TextureAPI texture = RenderContext.createTexture("changing.atex");
        TestImages.await(texture, 8);
        int handle = texture.getID();
        Runnable scene = () -> {
            Renderer2D.beginScene(PIXELS);
            Renderer2D.drawQuad(new Vector3f(480, 270, 0), new Vector3f(800, 400, 1), texture);
            Renderer2D.endScene();
        };
        for (int width : new int[] { 31, 5, 12 }) {
            for (int i = 0; i < 3; i++) RenderScenes.frame(target, scene);
            TestImages.write("changing.atex", width, 9, (x, y) -> 0xFF000000 | (x * 20) << 16 | (y * 28) << 8);
            texture.reload("changing.atex");
            RenderScenes.frame(target, scene);   // the old image, while the new one is read
            TestImages.await(texture, width);
        }
        RenderScenes.save("reloaded", target, scene);
        if (texture.getID() != handle) throw new IllegalStateException("The texture changed its handle.");
        texture.cleanup();
    }

    /** An image is shown, and then sprites are drawn into it: it must not be bound still. */
    private static void leftover(FrameBufferAPI target) throws IOException {
        TestImages.write("small.atex", 4, 4, (x, y) -> 0xFF000000 | (x * 80) << 16 | y * 80);
        TextureAPI texture = RenderContext.createTexture("small.atex");
        TestImages.await(texture, 4);
        FrameBufferAPI other = RenderContext.createFrameBuffer(WIDTH, HEIGHT);
        for (int i = 0; i < RenderScenes.FRAMES; i++) {
            for (int turn = 0; turn < 2; turn++) {
                float at = 200 + 300 * turn;
                RenderScenes.pass(target, () -> {
                    Renderer2D.beginScene(PIXELS);
                    for (int x = 0; x < 3; x++) Renderer2D.drawQuad(new Vector3f(at + x * 100, at / 2, 0), new Vector3f(90, 90, 1), texture);
                    Renderer2D.endScene();
                });
                RenderScenes.pass(other, () -> {
                    TestScenes.image(target.getTextureID(), 0, 0, 1, 1);
                    RenderContext.device().bindTexture(5, target.getTextureID());
                });
            }
            RenderScenes.present();
        }
        RenderScenes.write("leftover", other);
        texture.cleanup();
        other.cleanup();
    }
}
