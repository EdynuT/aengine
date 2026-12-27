package com.aengine.graphics.vulkan;

import com.aengine.core.Window;
import com.aengine.graphics.GraphicsDevice;
import com.aengine.graphics.RenderContext;
import org.joml.Vector4f;

import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;

/**
 * Opens a window whose colour changes slowly, to try the Vulkan backend by hand:
 * {@code ./gradlew :core:vulkanWindow}. With {@code -Pframes=600} it resizes itself, closes
 * after that many frames, and fails if the validation layer had anything to say.
 */
public final class VulkanWindowDemo {

    /** Width and height the window goes through, one every {@link #RESIZE_EVERY} frames. */
    private static final int[][] SIZES = { {900, 500}, {640, 700}, {1280, 720}, {320, 240} };
    private static final int RESIZE_EVERY = 60;

    private VulkanWindowDemo() {}

    public static void main(String[] args) {
        int frames = Integer.getInteger("frames", 0);   // 0: until the window is closed
        Window window = new Window("AEngine on Vulkan");
        window.init();
        GraphicsDevice device = RenderContext.device();

        Vector4f color = new Vector4f(0, 0, 0, 1);
        int drawn = 0;
        long start = System.nanoTime();
        while (!window.shouldClose() && (frames == 0 || drawn < frames)) {
            glfwPollEvents();
            double seconds = (System.nanoTime() - start) / 1e9;
            color.set(0.35 + 0.25 * Math.sin(seconds), 0.35 + 0.25 * Math.sin(seconds + 2), 0.35 + 0.25 * Math.sin(seconds + 4), 1);
            device.beginWindowPass(color);
            device.endPass();
            device.present();
            drawn++;
            if (frames > 0 && drawn % RESIZE_EVERY == 0) {
                int[] size = SIZES[drawn / RESIZE_EVERY % SIZES.length];
                glfwSetWindowSize(window.getHandle(), size[0], size[1]);
            }
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        String gpu = device.renderer(), version = device.apiVersion();
        window.cleanup();

        System.out.printf("%s on %s: %d frames in %.1f s.%n", version, gpu, drawn, seconds);
        if (device instanceof VulkanDevice vulkan) {
            System.out.println(vulkan.validated() ? "Validation messages: " + vulkan.problems()
                : "The validation layer is not installed, so nothing was checked.");
            if (!vulkan.validated() || vulkan.problems() > 0) System.exit(1);
        }
    }
}
