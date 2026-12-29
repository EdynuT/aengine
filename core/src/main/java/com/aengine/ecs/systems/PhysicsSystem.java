package com.aengine.ecs.systems;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.GravityMode;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.physics.CollisionManifold;
import com.aengine.physics.NarrowPhase;
import com.aengine.physics.SpatialHashGrid;
import com.aengine.utils.Logger;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Physics System — fixed-timestep simulation pipeline.
 *
 * Execution order per step:
 *   1. Force Integration  — Semi-implicit Euler: v += a·dt, x += v·dt, with gravity + the air's resistance
 *   2. Broad Phase        — SpatialHashGrid insertion; O(1) per entity → O(K) candidate pairs
 *   3. Narrow Phase       — Precise AABB/Sphere SAT tests on broad-phase candidates only
 *   4. Positional Correction — Baumgarte stabilisation bleeds out penetration depth
 *   5. Impulse Resolution — Velocity projection using restitution coefficient e:
 *                           j = -(1+e)·vRel / (1/mA + 1/mB)
 *                           and friction across it, of up to friction·j
 *
 * Manifold pool usage:
 *   {@link CollisionManifold#releaseFrame()} is called at the TOP of each narrow-phase
 *   loop iteration, not once before the loop. This reuses POOL[0] on every iteration so
 *   pool consumption stays at exactly 1 regardless of pair count. A manifold is only
 *   written into when NarrowPhase confirms a hit — no wasted slots from broadphase misses.
 *
 * Thread safety:
 *   This class is NOT thread-safe on its own. When used with
 *   {@link com.aengine.physics.PhysicsThread}, all calls to {@code update()} are wrapped
 *   in a {@code synchronized(syncLock)} block, serialising access to the ECS registry.
 */
public class PhysicsSystem {

    // -------------------------------------------------------------------------
    // Simulation constants
    // -------------------------------------------------------------------------

    /** World gravity vector (m/s²). */
    private static final Vector3f GRAVITY = new Vector3f(0.0f, -9.81f, 0.0f);

    /**
     * Baumgarte penetration slop — minimum overlap that triggers positional correction.
     * A small tolerance prevents jitter from micro-penetrations on resting contact.
     */
    private static final float PENETRATION_SLOP       = 0.01f;

    /**
     * Baumgarte correction percentage — fraction of penetration resolved per step.
     * Values in [0.2, 0.8] are stable; 1.0 causes overshooting/jitter.
     */
    private static final float BAUMGARTE_CORRECTION   = 0.6f;

    /** How upright the push of a contact is, from 0 to 1, for it to hold a body up: steeper than 60 degrees is a wall. */
    private static final float HOLDS_UP = 0.5f;

    private static boolean isConstant(RigidbodyComponent body) {
        return body != null && !body.isKinematic && body.gravity == GravityMode.CONSTANT;
    }

    // -------------------------------------------------------------------------
    // Pre-allocated temporaries (zero GC in the hot path)
    // -------------------------------------------------------------------------

    /**
     * Reused across every integration step to avoid new Vector3f allocations.
     * These are ONLY valid within a single update() call — never cache references to them.
     */
    private final Vector3f tempAcc  = new Vector3f();
    private final Vector3f tempMove = new Vector3f();

    // -------------------------------------------------------------------------
    // Broad Phase
    // -------------------------------------------------------------------------

    /**
     * Cell size = 2.0 world units covers entities whose half-extents are ≤ 1.0 in a single cell.
     * Entities larger than the cell size span multiple cells and are inserted into each —
     * still O(cells_spanned), not O(N). Increase cellSize if most colliders are larger.
     */
    private final SpatialHashGrid grid = new SpatialHashGrid(2.0f);
    /** Scratch for each collider's broad-phase half-extents. */
    private final Vector3f bounds = new Vector3f();

    // -------------------------------------------------------------------------
    // Diagnostics
    // -------------------------------------------------------------------------

    /**
     * Monotonically increasing counter of physics steps executed.
     * Used to throttle periodic TRACE-level diagnostics so they don't spam logs at 120 Hz.
     */
    private long stepCount = 0;

    // -------------------------------------------------------------------------
    // Places — entities inside others
    // -------------------------------------------------------------------------

    private static final Class<?>[] BODIES = { TransformComponent.class, RigidbodyComponent.class };
    private static final Class<?>[] COLLIDERS = { TransformComponent.class, ColliderComponent.class };

    /**
     * Where an entity is in the world during a step, and which body it is part of. One with no
     * parent uses its own transform; one inside another has a transform worked out here at the
     * start of the step, and the step moves that.
     */
    private static final class Place {
        final TransformComponent worked = new TransformComponent();
        TransformComponent at;
        /** The nearest entity with a rigidbody, itself or one it is inside; null if there is none. */
        Place body;
        RigidbodyComponent rigidbody;
        int entity;
        /** Where it is from its body, which carries it as the step moves the body. */
        float fromX, fromY, fromZ;
        /** The steps it was last filled and written back in. */
        long filled, written;

        void followBody() {
            if (body == null || body == this) return;
            at.position.set(body.at.position).add(fromX, fromY, fromZ);
        }
    }

    /** By entity number. Filled again at each step, so one that fails leaves nothing for the next. */
    private Place[] places = new Place[64];
    private long step = 0;
    private final Matrix4f world = new Matrix4f();

    private Place place(Registry registry, int entity) {
        if (entity >= places.length) places = Arrays.copyOf(places, Math.max(entity + 1, places.length * 2));
        Place place = places[entity];
        if (place == null) places[entity] = place = new Place();
        if (place.filled == step) return place;
        place.filled = step;
        place.entity = entity;

        TransformComponent own = registry.getComponent(entity, TransformComponent.class);
        int parent = EntityTree.parentOf(registry, entity);
        if (parent == EntityTree.NONE) {
            place.at = own;
        } else {
            place.at = place.worked;
            place.at.rotation.zero();
            EntityTree.takeApart(EntityTree.world(registry, entity, world), place.at);
        }

        place.body = null;
        place.rigidbody = null;
        for (int e = entity; e != EntityTree.NONE; e = EntityTree.parentOf(registry, e)) {
            RigidbodyComponent rigidbody = registry.getComponent(e, RigidbodyComponent.class);
            if (rigidbody == null || !registry.hasComponent(e, TransformComponent.class)) continue;
            place.rigidbody = rigidbody;
            place.body = e == entity ? place : place(registry, e);
            break;
        }
        if (place.body != null && place.body != place) {
            Vector3f from = place.body.at.position, at = place.at.position;
            place.fromX = at.x - from.x;
            place.fromY = at.y - from.y;
            place.fromZ = at.z - from.z;
        }
        return place;
    }

    /** Whether the two are one body, or one is a kinematic body the other carries. */
    private static boolean areOne(Registry registry, Place a, Place b) {
        if (a.body == null || b.body == null) return false;
        if (a.body == b.body) return true;
        return a.rigidbody.isKinematic && EntityTree.isInside(registry, a.body.entity, b.body.entity)
            || b.rigidbody.isKinematic && EntityTree.isInside(registry, b.body.entity, a.body.entity);
    }

    /** Says a body's new place in its own transform, after those of the bodies it is inside. */
    private void writeBack(Registry registry, int entity) {
        Place place = places[entity];
        if (place.written == step) return;
        place.written = step;
        int parent = EntityTree.parentOf(registry, entity);
        if (parent == EntityTree.NONE) return;   // it moved its own
        for (int e = parent; e != EntityTree.NONE; e = EntityTree.parentOf(registry, e)) {
            if (isMoved(registry, e)) {
                writeBack(registry, e);
                break;
            }
        }
        TransformComponent own = registry.getComponent(entity, TransformComponent.class);
        own.position.set(place.at.position);
        EntityTree.toParentSpace(registry, entity, own.position);
    }

    /** The ground, as the narrow phase takes it: a box so big that its top is all that is met. */
    private static final float GROUND_REACH = 1000.0f;
    private final Place ground = new Place();
    private final ColliderComponent groundCollider = new ColliderComponent(ColliderType.AABB, GROUND_REACH, GROUND_REACH, GROUND_REACH);

    /** Keeps a collider on the ground, if a body moves it. However fast it fell, it does not go through. */
    private void meetGround(Registry registry, int entity) {
        Place place = place(registry, entity);
        if (place.rigidbody == null || place.rigidbody.getInverseMass() == 0.0f) return;
        place.followBody();
        ColliderComponent collider = registry.getComponent(entity, ColliderComponent.class);
        Vector3f at = place.at.position;
        NarrowPhase.boundsHalfExtents(place.at, collider, bounds);
        if (at.y + collider.offset.y - bounds.y >= Registry.GROUND_Y) return;

        ground.at = ground.worked;
        ground.at.position.set(at.x, Registry.GROUND_Y - GROUND_REACH, at.z);   // always under it
        CollisionManifold.releaseFrame();
        CollisionManifold m = CollisionManifold.lease();
        if (NarrowPhase.test(entity, place.at, collider, EntityTree.NONE, ground.at, groundCollider, m)) {
            resolve(m, place, collider, place.rigidbody.getInverseMass(), ground, groundCollider, 0.0f);
        }
    }

    /** What a contact does to the two that touch: parts them, and changes how they move. */
    private static void resolve(CollisionManifold m, Place placeA, ColliderComponent cA, float invMassA,
                                Place placeB, ColliderComponent cB, float invMassB) {
        RigidbodyComponent rbA = placeA.rigidbody, rbB = placeB.rigidbody;
        cA.isColliding = true;
        cB.isColliding = true;

        // Triggers: register contact but apply no physical response
        if (m.isTrigger) return;

        float totalInvMass = invMassA + invMassB;

        // ---------------------------------------------------------------
        // Baumgarte Positional Correction
        // Gradually bleeds out penetration depth without introducing energy.
        // Only applied when penetration exceeds the slop threshold.
        // ---------------------------------------------------------------
        float correction = Math.max(m.depth - PENETRATION_SLOP, 0.0f)
                           / totalInvMass
                           * BAUMGARTE_CORRECTION;

        if (invMassA > 0.0f) {
            Vector3f pushedA = placeA.body.at.position;
            // Push A in the -normal direction (away from B)
            pushedA.x -= m.normal.x * correction * invMassA;
            pushedA.y -= m.normal.y * correction * invMassA;
            pushedA.z -= m.normal.z * correction * invMassA;
        }
        if (invMassB > 0.0f) {
            Vector3f pushedB = placeB.body.at.position;
            // Push B in the +normal direction (away from A)
            pushedB.x += m.normal.x * correction * invMassB;
            pushedB.y += m.normal.y * correction * invMassB;
            pushedB.z += m.normal.z * correction * invMassB;
        }

        // ---------------------------------------------------------------
        // Impulse-Based Velocity Projection
        //
        // Relative velocity of B w.r.t. A projected onto the contact normal.
        // Convention: normal points FROM A TOWARD B.
        //   vRel = dot(vB - vA, normal)
        //   vRel < 0 → objects approaching → apply impulse
        //   vRel > 0 → already separating → skip
        //
        // Impulse magnitude:
        //   j = -(1 + e) * vRel / (1/mA + 1/mB)
        // where e = min(restitution_A, restitution_B)
        // ---------------------------------------------------------------
        float vBx = (rbB != null) ? rbB.velocity.x : 0.0f;
        float vBy = (rbB != null) ? rbB.velocity.y : 0.0f;
        float vBz = (rbB != null) ? rbB.velocity.z : 0.0f;

        float vAx = (rbA != null) ? rbA.velocity.x : 0.0f;
        float vAy = (rbA != null) ? rbA.velocity.y : 0.0f;
        float vAz = (rbA != null) ? rbA.velocity.z : 0.0f;

        float vRelN = (vBx - vAx) * m.normal.x
                    + (vBy - vAy) * m.normal.y
                    + (vBz - vAz) * m.normal.z;

        // B is over A, or A over B: the one above is held up.
        if (rbB != null && m.normal.y >  HOLDS_UP) rbB.isGrounded = true;
        if (rbA != null && m.normal.y < -HOLDS_UP) rbA.isGrounded = true;

        // Already separating — no impulse needed
        if (vRelN > 0.0f) return;

        // Coefficient of restitution — use the lesser of the two materials
        float e = 0.0f;
        if (rbA != null && rbB != null) {
            e = Math.min(rbA.restitution, rbB.restitution);
        } else if (rbA != null) {
            e = rbA.restitution;
        } else if (rbB != null) {
            e = rbB.restitution;
        }

        if (isConstant(rbA) || isConstant(rbB)) e = 0.0f;   // it would fall as fast, and bounce, for ever

        float j = -(1.0f + e) * vRelN / totalInvMass;

        float jx = m.normal.x * j;
        float jy = m.normal.y * j;
        float jz = m.normal.z * j;

        if (rbA != null && !rbA.isKinematic) {
            rbA.velocity.x -= jx * invMassA;
            rbA.velocity.y -= jy * invMassA;
            rbA.velocity.z -= jz * invMassA;
        }
        if (rbB != null && !rbB.isKinematic) {
            rbB.velocity.x += jx * invMassB;
            rbB.velocity.y += jy * invMassB;
            rbB.velocity.z += jz * invMassB;
        }

        // Friction: against how they slide on each other, at most until they no longer do.
        float slideX = (vBx - vAx) - vRelN * m.normal.x;
        float slideY = (vBy - vAy) - vRelN * m.normal.y;
        float slideZ = (vBz - vAz) - vRelN * m.normal.z;
        float slide = (float) Math.sqrt(slideX * slideX + slideY * slideY + slideZ * slideZ);
        if (slide < 1e-6f) return;
        float friction = rbA == null ? rbB.friction : rbB == null ? rbA.friction : Math.min(rbA.friction, rbB.friction);
        float held = Math.min(friction * j, slide / totalInvMass) / slide;
        if (invMassA > 0.0f) rbA.velocity.add(slideX * held * invMassA, slideY * held * invMassA, slideZ * held * invMassA);
        if (invMassB > 0.0f) rbB.velocity.sub(slideX * held * invMassB, slideY * held * invMassB, slideZ * held * invMassB);
    }

    /** Whether the step moves the entity: it is a body, and not a kinematic one. */
    private static boolean isMoved(Registry registry, int entity) {
        RigidbodyComponent body = registry.getComponent(entity, RigidbodyComponent.class);
        return body != null && !body.isKinematic && registry.hasComponent(entity, TransformComponent.class);
    }

    /**
     * Emit TRACE diagnostics every N steps. At 120 Hz this is approximately every 2.5 seconds.
     * TRACE is filtered by the default Logger level (DEBUG), so there is zero cost in production.
     */
    private static final int DIAGNOSTIC_INTERVAL = 300;

    // -------------------------------------------------------------------------
    // Update
    // -------------------------------------------------------------------------

    /** Creates the system with an empty 2-unit spatial hash grid. */
    public PhysicsSystem() {}

    /**
     * Runs one physics step over every entity, in the order listed on the class:
     * integrate forces, find candidate pairs, test them, push overlapping bodies apart
     * and bounce them.
     *
     * <p>Only entities with a {@link TransformComponent} and a {@link RigidbodyComponent}
     * move; kinematic ones are skipped. Only entities with a {@link TransformComponent}
     * and a {@link ColliderComponent} collide. A collider belongs to the nearest rigidbody at
     * or above it (see {@link EntityTree}), and does not collide with others of the same one;
     * with none, it acts as an immovable obstacle.</p>
     *
     * <p>A body inside another entity falls and bounces in the world, not in its parent's space:
     * it is carried when a script or the editor moves the parent, not when physics does. A
     * kinematic one is always carried.</p>
     *
     * @param registry       the ECS world to simulate
     * @param fixedDeltaTime the step length in seconds; keep it constant for stable results
     */
    public void update(Registry registry, float fixedDeltaTime) {
        step++;
        // Where everything is, before anything moves. (The next query reuses this one's list.)
        var placed = registry.getEntitiesWith(BODIES);
        for (int i = 0; i < placed.size(); i++) place(registry, placed.get(i));
        placed = registry.getEntitiesWith(COLLIDERS);
        for (int i = 0; i < placed.size(); i++) place(registry, placed.get(i));

        // =======================================================================
        // PHASE 1 — Force Integration (Semi-implicit Euler)
        // =======================================================================
        var dynamics = registry.getEntitiesWith(BODIES);

        for (int i = 0; i < dynamics.size(); i++) {
            int entity = dynamics.get(i);
            TransformComponent t  = place(registry, entity).at;
            RigidbodyComponent rb = registry.getComponent(entity, RigidbodyComponent.class);

            if (rb.isKinematic) continue;

            // v += a * dt, where a = F * (1/m) + g: gravity accelerates every body alike
            tempAcc.set(rb.netForce).mul(rb.getInverseMass());
            if (rb.getInverseMass() > 0.0f) tempAcc.add(GRAVITY);
            rb.velocity.add(tempAcc.mul(fixedDeltaTime));

            if (rb.gravity == GravityMode.VARIABLE) {
                rb.velocity.y *= Math.max(1.0f - rb.airResistance * fixedDeltaTime, 0.0f);
            } else if (rb.velocity.y < 0.0f && !rb.isGrounded && rb.getInverseMass() > 0.0f) {
                // On a floor it only leans on it, as in the other mode: at full speed it would sink in.
                rb.velocity.y = -rb.fallSpeed;
            }
            rb.isGrounded = false;   // until a contact of this step says so

            // x += v * dt
            t.position.add(tempMove.set(rb.velocity).mul(fixedDeltaTime));

            // Clear accumulated forces for next step
            rb.netForce.zero();
        }

        // =======================================================================
        // PHASE 2 — Broad Phase: Spatial Hash Grid
        //
        // Each collidable entity is inserted into all cells its AABB overlaps.
        // buildPairs() then returns only entity pairs that share at least one cell,
        // replacing the previous O(N²) exhaustive double loop.
        // =======================================================================
        var collidables = registry.getEntitiesWith(COLLIDERS);
        int N = collidables.size();

        // ---- Merged loop: reset collision flags + populate spatial hash grid ----
        // Combining these two operations into a single pass halves the number of
        // getComponent() calls for ColliderComponent from 2N to N.
        grid.clear();

        for (int i = 0; i < N; i++) {
            int entity = collidables.get(i);
            Place place = place(registry, entity);
            place.followBody();
            TransformComponent t = place.at;
            ColliderComponent  c = registry.getComponent(entity, ColliderComponent.class);

            // Clear last frame's contact flag
            c.isColliding = false;
            c.fit(t.scale);

            // World-space AABB centre = transform position + collider local offset
            float cx = t.position.x + c.offset.x;
            float cy = t.position.y + c.offset.y;
            float cz = t.position.z + c.offset.z;

            // Insert the world-space box that encloses the shape: the radius on every
            // axis for a sphere, the rotated corners' reach for an OBB.
            NarrowPhase.boundsHalfExtents(t, c, bounds);
            grid.insert(entity,
                cx - bounds.x, cy - bounds.y, cz - bounds.z,
                cx + bounds.x, cy + bounds.y, cz + bounds.z);
        }

        int[]  pairs      = grid.buildPairs();
        int    pairCount  = grid.getPairCount();

        // =======================================================================
        // PHASE 3 — Narrow Phase + Impulse Resolution
        //
        // For each candidate pair supplied by the broad phase:
        //   a) Lease a manifold (reusing POOL[0] every iteration via releaseFrame() at top)
        //   b) Run the precise shape test (AABB/Sphere SAT via NarrowPhase)
        //   c) Apply Baumgarte positional correction to bleed out penetration
        //   d) Apply impulse-based velocity projection using the restitution coefficient
        //
        // Manifold reuse strategy:
        //   releaseFrame() is called at the START of each iteration, not once before
        //   the loop. This keeps pool cursor pinned at 0 — a single manifold object is
        //   reused on every iteration, so pool exhaustion is impossible regardless of
        //   how many broadphase candidates there are.
        // =======================================================================

        for (int p = 0; p < pairCount; p++) {
            // Reset pool cursor to reuse POOL[0] this iteration.
            // The manifold is fully consumed before the next iteration begins.
            CollisionManifold.releaseFrame();
            int entA = pairs[p * 2];
            int entB = pairs[p * 2 + 1];

            Place placeA = place(registry, entA), placeB = place(registry, entB);
            if (areOne(registry, placeA, placeB)) continue;
            placeA.followBody();   // which an earlier pair may have pushed
            placeB.followBody();

            TransformComponent  tA  = placeA.at;
            ColliderComponent   cA  = registry.getComponent(entA, ColliderComponent.class);
            RigidbodyComponent  rbA = placeA.rigidbody;

            TransformComponent  tB  = placeB.at;
            ColliderComponent   cB  = registry.getComponent(entB, ColliderComponent.class);
            RigidbodyComponent  rbB = placeB.rigidbody;

            float invMassA = (rbA != null) ? rbA.getInverseMass() : 0.0f;
            float invMassB = (rbB != null) ? rbB.getInverseMass() : 0.0f;

            // Both kinematic (invMass = 0) → immovable walls/floors on both sides → skip entirely
            if (invMassA == 0.0f && invMassB == 0.0f) continue;

            // --- Narrow Phase: precise AABB / Sphere shape test ---
            // lease() always returns POOL[0] because releaseFrame() was called above.
            CollisionManifold m = CollisionManifold.lease();
            if (!NarrowPhase.test(entA, tA, cA, entB, tB, cB, m)) continue;

            resolve(m, placeA, cA, invMassA, placeB, cB, invMassB);
        }

        if (registry.isGroundSolid()) {
            for (int i = 0; i < N; i++) meetGround(registry, collidables.get(i));
        }

        // Bodies inside other entities: their transforms say the new place from the parent.
        dynamics = registry.getEntitiesWith(BODIES);
        for (int i = 0; i < dynamics.size(); i++) {
            if (isMoved(registry, dynamics.get(i))) writeBack(registry, dynamics.get(i));
        }

        // =======================================================================
        // PHASE 4 — Periodic Diagnostics (TRACE level — filtered in production)
        //
        // Emits one log line every DIAGNOSTIC_INTERVAL steps showing entity count,
        // candidate pair count, and grid load factors. Helps catch hash table saturation
        // before it silently degrades collision quality.
        // Stack-trace capture inside Logger is triggered only at TRACE priority;
        // at the default DEBUG level this block is a single integer comparison.
        // =======================================================================
        if (++stepCount % DIAGNOSTIC_INTERVAL == 0) {
            Logger.trace(Logger.System.CORE,
                "[Physics] step=%d collidables=%d broadPairs=%d cellLoad=%.2f pairLoad=%.2f",
                stepCount, N, pairCount,
                grid.cellTableLoad(), grid.pairSetLoad());
        }
    }
}
