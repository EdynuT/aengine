package com.aengine.graphics.opengl;

import com.aengine.graphics.CullMode;
import com.aengine.graphics.FrameBufferAPI;
import com.aengine.graphics.GraphicsDevice;
import com.aengine.graphics.PipelineDescription;
import com.aengine.utils.Logger;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glActiveTexture;
import static org.lwjgl.opengl.GL20.GL_MAX_TEXTURE_IMAGE_UNITS;
import static org.lwjgl.opengl.GL30.*;

/**
 * The OpenGL {@link GraphicsDevice}: a 3.3 core context on the window, made current on the
 * thread that attaches it, which from then on is the GL thread.
 */
public final class OpenGLDevice implements GraphicsDevice {

    private long window;

    /** The pipeline whose state is set, or {@code null} when the next bind must set it. */
    private OpenGLPipeline bound;

    private boolean inPass;
    /** The height of what the pass draws into, needed to flip the scissor into GL's coordinates. */
    private int targetHeight;
    /** Where GLFW writes the window's size; kept so a frame allocates nothing. */
    private final int[] windowWidth = new int[1], windowHeight = new int[1];

    /** What {@link OpenGLPipeline#push} writes: OpenGL has no push constants, so a buffer. */
    private OpenGLDrawData drawData;

    /** Creates the device; nothing happens on the GPU until {@link #attach}. */
    public OpenGLDevice() {}

    @Override
    public void prepareWindow() {
        glfwWindowHint(GLFW_CLIENT_API,            GLFW_OPENGL_API);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,        GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
    }

    @Override
    public void attach(long windowHandle) {
        window = windowHandle;
        glfwMakeContextCurrent(windowHandle);
        // V-sync: 0 = no limit, 1 = the monitor's refresh rate.
        glfwSwapInterval(1);
        Logger.info(Logger.System.RENDERER, "Binding LWJGL OpenGL capabilities to current hardware thread...");
        GL.createCapabilities();

        // How depth and blending work, when a pipeline turns them on.
        glDepthFunc(GL_LESS);
        // Alpha adds up instead of mixing, so what is opaque stays so under something see-through.
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);

        drawData = new OpenGLDrawData();
    }

    @Override
    public void detach() {}   // the context, and all in it, goes with the window

    @Override
    public void present() { glfwSwapBuffers(window); }

    @Override
    public void beginPass(FrameBufferAPI target, Vector4f clearColor) {
        begin(((OpenGLFrameBuffer) target).id(), target.getWidth(), target.getHeight(), clearColor);
    }

    @Override
    public void beginWindowPass(Vector4f clearColor) {
        glfwGetFramebufferSize(window, windowWidth, windowHeight);
        begin(0, windowWidth[0], windowHeight[0], clearColor);
    }

    private void begin(int framebuffer, int width, int height, Vector4f clearColor) {
        if (inPass) throw new IllegalStateException("A pass was started before the last one ended.");
        inPass = true;
        bound = null;
        targetHeight = height;

        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, width, height);
        glDisable(GL_SCISSOR_TEST);   // it would limit the clear too
        glClearColor(clearColor.x, clearColor.y, clearColor.z, clearColor.w);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
    }

    @Override
    public void endPass() {
        if (!inPass) throw new IllegalStateException("There is no pass to end.");
        inPass = false;
    }

    @Override
    public void setScissor(int x, int y, int width, int height) {
        // GL measures from the bottom-left; the interface hands us top-left coordinates.
        glScissor(x, targetHeight - (y + height), Math.max(0, width), Math.max(0, height));
    }

    @Override
    public void bindTexture(int slot, int textureHandle) {
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(GL_TEXTURE_2D, textureHandle);
    }

    /**
     * Sets the global switches as a pipeline describes them and makes its program current. Does
     * nothing if it is bound already, which holds because only this method and the start
     * of a pass touch those switches.
     *
     * @param pipeline the pipeline of the next draws
     * @throws IllegalStateException outside a pass
     */
    void bind(OpenGLPipeline pipeline) {
        if (!inPass) throw new IllegalStateException("A pipeline is bound inside a pass: begin one first.");
        if (pipeline == bound) return;
        bound = pipeline;

        PipelineDescription state = pipeline.description;
        set(GL_DEPTH_TEST,   state.depth());
        set(GL_BLEND,        state.blend());
        set(GL_SCISSOR_TEST, state.scissor());
        set(GL_CULL_FACE,    state.cull() != CullMode.NONE);
        if (state.cull() != CullMode.NONE) glCullFace(state.cull() == CullMode.BACK ? GL_BACK : GL_FRONT);
        pipeline.shader.use();
    }

    /** @return the buffer behind the shaders' {@code Draw} block */
    OpenGLDrawData drawData() { return drawData; }

    private static void set(int capability, boolean enabled) {
        if (enabled) glEnable(capability);
        else         glDisable(capability);
    }

    @Override public String vendor()     { return glGetString(GL_VENDOR); }
    @Override public String renderer()   { return glGetString(GL_RENDERER); }
    @Override public String apiVersion() { return "OpenGL " + glGetString(GL_VERSION); }

    @Override public int maxTextureSlots()     { return glGetInteger(GL_MAX_TEXTURE_IMAGE_UNITS); }
    @Override public int maxTextureSize()      { return glGetInteger(GL_MAX_TEXTURE_SIZE); }
    @Override public int maxRenderTargetSize() { return glGetInteger(GL_MAX_RENDERBUFFER_SIZE); }
}
