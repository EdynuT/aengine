package com.aengine.graphics;

import com.aengine.utils.Logger;

/**
 * The graphics backends {@link RenderContext} can create objects for. Only
 * {@link #OPENGL} is complete; the factories throw for what the others lack.
 */
public enum GraphicsAPI {
    /** OpenGL 3.3 core, through LWJGL. The only working backend. */
    OPENGL,
    /** Vulkan 1.0 and later, through LWJGL. Being written: it opens a window and draws nothing in it yet. */
    VULKAN,
    /** Reserved; not implemented. */
    DIRECTX12;

    /**
     * Reads the backend a program was asked to use, as {@code -Daengine.api=vulkan} gives it.
     *
     * @param name the backend's name in any case, or {@code null} when none was asked for
     * @return the backend; {@link #OPENGL} when none was asked for, or, with a warning, when the
     *         name is not of one that can be chosen
     */
    static GraphicsAPI named(String name) {
        if (name == null || name.isBlank()) return OPENGL;
        if (name.strip().equalsIgnoreCase("opengl")) return OPENGL;
        if (name.strip().equalsIgnoreCase("vulkan")) return VULKAN;
        Logger.warn(Logger.System.RENDERER, "There is no graphics API \"%s\" to choose: it is opengl or vulkan."
            + " Using OpenGL.", name);
        return OPENGL;
    }
}
