package com.aengine.graphics.vulkan;

import com.aengine.graphics.DynamicMeshAPI;
import com.aengine.graphics.FrameBufferAPI;
import com.aengine.graphics.GraphicsDevice;
import com.aengine.graphics.MeshAPI;
import com.aengine.graphics.PipelineAPI;
import com.aengine.graphics.PipelineDescription;
import com.aengine.graphics.ShaderAPI;
import com.aengine.graphics.TextureAPI;
import com.aengine.graphics.TextureFormat;
import com.aengine.graphics.UniformBlock;
import com.aengine.graphics.UniformBufferAPI;
import com.aengine.graphics.VertexAttribute;
import com.aengine.graphics.vulkan.TextureTable.Texture;
import com.aengine.graphics.vulkan.VulkanSwapchain.Size;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkClearValue;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRenderPassBeginInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.glfw.GLFWVulkan.glfwCreateWindowSurface;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.vkDestroySurfaceKHR;
import static org.lwjgl.vulkan.VK10.*;

/**
 * The Vulkan {@link GraphicsDevice}, on what Vulkan 1.0 has. The design is in
 * {@code docs/VULKAN_BACKEND.md}.
 *
 * <p>It owns the parts the others are made of, and makes the engine's objects: shaders, pipelines,
 * meshes, textures and frame buffers.</p>
 */
public final class VulkanDevice implements GraphicsDevice {

    /** Pause between frames while the window takes none, as there is no v-sync to wait for then. */
    private static final int IDLE_MILLIS = 10;

    private final VulkanInstance instance;
    private final VulkanGpu gpu;

    private long window;
    private long surface;
    private VulkanSwapchain swapchain;
    private VulkanMemory memory;
    private VulkanFrames frames;
    private VulkanDescriptors descriptors;
    private VulkanDraws draws;
    private final TextureTable textures = new TextureTable();
    private long imagePass;

    /** One white pixel, for what has no image yet, or none; made when first needed. */
    private SampledImage whiteImage;
    private Texture white;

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
        memory = new VulkanMemory(instance, gpu);
        frames = new VulkanFrames(gpu, memory);
        descriptors = new VulkanDescriptors(gpu, frames);
        draws = new VulkanDraws(this);
        imagePass = VulkanFrameBuffer.createRenderPass(gpu);
    }

    @Override
    public void detach() {
        vkDeviceWaitIdle(gpu.device());
        VulkanShader.releaseCompiler();
        if (frames != null) {   // attached: frames first, as they destroy what was retired
            if (whiteImage != null) whiteImage.cleanup();
            frames.cleanup();
            draws.cleanup();
            descriptors.cleanup();
            vkDestroyRenderPass(gpu.device(), imagePass, null);
            memory.cleanup();
        }
        if (swapchain != null)         swapchain.cleanup();
        if (surface != VK_NULL_HANDLE) vkDestroySurfaceKHR(instance.handle(), surface, null);
        gpu.cleanup();
        instance.cleanup();
    }

    @Override
    public void beginPass(FrameBufferAPI target, Vector4f clearColor) {
        startPass();
        VulkanFrameBuffer into = (VulkanFrameBuffer) target;
        VkCommandBuffer commands = frames.commands();
        begin(commands, imagePass, into.framebuffer(), into.getWidth(), into.getHeight(), clearColor);
        draws.passStarted(PassKind.IMAGE, commands, into.getWidth(), into.getHeight());
    }

    @Override
    public void beginWindowPass(Vector4f clearColor) {
        if (windowDrawn) throw new IllegalStateException("The window was already drawn this frame: present it first.");
        startPass();
        windowDrawn = true;
        VkCommandBuffer commands = frames.commands();

        glfwGetFramebufferSize(window, windowWidth, windowHeight);
        boolean visible = swapchain.fit(new Size(windowWidth[0], windowHeight[0]));
        image = visible ? frames.acquire(swapchain) : -1;
        if (image < 0) {   // nothing to draw into: the pass goes on, and leaves no commands
            draws.passStarted(PassKind.WINDOW, null, 0, 0);
            return;
        }
        Size size = swapchain.size();
        begin(commands, swapchain.renderPass(), swapchain.framebuffer(image), size.width(), size.height(), clearColor);
        draws.passStarted(PassKind.WINDOW, commands, size.width(), size.height());
    }

    private void startPass() {
        if (inPass) throw new IllegalStateException("A pass was started before the last one ended.");
        inPass = true;
    }

    private static void begin(VkCommandBuffer commands, long renderPass, long framebuffer, int width, int height, Vector4f clearColor) {

        try (MemoryStack stack = stackPush()) {
            VkClearValue.Buffer clear = VkClearValue.calloc(2, stack);
            clear.get(0).color().float32(0, clearColor.x).float32(1, clearColor.y).float32(2, clearColor.z).float32(3, clearColor.w);
            clear.get(1).depthStencil().depth(1.0f);   // the farthest; ignored by the window, which has no depth
            VkRenderPassBeginInfo info = VkRenderPassBeginInfo.calloc(stack).sType$Default()
                .renderPass(renderPass)
                .framebuffer(framebuffer)
                .renderArea(area -> area.extent().set(width, height))
                .pClearValues(clear);
            vkCmdBeginRenderPass(commands, info, VK_SUBPASS_CONTENTS_INLINE);
        }
    }

    @Override
    public void endPass() {
        if (!inPass) throw new IllegalStateException("There is no pass to end.");
        inPass = false;
        if (draws.recording()) vkCmdEndRenderPass(frames.commands());
        draws.passEnded();
    }

    @Override
    public void present() {
        if (frames.started()) frames.submit(swapchain, image);
        boolean shown = image >= 0;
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
    public void setScissor(int x, int y, int width, int height) { draws.scissor(x, y, width, height); }

    @Override
    public void bindTexture(int slot, int textureHandle) { draws.texture(slot, textureHandle); }

    // --- The engine's objects, made for RenderContext ---

    public ShaderAPI createShader(String vertexSource, String fragmentSource) { return new VulkanShader(this, vertexSource, fragmentSource); }

    public PipelineAPI createPipeline(PipelineDescription description) { return new VulkanPipeline(this, description); }

    public MeshAPI createMesh(float[] vertices, int[] indices, VertexAttribute[] layout) { return new VulkanMesh(this, vertices, indices, layout); }

    public DynamicMeshAPI createDynamicMesh(int maxVertexWords, int maxIndices) { return new VulkanDynamicMesh(this, maxVertexWords, maxIndices); }

    public DynamicMeshAPI createDynamicMesh(int maxVertexWords, int[] indices) { return new VulkanDynamicMesh(this, maxVertexWords, indices); }

    public UniformBufferAPI createUniformBuffer(UniformBlock block) { return new VulkanUniformBuffer(this, block); }

    public FrameBufferAPI createFrameBuffer(int width, int height) { return new VulkanFrameBuffer(this, width, height); }

    public TextureAPI createTexture(String virtualPath) { return new VulkanFileTexture(this, virtualPath); }

    public TextureAPI createTexture(int width, int height, TextureFormat format, ByteBuffer pixels) {
        return new VulkanMemoryTexture(this, width, height, format, pixels);
    }

    // --- What those objects are made with ---

    VulkanGpu         gpu()         { return gpu; }
    VulkanMemory      memory()      { return memory; }
    VulkanFrames      frames()      { return frames; }
    VulkanDescriptors descriptors() { return descriptors; }
    VulkanDraws       draws()       { return draws; }
    TextureTable      textures()    { return textures; }

    /** @return one white pixel */
    Texture white() {
        if (white == null) {
            try (MemoryStack stack = stackPush()) {
                ByteBuffer pixel = stack.malloc(TextureFormat.RGBA8.bytesPerPixel);
                MemoryUtil.memSet(pixel, 0xFF);
                whiteImage = new SampledImage(this, 1, 1, TextureFormat.RGBA8, false, pixel);
            }
            white = new Texture(whiteImage.view(), descriptors.pixelated());
        }
        return white;
    }

    /** @return the render pass that pipelines of a kind are made for */
    long renderPass(PassKind kind)  { return kind == PassKind.IMAGE ? imagePass : swapchain.renderPass(); }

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
