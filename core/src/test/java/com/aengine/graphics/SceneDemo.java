package com.aengine.graphics;

import com.aengine.core.Window;
import com.aengine.graphics.vulkan.VulkanDevice;
import org.joml.Vector4f;

import static org.lwjgl.glfw.GLFW.glfwGetFramebufferSize;
import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;

/**
 * Draws the test scenes as the engine draws a game: into an image, which is then shown in the
 * window. {@code ./gradlew :core:sceneDemo} runs it on Vulkan, {@code -Papi=opengl} on OpenGL.
 */
public final class SceneDemo {

    /** Width and height the window goes through, one every {@link #RESIZE_EVERY} frames. */
    private static final int[][] SIZES = { {900, 500}, {640, 700}, {1280, 720}, {320, 240} };
    private static final int RESIZE_EVERY = 60;
    private static final float DEGREES_A_SECOND = 20;

    private SceneDemo() {}

    public static void main(String[] args) {
        int frames = Integer.getInteger("frames", 0);   // 0: until the window is closed
        Window window = new Window("AEngine on " + RenderContext.getAPI());
        window.init();
        GraphicsDevice device = RenderContext.device();
        TestScenes.init();

        int[] width = new int[1], height = new int[1];
        glfwGetFramebufferSize(window.getHandle(), width, height);
        FrameBufferAPI scene = RenderContext.createFrameBuffer(Math.max(1, width[0]), Math.max(1, height[0]));
        Vector4f black = new Vector4f(0, 0, 0, 1);
        int drawn = 0;
        long start = System.nanoTime();
        while (!window.shouldClose() && (frames == 0 || drawn < frames)) {
            glfwPollEvents();
            glfwGetFramebufferSize(window.getHandle(), width, height);
            if (width[0] > 0 && height[0] > 0) scene.resize(width[0], height[0]);   // 0 while minimised

            float angle = (float) ((System.nanoTime() - start) / 1e9 * DEGREES_A_SECOND);
            Camera camera = TestScenes.camera(angle, scene.getWidth(), scene.getHeight());
            device.beginPass(scene, TestScenes.BACKGROUND);
            TestScenes.cubes(camera);
            TestScenes.outline(camera);
            TestScenes.grid(camera);
            device.endPass();

            device.beginWindowPass(black);
            TestScenes.image(scene.getTextureID(), 0, 0, 1, 1);
            device.endPass();
            window.swapBuffers();
            drawn++;
            if (frames > 0 && drawn % RESIZE_EVERY == 0) {
                int[] size = SIZES[drawn / RESIZE_EVERY % SIZES.length];
                glfwSetWindowSize(window.getHandle(), size[0], size[1]);
            }
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        String gpu = device.renderer(), version = device.apiVersion();
        scene.cleanup();
        TestScenes.cleanup();
        window.cleanup();

        System.out.printf("%s on %s: %d frames in %.1f s.%n", version, gpu, drawn, seconds);
        if (device instanceof VulkanDevice vulkan) {
            System.out.println(vulkan.validated() ? "Validation messages: " + vulkan.problems()
                : "The validation layer is not installed, so nothing was checked.");
            if (!vulkan.validated() || vulkan.problems() > 0) System.exit(1);
        }
    }
}
