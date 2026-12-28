package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * What lies under the pointer in 3D: a ray from the camera through a point of the viewport,
 * and where it meets a box or a horizontal plane. Pure maths, testable without a window.
 *
 * <p>Not thread-safe: the scratch vectors are shared. Call from the main thread only.</p>
 */
public final class Picking {

    private static final Vector4f NEAR = new Vector4f(), FAR = new Vector4f();
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Vector3f LOCAL_ORIGIN = new Vector3f(), LOCAL_DIRECTION = new Vector3f();

    private Picking() {}

    /**
     * The ray through a point of the viewport.
     *
     * @param viewProjection the camera's view-projection matrix
     * @param ndcX           the point's X in normalised device coordinates, -1 left to 1 right
     * @param ndcY           its Y, -1 bottom to 1 top
     * @param origin         set to where the ray starts, on the near plane
     * @param direction      set to its direction, normalised
     */
    public static void ray(Matrix4f viewProjection, float ndcX, float ndcY, Vector3f origin, Vector3f direction) {
        INVERSE.set(viewProjection).invert();
        INVERSE.transform(NEAR.set(ndcX, ndcY, -1.0f, 1.0f));
        INVERSE.transform(FAR.set(ndcX, ndcY, 1.0f, 1.0f));
        origin.set(NEAR.x / NEAR.w, NEAR.y / NEAR.w, NEAR.z / NEAR.w);
        direction.set(FAR.x / FAR.w, FAR.y / FAR.w, FAR.z / FAR.w).sub(origin).normalize();
    }

    /**
     * Where a ray meets a box: the 1x1x1 cube centred on the origin, placed in the world by
     * {@code model} — so a scaled and rotated box, as an entity's transform makes one.
     *
     * @param model     the box's model matrix
     * @param origin    the ray's start, in world space
     * @param direction the ray's direction, in world space, normalised
     * @return the distance along the ray to the nearest point where it enters the box, or
     *         {@code -1} if it misses it or the box is behind the ray. A ray starting inside
     *         the box hits it at {@code 0}.
     */
    public static float intersectBox(Matrix4f model, Vector3f origin, Vector3f direction) {
        // Into the box's own space, where it is the unit cube: the slab test there, then the
        // distance back in world units — a scaled direction keeps the same parameter t.
        INVERSE.set(model).invert();
        INVERSE.transformPosition(origin, LOCAL_ORIGIN);
        INVERSE.transformDirection(direction, LOCAL_DIRECTION);

        float near = Float.NEGATIVE_INFINITY, far = Float.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            float o = LOCAL_ORIGIN.get(axis), d = LOCAL_DIRECTION.get(axis);
            if (Math.abs(d) < 1e-12f) {
                if (o < -0.5f || o > 0.5f) return -1.0f;   // parallel to this slab, and outside it
                continue;
            }
            float t1 = (-0.5f - o) / d, t2 = (0.5f - o) / d;
            near = Math.max(near, Math.min(t1, t2));
            far  = Math.min(far,  Math.max(t1, t2));
            if (near > far) return -1.0f;
        }
        if (far < 0.0f) return -1.0f;          // the box is behind the ray
        return Math.max(near, 0.0f);
    }

    /**
     * Where a ray meets the horizontal plane at height {@code y}.
     *
     * @param origin    the ray's start
     * @param direction the ray's direction, normalised
     * @param y         the plane's height
     * @param hit       set to the point met, when there is one
     * @return whether the ray meets the plane ahead of it; not when it runs parallel to it
     */
    public static boolean intersectHorizontalPlane(Vector3f origin, Vector3f direction, float y, Vector3f hit) {
        if (Math.abs(direction.y) < 1e-6f) return false;
        float t = (y - origin.y) / direction.y;
        if (t < 0.0f) return false;
        hit.set(direction).mul(t).add(origin);
        return true;
    }

    /**
     * Whether a point is on a quad as the 2D view shows it: seen along Z, turned and scaled as it is.
     *
     * @param model from the quad's space, a unit square about its centre, to the world's
     * @param x     the point, in the world
     * @param y     the point, in the world
     */
    public static boolean isInQuad(Matrix4f model, float x, float y) {
        float area = model.m00() * model.m11() - model.m10() * model.m01();
        if (Math.abs(area) < 1e-12f) return false;   // seen from its edge: there is nothing to hit
        float dx = x - model.m30(), dy = y - model.m31();
        float u = (dx * model.m11() - dy * model.m10()) / area, v = (dy * model.m00() - dx * model.m01()) / area;
        return Math.abs(u) <= 0.5f && Math.abs(v) <= 0.5f;
    }
}
