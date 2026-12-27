package com.aengine.graphics.vulkan;

import com.aengine.graphics.FrameBufferAPI;
import com.aengine.graphics.GraphicsDevice;
import com.aengine.graphics.vulkan.VulkanSwapchain.Size;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkClearValue;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRenderPassBeginInfo;

import java.nio.LongBuffer;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.glfw.GLFWVulkan.glfwCreateWindowSurface;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.vkDestroySurfaceKHR;
import static org.lwjgl.vulkan.VK10.*;

/**
 * The Vulkan {@link GraphicsDevice}, on what Vulkan 1.0 has. The design is in
 * {@code docs/VULKAN_BACKEND.md}; so far it opens and clears the window.
 */
public final class VulkanDevice implements GraphicsDevice {

    /** Pause between frames while the window takes none, as there is no v-sync to wait for then. */
    private static final int IDLE_MILLIS = 10;

    private final VulkanInstance instance;
    private final VulkanGpu gpu;

    private long window;
    private long surface;
    private VulkanSwapchain swapchain;
    private VulkanFrames frames;

    /** Where this frame's commands go; {@code null} until its first pass. */
    private VkCommandBuffer commands;
    /** The window's image drawn into this frame, or -1 when it has none. */
    private int image = -1;
    private boolean inPass, windowDrawn;

    private final int[] windowWidth = new int[1], windowHeight = new int[1];

    /**
     * Connects to Vulkan and chooses a GPU. GLFW must be initialised; the window is not needed
     * yet, so another backend can still be used if this fails.
     *
     * @throws VulkanUnavailable if this machine cannot draw into a window with Vulkan
     */
    public VulkanDevice() throws VulkanUnavailable {
        instance = new VulkanInstance();
        try {
            gpu = new VulkanGpu(instance);
        } catch (VulkanUnavailable | RuntimeException e) {
            instance.cleanup();
            throw e;
        }
    }

    @Override
    public void prepareWindow() {
        glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API);   // or GLFW would make an OpenGL context for it
    }

    @Override
    public void attach(long windowHandle) {
        window = windowHandle;
        try (MemoryStack stack = stackPush()) {
            LongBuffer created = stack.mallocLong(1);
            Vk.check(glfwCreateWindowSurface(instance.handle(), window, null, created), "attaching to the window");
            surface = created.get(0);
        }
        swapchain = new VulkanSwapchain(gpu, surface);
        frames = new VulkanFrames(gpu);
    }

    @Override
    public void detach() {
        vkDeviceWaitIdle(gpu.device());
        if (frames != null)            frames.cleanup();
        if (swapchain != null)         swapchain.cleanup();
        if (surface != VK_NULL_HANDLE) vkDestroySurfaceKHR(instance.handle(), surface, null);
        gpu.cleanup();
        instance.cleanup();
    }

    @Override
    public void beginPass(FrameBufferAPI target, Vector4f clearColor) { throw notYet("draw into an image", 2); }

    @Override
    public void beginWindowPass(Vector4f clearColor) {
        if (inPass) throw new IllegalStateException("A pass was started before the last one ended.");
        if (windowDrawn) throw new IllegalStateException("The window was already drawn this frame: present it first.");
        inPass = true;
        windowDrawn = true;
        if (commands == null) commands = frames.begin();

        glfwGetFramebufferSize(window, windowWidth, windowHeight);
        boolean visible = swapchain.fit(new Size(windowWidth[0], windowHeight[0]));
        image = visible ? frames.acquire(swapchain) : -1;
        if (image < 0) return;   // nothing to draw into: the pass goes on, and leaves no commands

        try (MemoryStack stack = stackPush()) {
            VkClearValue.Buffer clear = VkClearValue.calloc(1, stack);
            clear.get(0).color().float32(0, clearColor.x).float32(1, clearColor.y).float32(2, clearColor.z).float32(3, clearColor.w);
            VkRenderPassBeginInfo info = VkRenderPassBeginInfo.calloc(stack).sType$Default()
                .renderPass(swapchain.renderPass())
                .framebuffer(swapchain.framebuffer(image))
                .renderArea(area -> area.extent().set(swapchain.size().width(), swapchain.size().height()))
                .pClearValues(clear);
            vkCmdBeginRenderPass(commands, info, VK_SUBPASS_CONTENTS_INLINE);
        }
    }

    @Override
    public void endPass() {
        if (!inPass) throw new IllegalStateException("There is no pass to end.");
        inPass = false;
        if (image >= 0) vkCmdEndRenderPass(commands);
    }

    @Override
    public void present() {
        if (commands != null) frames.submit(swapchain, image);
        boolean shown = image >= 0;
        commands = null;
        windowDrawn = false;
        image = -1;
        if (!shown) pause();
    }

    private static void pause() {
        try {
            Thread.sleep(IDLE_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void setScissor(int x, int y, int width, int height) { throw notYet("clip to a rectangle", 3); }

    @Override
    public void bindTexture(int slot, int textureHandle) { throw notYet("draw with textures", 3); }

    private static UnsupportedOperationException notYet(String what, int step) {
        return new UnsupportedOperationException("The Vulkan backend cannot " + what + " yet: it comes in step "
            + step + " of docs/VULKAN_BACKEND.md.");
    }

    /** @return whether the validation layer is checking every call */
    public boolean validated() { return instance.validated(); }

    /** @return how many warnings and errors the validation layer has given; after {@link #detach} too */
    public int problems() { return instance.problems(); }

    @Override public String vendor()              { return gpu.vendor(); }
    @Override public String renderer()            { return gpu.name(); }
    @Override public String apiVersion()          { return gpu.version(); }
    @Override public int    maxTextureSlots()     { return gpu.maxTextureSlots(); }
    @Override public int    maxTextureSize()      { return gpu.maxTextureSize(); }
    @Override public int    maxRenderTargetSize() { return gpu.maxRenderTargetSize(); }
}
