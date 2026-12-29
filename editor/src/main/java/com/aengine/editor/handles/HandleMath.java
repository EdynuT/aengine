package com.aengine.editor.handles;

import org.joml.Matrix3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** The mathematics of what the editor draws over the scene. For the thread that draws alone. */
public final class HandleMath {

    /** A line is cut this far past the edges of the view, where its end is not seen. */
    private static final float SIDE = 1.05f;

    /** The sine of 5 degrees: nearer to parallel than this, a pixel is too far along the axis. */
    private static final float EDGE_ON = 0.0871557f;

    /** The cosine of 89.99 degrees: tilted this near to upright, Y and Z turn about the same line. */
    private static final double UPRIGHT = 1.745e-4;

    /** The least a scale is, either side of 0. */
    private static final float FLAT = 0.001f;

    private static final Vector4f FROM = new Vector4f(), TO = new Vector4f();
    private static final Matrix3d PARENT = new Matrix3d(), TURNED = new Matrix3d();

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

    /** The most corners a face of four has once it is cut by the five sides of what is seen. */
    static final int MOST_CORNERS = 9;

    private static final Vector4f[] CUT = corners(), CUT_NEXT = corners();

    private static Vector4f[] corners() {
        Vector4f[] all = new Vector4f[MOST_CORNERS + 1];
        for (int i = 0; i < all.length; i++) all[i] = new Vector4f();
        return all;
    }

    /**
     * Where a flat face of the world is seen, cut as {@link #segment} cuts a line.
     *
     * @param corners its corners, in order around it
     * @param count   how many of them there are, 4 at most
     * @param dest    filled with the X and Y of each corner it has on the screen, from -1 to 1;
     *                room for {@link #MOST_CORNERS}
     * @return how many those are; 0 when none of it is seen
     */
    static int face(Matrix4f viewProjection, Vector3f[] corners, int count, float[] dest) {
        Vector4f[] now = CUT, next = CUT_NEXT;
        for (int i = 0; i < count; i++) viewProjection.transform(now[i].set(corners[i], 1.0f));
        for (int plane = 0; plane < 5 && count > 0; plane++) {
            int kept = 0;
            for (int i = 0; i < count; i++) {
                Vector4f a = now[i], b = now[(i + 1) % count];
                float in = inside(a, plane), then = inside(b, plane);
                if (in >= 0.0f && kept < MOST_CORNERS) next[kept++].set(a);
                if (in < 0.0f != then < 0.0f && kept < MOST_CORNERS) a.lerp(b, in / (in - then), next[kept++]);
            }
            Vector4f[] other = now;
            now = next;
            next = other;
            count = kept;
        }
        if (count < 3) return 0;
        for (int i = 0; i < count; i++) {
            float w = Math.max(now[i].w, 1e-6f);
            dest[i * 2] = now[i].x / w;
            dest[i * 2 + 1] = now[i].y / w;
        }
        return count;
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

    // =========================================================================
    // Where the pointer is on a handle
    // =========================================================================

    /**
     * How far along an axis a ray passes closest to it.
     *
     * @param axis one long
     * @return the way from the centre; NaN when the two are within 5 degrees of parallel, or when
     *         the closest is behind the ray, as past the point where the axis vanishes
     */
    public static float alongAxis(Vector3f rayOrigin, Vector3f rayDirection, Vector3f centre, Vector3f axis) {
        float x = centre.x - rayOrigin.x, y = centre.y - rayOrigin.y, z = centre.z - rayOrigin.z;
        float length = rayDirection.lengthSquared(), both = axis.dot(rayDirection);
        float apart = length - both * both;   // the squared sine between them, times the ray's length squared
        if (!(apart >= EDGE_ON * EDGE_ON * length) || length == 0.0f) return Float.NaN;
        float onAxis = axis.dot(x, y, z), onRay = rayDirection.dot(x, y, z);
        if (onRay - both * onAxis < 0.0f) return Float.NaN;
        return (both * onRay - length * onAxis) / apart;
    }

    /**
     * Where a ray meets a plane.
     *
     * @param centre a point of the plane
     * @param normal one long
     * @param dest   set to the place, if there is one
     * @return false when it does not meet it, or meets it within 5 degrees of edge-on
     */
    public static boolean onPlane(Vector3f rayOrigin, Vector3f rayDirection, Vector3f centre, Vector3f normal, Vector3f dest) {
        float towards = rayDirection.dot(normal);
        if (!(Math.abs(towards) >= EDGE_ON * rayDirection.length()) || towards == 0.0f) return false;
        float way = (centre.dot(normal) - rayOrigin.dot(normal)) / towards;
        if (way < 0.0f) return false;
        rayDirection.mul(way, dest).add(rayOrigin);
        return true;
    }

    /**
     * The turn from one point to another, seen from a centre.
     *
     * @param normal what it turns around, one long
     * @return degrees, from -180 to 180; 0 if either point is the centre
     */
    public static float turn(Vector3f centre, Vector3f normal, Vector3f from, Vector3f to) {
        float ax = from.x - centre.x, ay = from.y - centre.y, az = from.z - centre.z;
        float bx = to.x - centre.x, by = to.y - centre.y, bz = to.z - centre.z;
        float across = normal.dot(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx);
        float ahead = ax * bx + ay * by + az * bz - normal.dot(ax, ay, az) * normal.dot(bx, by, bz);
        return (float) Math.toDegrees(Math.atan2(across, ahead));
    }

    // =========================================================================
    // Steps and scale
    // =========================================================================

    /** The nearest multiple of a step; the value itself for a step of 0. */
    public static float snapped(float value, float step) {
        if (step <= 0.0f) return value;
        double steps = Math.floor((double) value / step + 0.5), inOne = Math.rint(1.0 / step);
        // A tenth is no exact float, and 13 of them would be 1.3000001: 13 divided by 10 is not.
        boolean divides = inOne >= 1.0 && Math.abs(inOne * step - 1.0) < 1e-6;
        return (float) (divides ? steps / inOne : steps * step) + 0.0f;   // + 0: no "-0.0"
    }

    /**
     * A scale after a drag. It passes through 0 and mirrors, but never rests there: nearer than
     * 0.001, or in the step of 0, it is that far, or one step, on the side it is on.
     *
     * @param start  the scale when the drag began; from 0, the factor less 1 is the scale, so that
     *               what was flat can be opened again
     * @param factor how many times that; see {@link #factor}
     * @param step   what it goes by, or 0
     */
    public static float scaled(float start, float factor, float step) {
        float scale = start == 0.0f ? factor - 1.0f : start * factor;
        float side = scale == 0.0f ? (start < 0.0f ? -1.0f : 1.0f) : Math.signum(scale);
        if (step > 0.0f) {
            float whole = snapped(scale, step);
            return whole == 0.0f ? side * step : whole;
        }
        return Math.abs(scale) < FLAT ? side * FLAT : scale;
    }

    /** How many times larger a drag along a handle makes things; all three are in the world's units. */
    public static float factor(float along, float alongAtPress, float handleLength) {
        return 1.0f + (along - alongAtPress) / handleLength;
    }

    // =========================================================================
    // Angles
    // =========================================================================

    /**
     * The angles of an entity turned around an axis of the world. They are worked out from where
     * the drag began, so nothing drifts, and at 0 degrees they are the very ones it began with.
     *
     * @param parent   how the parents turn and mirror it, without their scale: its columns are one
     *                 long and square to one another
     * @param start    the entity's angles when the drag began
     * @param axis     of the world, one long
     * @param degrees  how far in all, past 180 too
     * @param previous the angles of the last frame. Many mean the same, and the nearest to these are
     *                 taken, so the numbers go on. With X at 90 degrees, either way, Y and Z turn
     *                 about the same line: Z stays as it is here, and Y takes the rest.
     * @param dest     set to the angles; may be {@code previous} or {@code start}
     */
    public static void turned(Matrix3f parent, Vector3f start, Vector3f axis, float degrees, Vector3f previous, Vector3f dest) {
        if (degrees == 0.0f) {
            dest.set(start);
            return;
        }
        PARENT.set(parent);
        TURNED.set(PARENT).transpose()
            .rotate(Math.toRadians(degrees), axis.x, axis.y, axis.z)
            .mul(PARENT)
            .rotateY(Math.toRadians(start.y))
            .rotateX(Math.toRadians(start.x))
            .rotateZ(Math.toRadians(start.z));

        double cosX = Math.sqrt(TURNED.m01 * TURNED.m01 + TURNED.m11 * TURNED.m11);
        double x = Math.toDegrees(Math.atan2(-TURNED.m21, cosX));
        if (cosX < UPRIGHT) {
            double line = Math.toDegrees(Math.atan2(-TURNED.m02, TURNED.m00));   // Y - Z looking down, Y + Z up
            double y = TURNED.m21 < 0.0 ? line + previous.z : line - previous.z;
            dest.set((float) nearest(x, previous.x), (float) nearest(y, previous.y), previous.z);
            return;
        }
        double y = Math.toDegrees(Math.atan2(TURNED.m20, TURNED.m22));
        double z = Math.toDegrees(Math.atan2(TURNED.m01, TURNED.m11));
        double x1 = nearest(x, previous.x), y1 = nearest(y, previous.y), z1 = nearest(z, previous.z);
        // Tilted over the top, and turned and rolled half way round, is the same.
        double x2 = nearest(180.0 - x, previous.x), y2 = nearest(180.0 + y, previous.y), z2 = nearest(180.0 + z, previous.z);
        boolean over = way(x2, y2, z2, previous) < way(x1, y1, z1, previous);
        dest.set((float) (over ? x2 : x1), (float) (over ? y2 : y1), (float) (over ? z2 : z1));
    }

    /**
     * Turns an entity around one of its own axes by adding to that one number, where that is
     * exact: always for Z, for X when Z is 0, and for Y when X and Z are.
     *
     * @param axis    0 for X, 1 for Y, 2 for Z
     * @param degrees how far; the other way round when the parents mirror
     * @param dest    set to the angles, if it is exact, and otherwise left alone
     * @return whether it is exact; if not, use {@link #turned}
     */
    public static boolean turnedLocally(Vector3f start, int axis, float degrees, Vector3f dest) {
        if (axis != 2 && start.z != 0.0f || axis == 1 && start.x != 0.0f) return false;
        float to = start.get(axis) + degrees;
        dest.set(start).setComponent(axis, to);
        return true;
    }

    /**
     * Turns an entity that is inside no other around an axis of the world by adding to that one
     * number, where that is exact: always for Y, for X when Y is 0, and for Z when X and Y are.
     *
     * @param axis    0 for X, 1 for Y, 2 for Z
     * @param degrees how far
     * @param dest    set to the angles, if it is exact, and otherwise left alone
     * @return whether it is exact; if not, use {@link #turned}
     */
    public static boolean turnedInTheWorld(Vector3f start, int axis, float degrees, Vector3f dest) {
        if (axis != 1 && start.y != 0.0f || axis == 2 && start.x != 0.0f) return false;
        float to = start.get(axis) + degrees;
        dest.set(start).setComponent(axis, to);
        return true;
    }

    /** The angle that means the same, give or take whole turns, nearest to another. */
    private static double nearest(double angle, double to) { return angle + 360.0 * Math.rint((to - angle) / 360.0); }

    private static double way(double x, double y, double z, Vector3f from) {
        return Math.abs(x - from.x) + Math.abs(y - from.y) + Math.abs(z - from.z);
    }
}
