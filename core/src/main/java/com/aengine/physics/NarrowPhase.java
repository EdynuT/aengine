package com.aengine.physics;

import org.joml.Matrix3f;
import org.joml.Vector3f;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.TransformComponent;

/**
 * Narrow Phase — stateless collision shape tests.
 *
 * <p>All methods write their result into a pre-leased {@link CollisionManifold} and return
 * {@code true} on a hit.  The manifold's {@code normal} consistently points
 * FROM entity A TOWARD entity B in world space.</p>
 *
 * <p>Supported shape pairs:</p>
 * <ul>
 *   <li>AABB vs AABB — 3-axis SAT (axis-aligned separating axes)</li>
 *   <li>SPHERE vs SPHERE — distance vs radius sum</li>
 *   <li>AABB vs SPHERE, and the reverse — closest-point-on-AABB test</li>
 *   <li>OBB vs OBB — full 15-axis SAT (3 face normals each + 9 edge-edge cross products)</li>
 *   <li>OBB vs AABB, and the reverse — SAT treating AABB as zero-rotation OBB (identity axes)</li>
 *   <li>OBB vs SPHERE, and the reverse — closest-point-on-oriented-box to sphere</li>
 * </ul>
 *
 * <p>Shapes are placed at {@code transform.position + collider.offset}. The transform's
 * scale is ignored. Only OBB reads the transform's rotation.</p>
 *
 * <p>Not thread-safe: the tests share static scratch vectors, so only one thread may test
 * at a time (in practice, the physics thread under its sync lock).</p>
 */
public final class NarrowPhase {

    private NarrowPhase() {}

    // =========================================================================
    // OBB pre-allocated temporaries
    // Static is safe: NarrowPhase is only called from the physics thread,
    // which serialises all test() calls via PhysicsThread.syncLock.
    // =========================================================================

    private static final Matrix3f   OBB_ROT_A  = new Matrix3f();
    private static final Matrix3f   OBB_ROT_B  = new Matrix3f();
    /** World-space local axes of OBB A, rebuilt each call to testOBB_*. */
    private static final Vector3f[] OBB_AXES_A = { new Vector3f(), new Vector3f(), new Vector3f() };
    /** World-space local axes of OBB B (or identity for AABB). */
    private static final Vector3f[] OBB_AXES_B = { new Vector3f(), new Vector3f(), new Vector3f() };
    /** Centre-to-centre displacement vector (A → B), reused in performSAT. */
    private static final Vector3f   OBB_T      = new Vector3f();

    // -------------------------------------------------------------------------
    // Public dispatch
    // -------------------------------------------------------------------------

    /**
     * Run the appropriate shape-pair test and populate {@code out} on a hit.
     *
     * <p>On a hit, every field of {@code out} is written: both entity IDs, the normal
     * (A toward B), the depth, and {@code isTrigger} (true if either collider is a
     * trigger). On a miss, {@code out} may hold partial values and must be ignored.
     * Touching exactly at the surface counts as a miss.</p>
     *
     * @param entityA ECS entity ID of A, copied into the manifold
     * @param tA      Transform component of A
     * @param cA      Collider component of A
     * @param entityB ECS entity ID of B, copied into the manifold
     * @param tB      Transform component of B
     * @param cB      Collider component of B
     * @param out     Pre-leased manifold to write contact data into
     * @return {@code true} if the shapes are intersecting
     */
    public static boolean test(
            int entityA, TransformComponent tA, ColliderComponent cA,
            int entityB, TransformComponent tB, ColliderComponent cB,
            CollisionManifold out) {

        boolean hit;

        ColliderType typeA = cA.type;
        ColliderType typeB = cB.type;

        if (typeA == ColliderType.AABB && typeB == ColliderType.AABB) {
            hit = testAABB_AABB(tA, cA, tB, cB, out);

        } else if (typeA == ColliderType.SPHERE && typeB == ColliderType.SPHERE) {
            hit = testSphere_Sphere(tA, cA, tB, cB, out);

        } else if (typeA == ColliderType.AABB && typeB == ColliderType.SPHERE) {
            // testAABB_Sphere(box=A, sphere=B): raw normal = (sphere_center - closest_box_point),
            // pointing FROM A (box surface) TOWARD B (sphere center) = A→B. No flip needed.
            hit = testAABB_Sphere(tA, cA, tB, cB, out);

        } else if (typeA == ColliderType.SPHERE && typeB == ColliderType.AABB) {
            // testAABB_Sphere(box=B, sphere=A): raw normal points FROM B-surface TOWARD A-center = B→A.
            // Negate to obtain the required A→B convention.
            hit = testAABB_Sphere(tB, cB, tA, cA, out);
            if (hit) out.normal.negate();

        } else if (typeA == ColliderType.OBB && typeB == ColliderType.OBB) {
            // Both OBBs use their Transform rotation to build world-space axes.
            hit = testOBB_OBB(tA, cA, tB, cB, out);

        } else if (typeA == ColliderType.OBB && typeB == ColliderType.AABB) {
            // AABB treated as zero-rotation OBB (identity axes, ignores Transform.rotation).
            // Normal: FROM OBB-surface TOWARD AABB-centre = A→B ✓
            hit = testOBB_AABB(tA, cA, tB, cB, out);

        } else if (typeA == ColliderType.AABB && typeB == ColliderType.OBB) {
            // Swap: OBB is now B. Raw normal = B→A; negate to get A→B.
            hit = testOBB_AABB(tB, cB, tA, cA, out);
            if (hit) out.normal.negate();

        } else if (typeA == ColliderType.OBB && typeB == ColliderType.SPHERE) {
            // Closest-point-on-OBB test. Normal: OBB-surface → sphere-centre = A→B ✓
            hit = testOBB_Sphere(tA, cA, tB, cB, out);

        } else if (typeA == ColliderType.SPHERE && typeB == ColliderType.OBB) {
            // Swap: OBB is now B. Raw normal = B→A; negate to get A→B.
            hit = testOBB_Sphere(tB, cB, tA, cA, out);
            if (hit) out.normal.negate();

        } else {
            // Unhandled pair — no collision
            return false;
        }

        if (hit) {
            out.entityA  = entityA;
            out.entityB  = entityB;
            out.isTrigger = cA.isTrigger || cB.isTrigger;
        }
        return hit;
    }

    // -------------------------------------------------------------------------
    // AABB vs AABB  (3-axis SAT — Separating Axis Theorem, axis-aligned case)
    // -------------------------------------------------------------------------

    /**
     * Test two axis-aligned bounding boxes in 3D.
     * The minimum-penetration axis becomes the contact normal.
     *
     * Half-extents are stored in {@link ColliderComponent#size}.
     * World-space centres are {@code transform.position + collider.offset}.
     */
    private static boolean testAABB_AABB(
            TransformComponent tA, ColliderComponent cA,
            TransformComponent tB, ColliderComponent cB,
            CollisionManifold out) {

        // World-space AABB centres
        float axc = tA.position.x + cA.offset.x;
        float ayc = tA.position.y + cA.offset.y;
        float azc = tA.position.z + cA.offset.z;

        float bxc = tB.position.x + cB.offset.x;
        float byc = tB.position.y + cB.offset.y;
        float bzc = tB.position.z + cB.offset.z;

        float dx = bxc - axc;
        float dy = byc - ayc;
        float dz = bzc - azc;

        // Overlap per axis: (half-size_A + half-size_B) - |distance|
        float penX = (cA.size.x + cB.size.x) - Math.abs(dx);
        float penY = (cA.size.y + cB.size.y) - Math.abs(dy);
        float penZ = (cA.size.z + cB.size.z) - Math.abs(dz);

        // A separating axis exists if any overlap is ≤ 0 → no collision
        if (penX <= 0.0f || penY <= 0.0f || penZ <= 0.0f) return false;

        // Select the axis of minimum penetration as the contact normal
        if (penX <= penY && penX <= penZ) {
            out.depth = penX;
            out.normal.set(direction(dx), 0.0f, 0.0f);
        } else if (penY <= penX && penY <= penZ) {
            out.depth = penY;
            out.normal.set(0.0f, direction(dy), 0.0f);
        } else {
            out.depth = penZ;
            out.normal.set(0.0f, 0.0f, direction(dz));
        }

        return true;
    }

    // -------------------------------------------------------------------------
    // Sphere vs Sphere
    // -------------------------------------------------------------------------

    /**
     * Test two spheres.
     * Radius is stored in {@link ColliderComponent#size}'s X component via {@code getRadius()}.
     */
    private static boolean testSphere_Sphere(
            TransformComponent tA, ColliderComponent cA,
            TransformComponent tB, ColliderComponent cB,
            CollisionManifold out) {

        float dx = (tB.position.x + cB.offset.x) - (tA.position.x + cA.offset.x);
        float dy = (tB.position.y + cB.offset.y) - (tA.position.y + cA.offset.y);
        float dz = (tB.position.z + cB.offset.z) - (tA.position.z + cA.offset.z);

        float distSq  = dx * dx + dy * dy + dz * dz;
        float radSum  = cA.getRadius() + cB.getRadius();

        if (distSq >= radSum * radSum) return false;

        float dist = (float) Math.sqrt(distSq);

        if (dist < 1e-6f) {
            // Degenerate: perfectly co-located spheres — push along +Y
            out.normal.set(0.0f, 1.0f, 0.0f);
            out.depth = radSum;
        } else {
            float inv = 1.0f / dist;
            out.normal.set(dx * inv, dy * inv, dz * inv);
            out.depth = radSum - dist;
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // AABB vs Sphere
    //
    // Normal convention here: points FROM the AABB surface TOWARD the sphere centre
    // (i.e., box -> sphere, which is A->B when the AABB is A).
    // The dispatch above calls negate() when the sphere is A, so the final manifold
    // always reads A->B.
    // -------------------------------------------------------------------------

    /**
     * Test an AABB against a sphere (param order: box first, sphere second).
     *
     * <p>Algorithm:</p>
     * <ol>
     *   <li>Find the closest point on the box surface to the sphere centre.</li>
     *   <li>If the squared distance to that point is less than radius², we have a hit.</li>
     *   <li>Special case: sphere centre is fully inside the box — push out via
     *       the face of minimum signed distance to avoid a zero normal.</li>
     * </ol>
     */
    private static boolean testAABB_Sphere(
            TransformComponent tBox, ColliderComponent cBox,     // AABB
            TransformComponent tSph, ColliderComponent cSph,     // Sphere
            CollisionManifold out) {

        // World-space sphere centre
        float sx = tSph.position.x + cSph.offset.x;
        float sy = tSph.position.y + cSph.offset.y;
        float sz = tSph.position.z + cSph.offset.z;

        // World-space box centre
        float bx = tBox.position.x + cBox.offset.x;
        float by = tBox.position.y + cBox.offset.y;
        float bz = tBox.position.z + cBox.offset.z;

        float hx = cBox.size.x;
        float hy = cBox.size.y;
        float hz = cBox.size.z;

        // Closest point on box surface (or interior) to sphere centre
        float cpx = Math.max(bx - hx, Math.min(sx, bx + hx));
        float cpy = Math.max(by - hy, Math.min(sy, by + hy));
        float cpz = Math.max(bz - hz, Math.min(sz, bz + hz));

        float dx = sx - cpx;
        float dy = sy - cpy;
        float dz = sz - cpz;

        float distSq = dx * dx + dy * dy + dz * dz;
        float radius = cSph.getRadius();

        if (distSq >= radius * radius) return false;

        // distSq == 0 when the closest point on the box collapsed to the sphere centre,
        // which only happens when the sphere centre is fully inside the AABB.
        // Use a small epsilon to absorb float rounding at exact-surface contacts.
        if (distSq < 1e-12f) {
            // Sphere is inside the box — push it out through the face of minimum penetration depth.
            float dxFace = hx - Math.abs(sx - bx);
            float dyFace = hy - Math.abs(sy - by);
            float dzFace = hz - Math.abs(sz - bz);

            if (dxFace <= dyFace && dxFace <= dzFace) {
                out.normal.set(direction(sx - bx), 0.0f, 0.0f);
                out.depth = radius + dxFace;
            } else if (dyFace <= dxFace && dyFace <= dzFace) {
                out.normal.set(0.0f, direction(sy - by), 0.0f);
                out.depth = radius + dyFace;
            } else {
                out.normal.set(0.0f, 0.0f, direction(sz - bz));
                out.depth = radius + dzFace;
            }
        } else {
            float dist = (float) Math.sqrt(distSq);
            float inv  = 1.0f / dist;
            out.normal.set(dx * inv, dy * inv, dz * inv);
            out.depth = radius - dist;
        }
        return true;
    }

    /**
     * The sign of a centre-to-centre distance on one axis, as a normal component.
     * Zero counts as positive: two centres at the same spot still get a normal to separate
     * along, where {@code Math.signum} would give a zero vector.
     */
    private static float direction(float d) {
        return d < 0.0f ? -1.0f : 1.0f;
    }

    // =========================================================================
    // Broad-phase bounds
    // =========================================================================

    /**
     * Half-extents of the world-space axis-aligned box that encloses a collider, for the
     * broad phase. A box the grid sees smaller than the shape can miss a pair, so:
     * <ul>
     *   <li>AABB: {@code size}, as the narrow phase reads it.</li>
     *   <li>SPHERE: the radius ({@code size.x}) on every axis.</li>
     *   <li>OBB: each world axis gets {@code Σ |R[axis][k]| · size[k]}, the reach of the
     *       rotated box along it.</li>
     * </ul>
     * Uses the same static scratch as the tests, so the same one-thread rule applies.
     *
     * @param t   the collider's transform (only an OBB reads its rotation)
     * @param c   the collider
     * @param out receives the half-extents; the box is {@code centre ± out}
     */
    public static void boundsHalfExtents(TransformComponent t, ColliderComponent c, Vector3f out) {
        switch (c.type) {
            case SPHERE -> {
                float r = Math.abs(c.getRadius());
                out.set(r, r, r);
            }
            case OBB -> {
                buildOBBAxes(t, OBB_AXES_A, OBB_ROT_A);
                float hx = Math.abs(c.size.x), hy = Math.abs(c.size.y), hz = Math.abs(c.size.z);
                out.set(
                    Math.abs(OBB_AXES_A[0].x) * hx + Math.abs(OBB_AXES_A[1].x) * hy + Math.abs(OBB_AXES_A[2].x) * hz,
                    Math.abs(OBB_AXES_A[0].y) * hx + Math.abs(OBB_AXES_A[1].y) * hy + Math.abs(OBB_AXES_A[2].y) * hz,
                    Math.abs(OBB_AXES_A[0].z) * hx + Math.abs(OBB_AXES_A[1].z) * hy + Math.abs(OBB_AXES_A[2].z) * hz);
            }
            default -> out.set(c.size);
        }
    }

    // =========================================================================
    // OBB helpers
    // =========================================================================

    /**
     * Populate {@code axes[3]} with the world-space local axes of an OBB by applying
     * its Transform Euler rotation to the standard basis vectors. The rotation is in degrees,
     * applied as {@link TransformComponent#modelMatrix} does, so a box collides where it is drawn.
     * Uses a pre-allocated {@code Matrix3f} to avoid heap allocation.
     */
    private static void buildOBBAxes(TransformComponent t, Vector3f[] axes, Matrix3f mat) {
        mat.rotationYXZ(
            (float) Math.toRadians(t.rotation.y),
            (float) Math.toRadians(t.rotation.x),
            (float) Math.toRadians(t.rotation.z));
        // Transform each basis vector in-place: axis[i] = mat * basisVector[i]
        axes[0].set(1, 0, 0);  mat.transform(axes[0]); // Right
        axes[1].set(0, 1, 0);  mat.transform(axes[1]); // Up
        axes[2].set(0, 0, 1);  mat.transform(axes[2]); // Forward
    }

    // -------------------------------------------------------------------------
    // OBB vs OBB
    // -------------------------------------------------------------------------

    /** Test two Oriented Bounding Boxes using the full 15-axis SAT. */
    private static boolean testOBB_OBB(
            TransformComponent tA, ColliderComponent cA,
            TransformComponent tB, ColliderComponent cB,
            CollisionManifold out) {

        buildOBBAxes(tA, OBB_AXES_A, OBB_ROT_A);
        buildOBBAxes(tB, OBB_AXES_B, OBB_ROT_B);
        OBB_T.set(
            (tB.position.x + cB.offset.x) - (tA.position.x + cA.offset.x),
            (tB.position.y + cB.offset.y) - (tA.position.y + cA.offset.y),
            (tB.position.z + cB.offset.z) - (tA.position.z + cA.offset.z));

        return performSAT(
            OBB_AXES_A, cA.size.x, cA.size.y, cA.size.z,
            OBB_AXES_B, cB.size.x, cB.size.y, cB.size.z,
            OBB_T, out);
    }

    // -------------------------------------------------------------------------
    // OBB vs AABB  (OBB = first param, AABB = second)
    // -------------------------------------------------------------------------

    /**
     * Test an OBB against an AABB by treating the AABB as an OBB with identity rotation.
     * AABB always uses axis-aligned faces regardless of its Transform.rotation value.
     * Normal convention: FROM OBB surface TOWARD AABB centre (A→B when OBB=A).
     */
    private static boolean testOBB_AABB(
            TransformComponent tOBB,  ColliderComponent cOBB,
            TransformComponent tAABB, ColliderComponent cAABB,
            CollisionManifold out) {

        buildOBBAxes(tOBB, OBB_AXES_A, OBB_ROT_A);

        // AABB axes = identity — axis-aligned by definition
        OBB_AXES_B[0].set(1, 0, 0);
        OBB_AXES_B[1].set(0, 1, 0);
        OBB_AXES_B[2].set(0, 0, 1);

        OBB_T.set(
            (tAABB.position.x + cAABB.offset.x) - (tOBB.position.x + cOBB.offset.x),
            (tAABB.position.y + cAABB.offset.y) - (tOBB.position.y + cOBB.offset.y),
            (tAABB.position.z + cAABB.offset.z) - (tOBB.position.z + cOBB.offset.z));

        return performSAT(
            OBB_AXES_A, cOBB.size.x,  cOBB.size.y,  cOBB.size.z,
            OBB_AXES_B, cAABB.size.x, cAABB.size.y, cAABB.size.z,
            OBB_T, out);
    }

    // -------------------------------------------------------------------------
    // OBB vs Sphere  (OBB = first param, Sphere = second)
    // -------------------------------------------------------------------------

    /**
     * Test an OBB against a Sphere using the closest-point-on-oriented-box algorithm.
     *
     * <p>Algorithm:</p>
     * <ol>
     *   <li>Project the sphere centre onto each OBB local axis to get OBB-local coordinates.</li>
     *   <li>Clamp those coordinates to the OBB half-extents.</li>
     *   <li>Reconstruct the closest world-space point from the clamped local coordinates.</li>
     *   <li>Compare squared distance from sphere centre to that point against radius².</li>
     *   <li>Handle the degenerate case (sphere inside box) by finding the nearest exit face.</li>
     * </ol>
     *
     * <p>Normal: FROM OBB surface TOWARD sphere centre (A→B when OBB=A).</p>
     */
    private static boolean testOBB_Sphere(
            TransformComponent tOBB, ColliderComponent cOBB,
            TransformComponent tSph, ColliderComponent cSph,
            CollisionManifold out) {

        buildOBBAxes(tOBB, OBB_AXES_A, OBB_ROT_A);

        float obbCx = tOBB.position.x + cOBB.offset.x;
        float obbCy = tOBB.position.y + cOBB.offset.y;
        float obbCz = tOBB.position.z + cOBB.offset.z;

        // World-space vector from OBB centre to sphere centre
        float spx = tSph.position.x + cSph.offset.x;
        float spy = tSph.position.y + cSph.offset.y;
        float spz = tSph.position.z + cSph.offset.z;
        float dx = spx - obbCx;
        float dy = spy - obbCy;
        float dz = spz - obbCz;

        // Project onto each local OBB axis to get OBB-local sphere coordinates
        float lx = OBB_AXES_A[0].x * dx + OBB_AXES_A[0].y * dy + OBB_AXES_A[0].z * dz;
        float ly = OBB_AXES_A[1].x * dx + OBB_AXES_A[1].y * dy + OBB_AXES_A[1].z * dz;
        float lz = OBB_AXES_A[2].x * dx + OBB_AXES_A[2].y * dy + OBB_AXES_A[2].z * dz;

        // Clamp local coordinates to OBB half-extents
        float clx = Math.max(-cOBB.size.x, Math.min(lx, cOBB.size.x));
        float cly = Math.max(-cOBB.size.y, Math.min(ly, cOBB.size.y));
        float clz = Math.max(-cOBB.size.z, Math.min(lz, cOBB.size.z));

        // Reconstruct the closest point on the OBB surface in world space:
        //   closest = obbCentre + clx*axisX + cly*axisY + clz*axisZ
        float cpx = obbCx + clx * OBB_AXES_A[0].x + cly * OBB_AXES_A[1].x + clz * OBB_AXES_A[2].x;
        float cpy = obbCy + clx * OBB_AXES_A[0].y + cly * OBB_AXES_A[1].y + clz * OBB_AXES_A[2].y;
        float cpz = obbCz + clx * OBB_AXES_A[0].z + cly * OBB_AXES_A[1].z + clz * OBB_AXES_A[2].z;

        float ddx = spx - cpx;
        float ddy = spy - cpy;
        float ddz = spz - cpz;
        float distSq = ddx * ddx + ddy * ddy + ddz * ddz;
        float radius = cSph.getRadius();

        if (distSq >= radius * radius) return false;

        // distSq ≈ 0: sphere centre is inside the OBB.
        // Find the nearest face in local space and push out through it.
        if (distSq < 1e-12f) {
            float dxFace = cOBB.size.x - Math.abs(lx);
            float dyFace = cOBB.size.y - Math.abs(ly);
            float dzFace = cOBB.size.z - Math.abs(lz);

            if (dxFace <= dyFace && dxFace <= dzFace) {
                out.depth = radius + dxFace;
                float s = lx >= 0 ? 1f : -1f;
                out.normal.set(OBB_AXES_A[0].x * s, OBB_AXES_A[0].y * s, OBB_AXES_A[0].z * s);
            } else if (dyFace <= dxFace && dyFace <= dzFace) {
                out.depth = radius + dyFace;
                float s = ly >= 0 ? 1f : -1f;
                out.normal.set(OBB_AXES_A[1].x * s, OBB_AXES_A[1].y * s, OBB_AXES_A[1].z * s);
            } else {
                out.depth = radius + dzFace;
                float s = lz >= 0 ? 1f : -1f;
                out.normal.set(OBB_AXES_A[2].x * s, OBB_AXES_A[2].y * s, OBB_AXES_A[2].z * s);
            }
        } else {
            float dist = (float) Math.sqrt(distSq);
            out.depth = radius - dist;
            float inv  = 1.0f / dist;
            out.normal.set(ddx * inv, ddy * inv, ddz * inv);
        }
        return true;
    }

    // =========================================================================
    // Core 15-axis SAT engine
    // =========================================================================

    /**
     * Separating Axis Theorem test for two OBBs with pre-computed world-space axes.
     *
     * <p>Tests 15 candidate separating axes:</p>
     * <ul>
     *   <li>Axes [0-2] — 3 face normals of A (each axis projects A to one half-extent)</li>
     *   <li>Axes [3-5] — 3 face normals of B</li>
     *   <li>Axes [6-14] — 9 edge-edge cross products (one edge direction from each box)</li>
     * </ul>
     *
     * <p>For each axis L the overlap is
     * {@code pen = (projA + projB) - |dot(T, L)|}, where
     * {@code projX = sum over k of |dot(axX[k], L)| * hXk}.
     * If pen ≤ 0 on any axis, a separating plane exists → no collision.
     * The axis with the minimum positive pen becomes the contact normal.</p>
     *
     * <p>Cross products of nearly-parallel edge pairs (|L|² &lt; ε) are skipped to prevent
     * division-by-near-zero and numerically meaningless normal directions.</p>
     *
     * @param axA world-space unit axes of OBB A (length-3 array)
     * @param hAx half-extent of A along {@code axA[0]}
     * @param hAy half-extent of A along {@code axA[1]}
     * @param hAz half-extent of A along {@code axA[2]}
     * @param axB world-space unit axes of OBB B (length-3 array)
     * @param hBx half-extent of B along {@code axB[0]}
     * @param hBy half-extent of B along {@code axB[1]}
     * @param hBz half-extent of B along {@code axB[2]}
     * @param T   world-space vector FROM A centre TOWARD B centre
     * @param out manifold to write depth and normal into on hit
     * @return    true if the OBBs overlap on all 15 axes
     */
    private static boolean performSAT(
            Vector3f[] axA, float hAx, float hAy, float hAz,
            Vector3f[] axB, float hBx, float hBy, float hBz,
            Vector3f T, CollisionManifold out) {

        float minPen = Float.MAX_VALUE;
        float bestNx = 0, bestNy = 1, bestNz = 0;

        // ── Face normals of A (3 axes) ────────────────────────────────────────
        //
        // For L = axA[i], projection of A onto its own axis = hAi (orthogonal decomposition).
        // Projection of B = Σ_k |dot(axB[k], L)| * hBk.

        // Axis 0: axA[0]
        {
            float Lx = axA[0].x, Ly = axA[0].y, Lz = axA[0].z;
            float rb  = Math.abs(Lx*axB[0].x + Ly*axB[0].y + Lz*axB[0].z) * hBx
                      + Math.abs(Lx*axB[1].x + Ly*axB[1].y + Lz*axB[1].z) * hBy
                      + Math.abs(Lx*axB[2].x + Ly*axB[2].y + Lz*axB[2].z) * hBz;
            float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
            float pen  = hAx + rb - dist;
            if (pen <= 0.0f) return false;
            if (pen < minPen) { minPen = pen; float s = (T.x*Lx+T.y*Ly+T.z*Lz)>=0?1f:-1f; bestNx=Lx*s; bestNy=Ly*s; bestNz=Lz*s; }
        }
        // Axis 1: axA[1]
        {
            float Lx = axA[1].x, Ly = axA[1].y, Lz = axA[1].z;
            float rb  = Math.abs(Lx*axB[0].x + Ly*axB[0].y + Lz*axB[0].z) * hBx
                      + Math.abs(Lx*axB[1].x + Ly*axB[1].y + Lz*axB[1].z) * hBy
                      + Math.abs(Lx*axB[2].x + Ly*axB[2].y + Lz*axB[2].z) * hBz;
            float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
            float pen  = hAy + rb - dist;
            if (pen <= 0.0f) return false;
            if (pen < minPen) { minPen = pen; float s = (T.x*Lx+T.y*Ly+T.z*Lz)>=0?1f:-1f; bestNx=Lx*s; bestNy=Ly*s; bestNz=Lz*s; }
        }
        // Axis 2: axA[2]
        {
            float Lx = axA[2].x, Ly = axA[2].y, Lz = axA[2].z;
            float rb  = Math.abs(Lx*axB[0].x + Ly*axB[0].y + Lz*axB[0].z) * hBx
                      + Math.abs(Lx*axB[1].x + Ly*axB[1].y + Lz*axB[1].z) * hBy
                      + Math.abs(Lx*axB[2].x + Ly*axB[2].y + Lz*axB[2].z) * hBz;
            float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
            float pen  = hAz + rb - dist;
            if (pen <= 0.0f) return false;
            if (pen < minPen) { minPen = pen; float s = (T.x*Lx+T.y*Ly+T.z*Lz)>=0?1f:-1f; bestNx=Lx*s; bestNy=Ly*s; bestNz=Lz*s; }
        }

        // ── Face normals of B (3 axes) ────────────────────────────────────────

        // Axis 3: axB[0]
        {
            float Lx = axB[0].x, Ly = axB[0].y, Lz = axB[0].z;
            float ra  = Math.abs(Lx*axA[0].x + Ly*axA[0].y + Lz*axA[0].z) * hAx
                      + Math.abs(Lx*axA[1].x + Ly*axA[1].y + Lz*axA[1].z) * hAy
                      + Math.abs(Lx*axA[2].x + Ly*axA[2].y + Lz*axA[2].z) * hAz;
            float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
            float pen  = ra + hBx - dist;
            if (pen <= 0.0f) return false;
            if (pen < minPen) { minPen = pen; float s = (T.x*Lx+T.y*Ly+T.z*Lz)>=0?1f:-1f; bestNx=Lx*s; bestNy=Ly*s; bestNz=Lz*s; }
        }
        // Axis 4: axB[1]
        {
            float Lx = axB[1].x, Ly = axB[1].y, Lz = axB[1].z;
            float ra  = Math.abs(Lx*axA[0].x + Ly*axA[0].y + Lz*axA[0].z) * hAx
                      + Math.abs(Lx*axA[1].x + Ly*axA[1].y + Lz*axA[1].z) * hAy
                      + Math.abs(Lx*axA[2].x + Ly*axA[2].y + Lz*axA[2].z) * hAz;
            float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
            float pen  = ra + hBy - dist;
            if (pen <= 0.0f) return false;
            if (pen < minPen) { minPen = pen; float s = (T.x*Lx+T.y*Ly+T.z*Lz)>=0?1f:-1f; bestNx=Lx*s; bestNy=Ly*s; bestNz=Lz*s; }
        }
        // Axis 5: axB[2]
        {
            float Lx = axB[2].x, Ly = axB[2].y, Lz = axB[2].z;
            float ra  = Math.abs(Lx*axA[0].x + Ly*axA[0].y + Lz*axA[0].z) * hAx
                      + Math.abs(Lx*axA[1].x + Ly*axA[1].y + Lz*axA[1].z) * hAy
                      + Math.abs(Lx*axA[2].x + Ly*axA[2].y + Lz*axA[2].z) * hAz;
            float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
            float pen  = ra + hBz - dist;
            if (pen <= 0.0f) return false;
            if (pen < minPen) { minPen = pen; float s = (T.x*Lx+T.y*Ly+T.z*Lz)>=0?1f:-1f; bestNx=Lx*s; bestNy=Ly*s; bestNz=Lz*s; }
        }

        // ── Edge-edge cross products (9 axes) ─────────────────────────────────
        //
        // L = axA[i] × axB[j].  Normalise before projecting.
        // Skip nearly-parallel edge pairs to avoid a near-zero denominator.

        for (int i = 0; i < 3; i++) {
            Vector3f ai = axA[i];
            for (int j = 0; j < 3; j++) {
                Vector3f bj = axB[j];

                float Lx = ai.y * bj.z - ai.z * bj.y;
                float Ly = ai.z * bj.x - ai.x * bj.z;
                float Lz = ai.x * bj.y - ai.y * bj.x;
                float lenSq = Lx * Lx + Ly * Ly + Lz * Lz;
                // Degenerate: parallel edges produce a zero (or near-zero) cross product.
                // No unique separating axis exists along this direction — skip it.
                if (lenSq < 1e-6f) continue;

                float invLen = 1.0f / (float) Math.sqrt(lenSq);
                Lx *= invLen;  Ly *= invLen;  Lz *= invLen;

                // Project A's and B's extents onto L (unrolled over 3 axes each)
                float ra = Math.abs(axA[0].x*Lx + axA[0].y*Ly + axA[0].z*Lz) * hAx
                         + Math.abs(axA[1].x*Lx + axA[1].y*Ly + axA[1].z*Lz) * hAy
                         + Math.abs(axA[2].x*Lx + axA[2].y*Ly + axA[2].z*Lz) * hAz;
                float rb = Math.abs(axB[0].x*Lx + axB[0].y*Ly + axB[0].z*Lz) * hBx
                         + Math.abs(axB[1].x*Lx + axB[1].y*Ly + axB[1].z*Lz) * hBy
                         + Math.abs(axB[2].x*Lx + axB[2].y*Ly + axB[2].z*Lz) * hBz;

                float dist = Math.abs(T.x*Lx + T.y*Ly + T.z*Lz);
                float pen  = ra + rb - dist;
                if (pen <= 0.0f) return false;
                if (pen < minPen) {
                    minPen = pen;
                    float s = (T.x*Lx + T.y*Ly + T.z*Lz) >= 0 ? 1f : -1f;
                    bestNx = Lx * s;  bestNy = Ly * s;  bestNz = Lz * s;
                }
            }
        }

        out.depth = minPen;
        out.normal.set(bestNx, bestNy, bestNz);
        return true;
    }
}
