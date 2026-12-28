package com.aengine.editor.handles;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** The mathematics of what the editor draws over the scene. For the thread that draws alone. */
public final class HandleMath {

    /** A line is cut this far past the edges of the view, where its end is not seen. */
    private static final float SIDE = 1.05f;

    private static final Vector4f FROM = new Vector4f(), TO = new Vector4f();

    private HandleMath() {}

    /**
     * Where a line of the world is seen. What of it is behind the camera or beside the view is cut
     * away before the division by W, which would put it on the other side.
     *
     * @param viewProjection the camera's
     * @param from           where the line begins, in the world
     * @param to             where it ends
     * @param dest           filled with the X and Y where it begins (x, y) and ends (z, w), from -1
     *                       at the view's left and bottom to 1 at its right and top
     * @return whether any of it is seen; if not, {@code dest} says nothing
     */
    public static boolean segment(Matrix4f viewProjection, Vector3f from, Vector3f to, Vector4f dest) {
        viewProjection.transform(FROM.set(from, 1.0f));
        viewProjection.transform(TO.set(to, 1.0f));
        float start = 0.0f, end = 1.0f;
        for (int plane = 0; plane < 5; plane++) {
            float a = inside(FROM, plane), b = inside(TO, plane);
            if (a < 0.0f && b < 0.0f) return false;
            if (a < 0.0f)      start = Math.max(start, a / (a - b));
            else if (b < 0.0f) end   = Math.min(end,   a / (a - b));
        }
        if (start > end) return false;
        float w0 = at(FROM.w, TO.w, start), w1 = at(FROM.w, TO.w, end);
        if (w0 < 1e-6f || w1 < 1e-6f) return false;
        dest.set(at(FROM.x, TO.x, start) / w0, at(FROM.y, TO.y, start) / w0, at(FROM.x, TO.x, end) / w1, at(FROM.y, TO.y, end) / w1);
        return true;
    }

    /** How far inside a side of what is seen a point is: the near one, left, right, bottom and top. */
    private static float inside(Vector4f clip, int plane) {
        return switch (plane) {
            case 0  -> clip.z + clip.w;
            case 1  -> clip.w * SIDE + clip.x;
            case 2  -> clip.w * SIDE - clip.x;
            case 3  -> clip.w * SIDE + clip.y;
            default -> clip.w * SIDE - clip.y;
        };
    }

    private static float at(float from, float to, float t) { return from + (to - from) * t; }
}
