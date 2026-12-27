package com.aengine.graphics.vulkan;

/**
 * The rectangle that drawing is limited to, as Vulkan takes it: inside the target, and measured from
 * the first row in memory.
 *
 * @param x      left edge in pixels
 * @param y      the first row
 * @param width  in pixels; 0 draws nothing
 * @param height the same
 */
record Scissor(int x, int y, int width, int height) {

    /**
     * Converts the engine's rectangle, which may leave the target and is measured from its top. The
     * window's first row is its top one; an image's is its bottom one, as in OpenGL.
     *
     * @param width        negative is taken as 0
     * @param height       the same
     * @param targetWidth  the size drawn into, in pixels
     * @param targetHeight the same
     * @param kind         what is drawn into
     */
    static Scissor of(int x, int y, int width, int height, int targetWidth, int targetHeight, PassKind kind) {
        int left = inside(x, targetWidth),  right  = inside((long) x + Math.max(0, width), targetWidth);
        int top  = inside(y, targetHeight), bottom = inside((long) y + Math.max(0, height), targetHeight);
        int first = kind == PassKind.IMAGE ? targetHeight - bottom : top;
        return new Scissor(left, first, right - left, bottom - top);
    }

    private static int inside(long edge, int size) { return (int) Math.clamp(edge, 0, size); }
}
