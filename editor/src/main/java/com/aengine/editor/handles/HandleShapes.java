package com.aengine.editor.handles;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisStyle;
import com.aengine.graphics.Camera;
import com.aengine.graphics.Picking;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Where a tool's handles are on the screen: the lines they are drawn with, which are also what the
 * pointer finds them by. Measured in the interface's units from the view's top left, so they are the
 * same size at any distance and on any screen.
 */
final class HandleShapes {

    /** No handle. */
    static final int NONE = -1;
    /** The handles: 0 to 2 are the axes, 3 to 5 the square of the two others, and this is all three. */
    static final int PLANE = 3, ALL = 6;

    /** How long a handle is, and how near the pointer has to be. */
    static final float LENGTH = 90.0f, REACH = 8.0f;

    /** Where an arrow begins, so that the entity itself can be pressed in the middle. */
    private static final float GAP = 14.0f;
    /** The squares between two axes, from and to. */
    private static final float SQUARE_FROM = 24.0f, SQUARE_TO = 42.0f;
    private static final float HEAD = 14.0f, HEAD_HALF = 5.0f, TIP = 10.0f, MIDDLE = 13.0f;
    private static final float WIDTH = 2.5f;
    private static final int RING = 64;
    /** The sine of 10 degrees: an axis nearer than this to the line of sight cannot be dragged. */
    private static final float ALONG_SIGHT = 0.1736f;
    /** How much of its colour the far half of a ring has. */
    private static final float FAR = 0.3f;

    private static final int MOST = 3 * RING;

    // The lines: which handle's, from and to, and how far from the eye each end is, past the centre.
    private final int[] owner = new int[MOST];
    private final float[] x0 = new float[MOST], y0 = new float[MOST], x1 = new float[MOST], y1 = new float[MOST];
    private final float[] depth0 = new float[MOST], depth1 = new float[MOST];
    private final int[] order = new int[MOST];
    private int count;

    /** The corners of the squares between axes, on the screen, for those that are there. */
    private final float[][] corners = new float[3][8];
    private final boolean[] hasSquare = new boolean[3];
    private boolean hasMiddle;
    private float middleX, middleY;

    private Tool tool = Tool.SELECT;
    private float width, height, unit;
    private Matrix4f viewProjection;
    private final Vector3f centre = new Vector3f(), sight = new Vector3f(), eye = new Vector3f();
    private final Vector3f from = new Vector3f(), to = new Vector3f();
    private final Vector4f seen = new Vector4f();

    /** @return how much of the world one unit of the interface covers, where the handles are */
    float unit() { return unit; }

    /** @return the way the centre is looked at, one long */
    Vector3f sight() { return sight; }

    void clear() {
        count = 0;
        hasMiddle = false;
        for (int i = 0; i < 3; i++) hasSquare[i] = false;
    }

    /**
     * Lays the handles out.
     *
     * @param centre  where the entity is
     * @param axes    three, each one long
     * @param stretch how many times its length each arm of Scale is
     * @param width   the view's, in the interface's units
     */
    void lay(Tool tool, Camera camera, Vector3f centre, Vector3f[] axes, Vector3f stretch, float width, float height) {
        clear();
        this.tool = tool;
        this.width = width;
        this.height = height;
        this.centre.set(centre);
        viewProjection = camera.getViewProjection();
        if (tool == Tool.SELECT || width <= 0.0f || height <= 0.0f || !centre.isFinite()) return;

        Matrix4f m = viewProjection;
        float w = m.m03() * centre.x + m.m13() * centre.y + m.m23() * centre.z + m.m33();
        if (!(w > 0.01f)) return;   // behind the camera, or in it
        // The view turns without scaling, so this row's length is what the projection scales Y by.
        float up = (float) Math.sqrt(m.m01() * m.m01() + m.m11() * m.m11() + m.m21() * m.m21());
        unit = 2.0f * w / (up * height);
        float ndcX = (m.m00() * centre.x + m.m10() * centre.y + m.m20() * centre.z + m.m30()) / w;
        float ndcY = (m.m01() * centre.x + m.m11() * centre.y + m.m21() * centre.z + m.m31()) / w;
        Picking.ray(m, ndcX, ndcY, eye, sight);
        middleX = screenX(ndcX);
        middleY = screenY(ndcY);

        boolean flat = camera.isOrthographic();
        switch (tool) {
            case MOVE -> {
                for (int i = 0; i < 3; i++) if (isAcross(axes[i]) && !(flat && i == 2)) arm(i, axes[i], GAP, LENGTH);
                for (int i = 0; i < 3; i++) if (isFacing(axes[i]) && !(flat && i != 2)) square(i, axes[(i + 1) % 3], axes[(i + 2) % 3]);
            }
            case ROTATE -> {
                for (int i = 0; i < 3; i++) if (!(flat && i != 2)) ring(i, axes[(i + 1) % 3], axes[(i + 2) % 3]);
            }
            case SCALE -> {
                for (int i = 0; i < 3; i++) if (isAcross(axes[i]) && !(flat && i == 2)) arm(i, axes[i], 0, LENGTH * stretch.get(i));
                hasMiddle = true;
            }
            default -> { }
        }
    }

    private boolean isAcross(Vector3f axis) {
        float along = axis.dot(sight);
        return 1.0f - along * along >= ALONG_SIGHT * ALONG_SIGHT;
    }

    private boolean isFacing(Vector3f normal) { return Math.abs(normal.dot(sight)) >= ALONG_SIGHT; }

    private float screenX(float ndc) { return (ndc + 1.0f) * 0.5f * width; }
    private float screenY(float ndc) { return (1.0f - ndc) * 0.5f * height; }

    private Vector3f point(Vector3f a, float alongA, Vector3f b, float alongB, Vector3f dest) {
        return dest.set(centre).fma(alongA * unit, a).fma(alongB * unit, b);
    }

    private void arm(int handle, Vector3f axis, float begin, float end) {
        line(handle, point(axis, begin, axis, 0, from), point(axis, end, axis, 0, to));
    }

    private void square(int normal, Vector3f a, Vector3f b) {
        int first = count;
        for (int i = 0; i < 4; i++) {
            corner(i, a, b, from);
            corner(i + 1, a, b, to);
            if (!line(PLANE + normal, from, to)) { count = first; return; }   // partly out of view
            corners[normal][i * 2] = x0[count - 1];
            corners[normal][i * 2 + 1] = y0[count - 1];
        }
        hasSquare[normal] = true;
    }

    private void corner(int i, Vector3f a, Vector3f b, Vector3f dest) {
        i &= 3;
        point(a, i == 1 || i == 2 ? SQUARE_TO : SQUARE_FROM, b, i >= 2 ? SQUARE_TO : SQUARE_FROM, dest);
    }

    private void ring(int handle, Vector3f a, Vector3f b) {
        for (int i = 0; i < RING; i++) {
            line(handle, onRing(a, b, i, from), onRing(a, b, i + 1, to));
        }
    }

    private Vector3f onRing(Vector3f a, Vector3f b, int step, Vector3f dest) {
        double angle = 2.0 * Math.PI * (step % RING) / RING;
        return point(a, LENGTH * (float) Math.cos(angle), b, LENGTH * (float) Math.sin(angle), dest);
    }

    private float depth(Vector3f p) {
        return (p.x - centre.x) * sight.x + (p.y - centre.y) * sight.y + (p.z - centre.z) * sight.z;
    }

    private boolean line(int handle, Vector3f from, Vector3f to) {
        if (count >= MOST || !HandleMath.segment(viewProjection, from, to, seen)) return false;
        owner[count] = handle;
        x0[count] = screenX(seen.x);
        y0[count] = screenY(seen.y);
        x1[count] = screenX(seen.z);
        y1[count] = screenY(seen.w);
        depth0[count] = depth(from);
        depth1[count] = depth(to);
        count++;
        return true;
    }

    // =========================================================================
    // Under the pointer
    // =========================================================================

    /** @return the handle at a place, or {@link #NONE} */
    int at(float x, float y) {
        if (hasMiddle && Math.max(Math.abs(x - middleX), Math.abs(y - middleY)) <= REACH) return ALL;
        // An arrow that comes towards the eye crosses the middle, which is the entity's own body.
        if (tool == Tool.MOVE && Math.hypot(x - middleX, y - middleY) <= REACH) return NONE;
        float least = Float.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) least = Math.min(least, away(i, x, y));
        if (!(least <= REACH)) return NONE;
        // As near as the nearest, give or take a unit: the one in front.
        int hit = NONE;
        float front = Float.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            float away = away(i, x, y);
            if (away > least + 1.0f || away > REACH) continue;
            float t = along(i, x, y), depth = depth0[i] + (depth1[i] - depth0[i]) * t;
            if (depth < front) {
                front = depth;
                hit = owner[i];
            }
        }
        return hit;
    }

    private float along(int i, float x, float y) {
        float dx = x1[i] - x0[i], dy = y1[i] - y0[i], length = dx * dx + dy * dy;
        return length < 1e-6f ? 0.0f : Math.clamp(((x - x0[i]) * dx + (y - y0[i]) * dy) / length, 0.0f, 1.0f);
    }

    private float away(int i, float x, float y) {
        int normal = owner[i] - PLANE;
        if (normal >= 0 && isIn(corners[normal], x, y)) return 0.0f;
        float t = along(i, x, y);
        return (float) Math.hypot(x0[i] + (x1[i] - x0[i]) * t - x, y0[i] + (y1[i] - y0[i]) * t - y);
    }

    private static boolean isIn(float[] corners, float x, float y) {
        boolean left = false, right = false;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float side = (corners[j * 2] - corners[i * 2]) * (y - corners[i * 2 + 1])
                       - (corners[j * 2 + 1] - corners[i * 2 + 1]) * (x - corners[i * 2]);
            if (side < 0.0f) left = true; else right = true;
        }
        return left != right;
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    /**
     * Draws them, the farthest first.
     *
     * @param hot  the handle under the pointer, or held
     * @param left the view's left edge, in the interface's units
     * @param top  its top edge
     */
    void draw(Aegis aegis, int hot, float left, float top) {
        AegisStyle style = aegis.widgets().style();
        for (int i = 0; i < count; i++) {   // few, and in order already for the most part
            int j = i;
            for (; j > 0 && middle(order[j - 1]) < middle(i); j--) order[j] = order[j - 1];
            order[j] = i;
        }
        for (int n = 0; n < count; n++) {
            int i = order[n], handle = owner[i];
            float[] c = handle == hot ? style.axisHover : colour(style, handle % PLANE);
            boolean ring = tool == Tool.ROTATE;
            // The middle of a ring that faces the view is neither near nor far.
            float alpha = c[3] * (ring && middle(i) > unit ? FAR : 1.0f);
            float ax = left + x0[i], ay = top + y0[i], bx = left + x1[i], by = top + y1[i];
            aegis.addLine(ax, ay, bx, by, WIDTH, c[0], c[1], c[2], alpha);
            if (ring || handle >= PLANE) continue;
            if (tool == Tool.SCALE) box(aegis, bx, by, TIP, c);
            else                    head(aegis, ax, ay, bx, by, c);
        }
        if (hasMiddle) {
            float[] edge = style.surfaceFill, c = hot == ALL ? style.axisHover : style.labelText;   // an edge, to be seen on white
            aegis.addRoundedRect(left + middleX - MIDDLE * 0.5f, top + middleY - MIDDLE * 0.5f, MIDDLE, MIDDLE, 2.0f,
                c[0], c[1], c[2], c[3], edge[0], edge[1], edge[2], edge[3], 1.5f);
        }
    }

    private float middle(int i) { return (depth0[i] + depth1[i]) * 0.5f; }

    private static float[] colour(AegisStyle style, int axis) {
        return axis == 0 ? style.axisX : axis == 1 ? style.axisY : style.axisZ;
    }

    private static void box(Aegis aegis, float x, float y, float size, float[] c) {
        aegis.addRoundedRect(x - size * 0.5f, y - size * 0.5f, size, size, 2.0f, c[0], c[1], c[2], c[3]);
    }

    /** An arrow's head: lines from its tip to its base, close enough to be one shape. */
    private static void head(Aegis aegis, float ax, float ay, float bx, float by, float[] c) {
        float dx = bx - ax, dy = by - ay, length = (float) Math.hypot(dx, dy);
        if (length < 1.0f) return;
        dx /= length;
        dy /= length;
        float back = Math.min(HEAD, length * 0.5f);
        for (int i = -2; i <= 2; i++) {
            float aside = HEAD_HALF * i / 2.0f;
            aegis.addLine(bx, by, bx - dx * back - dy * aside, by - dy * back + dx * aside, WIDTH, c[0], c[1], c[2], c[3]);
        }
    }
}
