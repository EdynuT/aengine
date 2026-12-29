package com.aengine.graphics;

import com.aengine.core.Window;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.graphics.vulkan.VulkanDevice;
import com.aengine.graphics.vulkan.VulkanPixels;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.opengl.GL11.*;

/**
 * Draws the scenes of {@link TestScenes} with the backend {@code aengine.api} names, and saves
 * them to the directory it is given. {@code ./gradlew :core:compareBackends} runs it for both.
 */
public final class RenderScenes {

    /** The scenes both backends must draw alike, by the names of their files. */
    static final List<String> COMPARED = List.of("cubes", "outline", "nested", "cameras", "flat", "views", "ground", "overlay", "resized", "shown", "grid", "untextured",
        "sprites", "blended", "mipmaps", "clipped", "reloaded", "leftover");

    static final int WIDTH = 960, HEIGHT = 540;
    /** Drawn more than once, so that two frames are in flight. */
    static final int FRAMES = 4;

    private static final String OVERLAY_VERTEX = """
        #version 330 core
        layout (location = 0) in vec2 a_Position;
        layout (location = 1) in vec4 a_Color;
        out vec4 v_Color;
        void main() { v_Color = a_Color; gl_Position = vec4(a_Position, 0.0, 1.0); }""";
    private static final String OVERLAY_FRAGMENT = """
        #version 330 core
        in vec4 v_Color;
        out vec4 color;
        void main() { color = v_Color; }""";

    private static GraphicsDevice device;
    private static File directory;

    private RenderScenes() {}

    public static void main(String[] args) throws IOException {
        directory = new File(args[0]);
        directory.mkdirs();
        Window window = new Window("AEngine: drawing the test scenes");
        window.init();
        device = RenderContext.device();
        TestScenes.init();

        Camera camera = TestScenes.camera(25, WIDTH, HEIGHT);
        FrameBufferAPI target = RenderContext.createFrameBuffer(WIDTH, HEIGHT);
        save("cubes",   target, () -> TestScenes.cubes(camera));
        save("outline", target, () -> TestScenes.outline(camera));
        save("nested",  target, () -> TestScenes.nested(camera));
        save("cameras", target, () -> {
            TestScenes.outline(camera);
            TestScenes.cube(TestScenes.camera(110, WIDTH, HEIGHT));
        });
        save("flat", target, TestScenes::flat);
        save("grid", target, () -> {
            TestScenes.cubes(camera);
            TestScenes.grid(camera);
        });
        views(target);
        ground(target);
        untextured(target);
        overlay(target);
        resized();
        shown(camera, target);
        fresh();
        TextureScenes.drawAll(target);

        target.cleanup();
        TestScenes.cleanup();
        window.cleanup();
        if (device instanceof VulkanDevice vulkan) {
            System.out.println(vulkan.validated() ? "Validation messages: " + vulkan.problems()
                : "The validation layer is not installed, so nothing was checked.");
            if (!vulkan.validated() || vulkan.problems() > 0) System.exit(1);
        }
    }

    /** As the editor with the scene and the game side by side: two images in one frame, each through a camera of its own, one resized each frame. */
    private static void views(FrameBufferAPI target) throws IOException {
        FrameBufferAPI scene = RenderContext.createFrameBuffer(WIDTH, HEIGHT), game = RenderContext.createFrameBuffer(1, 1);
        Registry registry = TestScenes.world();
        SceneRenderer renderer = new SceneRenderer();
        Camera first = TestScenes.camera(25, WIDTH / 2, HEIGHT), second = Camera.orthographic(-1, 1, -1, 1);
        for (int i = 1; i <= 60; i++) {
            game.resize(i * 8, 30 + i * 7);
            second.setOrthographic(12, (float) game.getWidth() / game.getHeight(), -1000, 1000);
            pass(scene, () -> TestScenes.world(renderer, registry, first));
            pass(game,  () -> TestScenes.world(renderer, registry, second));
            pass(target, () -> {
                TestScenes.image(scene.getTextureID(), 0, 0, 0.5f, 1);
                TestScenes.image(game.getTextureID(), 0.5f, 0, 1, 1);
            });
            present();
        }
        write("views", target);
        scene.cleanup();
        game.cleanup();
    }

    /** Solid ground alone, from low over it: one colour to the horizon, wherever the camera is turned. */
    private static void ground(FrameBufferAPI target) throws IOException {
        Registry registry = new Registry();
        registry.setGroundSolid(true);
        SceneRenderer renderer = new SceneRenderer();
        for (int yaw = 0; yaw <= 40; yaw += 5) {
            Camera camera = Camera.perspective(60, (float) WIDTH / HEIGHT, 0.1f, 1000);
            camera.setWorld(new Matrix4f().translate(0, 1, 8).rotateY((float) Math.toRadians(yaw)));
            frame(target, () -> TestScenes.world(renderer, registry, camera));
            ByteBuffer pixels = pixels(target);
            Set<Integer> colours = new HashSet<>();
            for (int pixel = 0; pixel < WIDTH * HEIGHT; pixel++) colours.add(pixels.getInt(pixel * 4));
            if (colours.size() != 2) throw new IllegalStateException("The sky and the ground have " + colours.size() + " colours at a yaw of " + yaw + ".");
        }
        write("ground", target);
    }

    /** What has no texture, seen from the front: squares of half a unit whatever the scale, four on a face of the unit cube. */
    private static void untextured(FrameBufferAPI target) throws IOException {
        Camera camera = Camera.orthographic(-1, 1, -1, 1);
        camera.setOrthographic(6, (float) WIDTH / HEIGHT, -1000, 1000);
        Registry registry = new Registry();
        float[] middles = { -2.5f, 1, 2.5f, 4.25f }, sizes = { 4, 1, 1, 2 };
        for (int i = 0; i < middles.length; i++) {
            int e = registry.createEntity();
            registry.addComponent(e, new TransformComponent(new Vector3f(middles[i], 0, 0), new Vector3f(), new Vector3f(sizes[i])));
            registry.addComponent(e, ComponentRegistry.engine().create(i < 2 ? MeshComponent.class : SpriteComponent.class));
        }
        SceneRenderer renderer = new SceneRenderer();
        save("untextured", target, () -> TestScenes.world(renderer, registry, camera));

        ByteBuffer pixels = pixels(target);
        float unit = HEIGHT / 6.0f;
        int row = Math.round(HEIGHT / 2.0f + unit / 4);   // through the middle of a square
        for (int i = 0; i < middles.length; i++) {
            int from = Math.round(WIDTH / 2.0f + (middles[i] - sizes[i] / 2) * unit), to = Math.round(from + sizes[i] * unit), lines = 0;
            int plain = pixels.get((row * WIDTH + from + Math.round(unit / 4)) * 4) & 0xFF;
            boolean on = false;
            for (int x = from; x < to; x++) {
                boolean dark = (pixels.get((row * WIDTH + x) * 4) & 0xFF) < plain - 10;
                if (dark && !on) lines++;
                on = dark;
            }
            int expected = Math.round(sizes[i] * 2) + 1;   // the edges too
            if (lines != expected) throw new IllegalStateException("Object " + i + " has " + lines + " lines across, not " + expected + ".");
        }
    }

    /** Two uploads to one mesh in one pass, see-through and overlapping, coloured by vertex. */
    private static void overlay(FrameBufferAPI target) throws IOException {
        VertexAttribute[] layout = { VertexAttribute.FLOAT2, VertexAttribute.RGBA8 };
        ShaderAPI shader = RenderContext.createShader(OVERLAY_VERTEX, OVERLAY_FRAGMENT, true);
        PipelineAPI pipeline = RenderContext.createPipeline(PipelineDescription.of(shader, layout).withBlend());
        DynamicMeshAPI mesh = RenderContext.createDynamicMesh(64, 16, layout);
        save("overlay", target, () -> {
            pipeline.bind();
            mesh.upload(triangle(-0.8f, -0.7f, 0.9f, 0xFF2040E0), 9, new int[] { 0, 1, 2 }, 3);
            mesh.draw(0, 3);
            mesh.upload(triangle(-0.3f, -0.2f, 1.0f, 0x8040C020), 9, new int[] { 0, 1, 2 }, 3);
            mesh.draw(0, 3);
        });
        mesh.cleanup();
        pipeline.cleanup();
        shader.cleanup();
    }

    /** Three vertices; the last is see-through. The colour is ABGR, which puts red first in memory. */
    private static int[] triangle(float x, float y, float size, int colour) {
        return new int[] {
            Float.floatToRawIntBits(x),        Float.floatToRawIntBits(y),               colour,
            Float.floatToRawIntBits(x + size), Float.floatToRawIntBits(y + size * 0.2f), colour ^ 0x00FF00FF,
            Float.floatToRawIntBits(x),        Float.floatToRawIntBits(y + size),        colour & 0x20FFFFFF,
        };
    }

    /** The frame buffer changes size between two frames, while the first may still be drawn. */
    private static void resized() throws IOException {
        FrameBufferAPI target = RenderContext.createFrameBuffer(300, 200);
        Camera camera = TestScenes.camera(25, 500, 700);
        for (int[] size : new int[][] { {300, 200}, {800, 300}, {500, 700} }) {
            target.resize(size[0], size[1]);
            frame(target, () -> TestScenes.cubes(camera));
        }
        save("resized", target, () -> TestScenes.cubes(camera));
        target.cleanup();
    }

    /** A chequerboard of two images, 300 draws that each change the texture. */
    private static void shown(Camera camera, FrameBufferAPI target) throws IOException {
        FrameBufferAPI first = RenderContext.createFrameBuffer(WIDTH, HEIGHT), second = RenderContext.createFrameBuffer(WIDTH, HEIGHT);
        for (int i = 0; i < FRAMES; i++) {
            pass(first, () -> TestScenes.cubes(camera));
            pass(second, () -> TestScenes.outline(camera));
            pass(target, () -> {
                for (int tile = 0; tile < 300; tile++) {
                    int x = tile % 20, y = tile / 20;
                    TestScenes.image((x + y) % 2 == 0 ? first.getTextureID() : second.getTextureID(),
                        x / 20.0f, y / 15.0f, (x + 1) / 20.0f, (y + 1) / 15.0f);
                }
            });
            present();
        }
        write("shown", target);
        first.cleanup();
        second.cleanup();
    }

    /**
     * An image shown before anything was drawn into it: see-through black on Vulkan, undefined on
     * OpenGL. It is made in the middle of a pass, right after another is freed, and so gets that
     * one's handle; the first one must be on the left, and the new one on the right.
     */
    private static void fresh() throws IOException {
        FrameBufferAPI target = RenderContext.createFrameBuffer(64, 64);
        for (int i = 0; i < FRAMES; i++) {
            FrameBufferAPI used = RenderContext.createFrameBuffer(64, 64);
            FrameBufferAPI[] empty = new FrameBufferAPI[1];
            pass(used, () -> {});
            pass(target, () -> {
                TestScenes.image(used.getTextureID(), 0, 0, 0.5f, 1);
                used.cleanup();
                empty[0] = RenderContext.createFrameBuffer(64, 64);
                TestScenes.image(empty[0].getTextureID(), 0.5f, 0, 1, 1);
            });
            present();
            empty[0].cleanup();
        }
        write("fresh", target);
        if (device instanceof VulkanDevice) {
            ByteBuffer pixels = pixels(target);
            for (int pixel = 0; pixel < 64 * 64; pixel++) {
                boolean blank = pixels.getInt(pixel * 4) == 0, right = pixel % 64 >= 32;
                if (blank != right) throw new IllegalStateException("Pixel " + pixel % 64 + ", " + pixel / 64 + " shows the wrong image.");
            }
        }
        target.cleanup();
    }

    static void save(String name, FrameBufferAPI target, Runnable scene) throws IOException {
        for (int i = 0; i < FRAMES; i++) frame(target, scene);
        write(name, target);
    }

    static void frame(FrameBufferAPI target, Runnable scene) {
        pass(target, scene);
        present();
    }

    static void pass(FrameBufferAPI target, Runnable scene) {
        device.beginPass(target, TestScenes.BACKGROUND);
        scene.run();
        device.endPass();
    }

    static void present() {
        device.beginWindowPass(new Vector4f(0, 0, 0, 1));
        device.endPass();
        device.present();
        glfwPollEvents();
    }

    static void write(String name, FrameBufferAPI target) throws IOException {
        int width = target.getWidth(), height = target.getHeight();
        ByteBuffer pixels = pixels(target);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int at = (y * width + x) * 4;
                int argb = (pixels.get(at + 3) & 0xFF) << 24 | (pixels.get(at) & 0xFF) << 16
                         | (pixels.get(at + 1) & 0xFF) << 8  | (pixels.get(at + 2) & 0xFF);
                image.setRGB(x, height - 1 - y, argb);   // the bottom row comes first
            }
        }
        ImageIO.write(image, "png", new File(directory, name + ".png"));
    }

    /** @return its pixels, red first, the bottom row first */
    static ByteBuffer pixels(FrameBufferAPI target) {
        if (device instanceof VulkanDevice vulkan) return VulkanPixels.read(vulkan, target);
        ByteBuffer pixels = BufferUtils.createByteBuffer(target.getWidth() * target.getHeight() * 4);
        glBindTexture(GL_TEXTURE_2D, target.getTextureID());
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        return pixels;
    }
}
