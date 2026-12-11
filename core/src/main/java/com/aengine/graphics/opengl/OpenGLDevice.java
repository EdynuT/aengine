package com.aengine.graphics.opengl;

import com.aengine.graphics.CullMode;
import com.aengine.graphics.GraphicsDevice;
import com.aengine.utils.Logger;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL20.GL_MAX_TEXTURE_IMAGE_UNITS;
import static org.lwjgl.opengl.GL30.GL_MAX_RENDERBUFFER_SIZE;

/**
 * The OpenGL {@link GraphicsDevice}: a 3.3 core context on the window, made current on the
 * thread that attaches it, which from then on is the GL thread.
 */
public final class OpenGLDevice implements GraphicsDevice {

    private long window;
    private CullMode cullMode = CullMode.NONE;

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

        glClearColor(0.1f, 0.1f, 0.1f, 1.0f);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LESS);
    }

    @Override
    public void present() { glfwSwapBuffers(window); }

    @Override
    public void setClearColor(float r, float g, float b, float a) { glClearColor(r, g, b, a); }

    @Override
    public void clear() { glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT); }

    @Override
    public void setViewport(int x, int y, int width, int height) { glViewport(x, y, width, height); }

    @Override
    public void setDepthTest(boolean enabled) {
        if (enabled) glEnable(GL_DEPTH_TEST);
        else         glDisable(GL_DEPTH_TEST);
    }

    @Override
    public void setCullMode(CullMode mode) {
        if (mode == cullMode) return;
        cullMode = mode;
        switch (mode) {
            case NONE  -> glDisable(GL_CULL_FACE);
            case BACK  -> { glEnable(GL_CULL_FACE); glCullFace(GL_BACK); }
            case FRONT -> { glEnable(GL_CULL_FACE); glCullFace(GL_FRONT); }
        }
    }

    @Override public String vendor()     { return glGetString(GL_VENDOR); }
    @Override public String renderer()   { return glGetString(GL_RENDERER); }
    @Override public String apiVersion() { return glGetString(GL_VERSION); }

    @Override public int maxTextureSlots()     { return glGetInteger(GL_MAX_TEXTURE_IMAGE_UNITS); }
    @Override public int maxTextureSize()      { return glGetInteger(GL_MAX_TEXTURE_SIZE); }
    @Override public int maxRenderTargetSize() { return glGetInteger(GL_MAX_RENDERBUFFER_SIZE); }
}
