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

    /**
     * What a shader needs to read an image.
     *
     * @param view    the image's view, which it is read through
     * @param sampler how it is read between pixels and outside its edges
     */
    record Texture(long view, long sampler) {}

    private final List<Texture> all = new ArrayList<>();
    private final ArrayDeque<Integer> free = new ArrayDeque<>();

    TextureTable() { all.add(null); }   // place 0 stays unused

    /**
     * Gives an image a handle.
     *
     * @return its handle; one that was removed may be given again
     */
    int add(Texture texture) {
        if (free.isEmpty()) {
            all.add(texture);
            return all.size() - 1;
        }
        int handle = free.pop();
        all.set(handle, texture);
        return handle;
    }

    /**
     * Finds the image a handle was given to.
     *
     * @throws IllegalArgumentException if it was given to none, or removed since
     */
    Texture get(int handle) {
        if (handle <= 0 || handle >= all.size() || all.get(handle) == null) {
            throw new IllegalArgumentException("There is no texture " + handle + ": it was never made, or was freed.");
        }
        return all.get(handle);
    }

    /**
     * Puts another image behind a handle, which stays the same for whoever has it.
     *
     * @throws IllegalArgumentException if it is not in use
     */
    void replace(int handle, Texture texture) {
        get(handle);
        all.set(handle, texture);
    }

    /**
     * Takes a handle back. The image is not destroyed.
     *
     * @throws IllegalArgumentException if it is not in use
     */
    void remove(int handle) {
        get(handle);
        all.set(handle, null);
        free.push(handle);
    }
}
