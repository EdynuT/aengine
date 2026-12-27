package com.aengine.graphics.vulkan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Gives textures the {@code int} handles the engine passes them by. OpenGL names its objects with
 * small numbers; Vulkan's are 64 bits wide, so here a handle is a place in this table. 0 is never
 * one: it means "no texture".
 */
final class TextureTable {

    private static final long FREE = 0;   // no view is 0 in Vulkan either

    private final List<Long> views = new ArrayList<>(List.of(FREE));   // place 0 stays unused
    private final ArrayDeque<Integer> free = new ArrayDeque<>();

    /**
     * Gives an image a handle.
     *
     * @param view the image's view, which shaders read it through
     * @return its handle; one that was removed may be given again
     */
    int add(long view) {
        if (free.isEmpty()) {
            views.add(view);
            return views.size() - 1;
        }
        int handle = free.pop();
        views.set(handle, view);
        return handle;
    }

    /**
     * Finds the image a handle was given to.
     *
     * @throws IllegalArgumentException if it was given to none, or removed since
     */
    long view(int handle) {
        if (handle <= 0 || handle >= views.size() || views.get(handle) == FREE) {
            throw new IllegalArgumentException("There is no texture " + handle + ": it was never made, or was freed.");
        }
        return views.get(handle);
    }

    /**
     * Takes a handle back. The view is not destroyed.
     *
     * @throws IllegalArgumentException if it is not in use
     */
    void remove(int handle) {
        view(handle);
        views.set(handle, FREE);
        free.push(handle);
    }
}
