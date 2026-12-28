package com.aengine.ecs.components;

import com.aengine.ecs.Editable;
import org.joml.Vector3f;

/**
 * HARDWARE CONTEXT: ECS COLLIDER MEMORY BLOCK
 * Contiguous data structure tracking collision shape types, spatial offsets, and hit states.
 * Aligned with JOML vectors for cache-friendly transformation pipelines.
 */
public class ColliderComponent {

    /** The collision shape. */
    @Editable(label = "Type")
    public ColliderType type;

    /**
     * Extents/Size: For AABB/OBB represents half the size (half-extents). For SPHERE, x is the radius.
     * The default of 0.5 on every axis is a 1x1x1 box. Not multiplied by the transform's scale. While {@link #fitted}, it is set from the object.
     */
    @Editable(label = "Size", min = 0, setBy = "fitted")
    public final Vector3f size = new Vector3f(0.5f, 0.5f, 0.5f);

    /**
     * Whether {@link #size} follows the object: its mesh or sprite, with its scale. Off in one read
     * from a file that does not say, and on in one the user adds.
     */
    @Editable(label = "Fitted to the object")
    public boolean fitted = false;

    /** Local Offset: Allows shifting the hitbox relative to the entity's Transform center. */
    @Editable(label = "Offset")
    public final Vector3f offset = new Vector3f(0.0f, 0.0f, 0.0f);

    /** Trigger configuration (If true, detects intersection but does not apply physical response). */
    @Editable(label = "Trigger")
    public boolean isTrigger = false;

    /**
     * Runtime state tracking: {@code true} if this collider touched another one during the
     * last physics step. Written by the physics system every step; pairs where neither
     * side can move are not tested, so a static collider touching only static colliders
     * stays {@code false}.
     */
    public boolean isColliding = false;

    /**
     * Creates a box ({@link ColliderType#AABB}) with the default size: what a scene file's
     * collider starts as before its fields are read.
     */
    public ColliderComponent() {
        this(ColliderType.AABB);
    }

    /**
     * Creates a collider of the given shape with the default size (half-extents of 0.5).
     *
     * @param type the collision shape
     */
    public ColliderComponent(ColliderType type) {
        this.type = type;
    }

    /**
     * Creates a collider of the given shape and size.
     *
     * @param type the collision shape
     * @param sx   half-extent on X, or the radius for {@link ColliderType#SPHERE}
     * @param sy   half-extent on Y (ignored by spheres)
     * @param sz   half-extent on Z (ignored by spheres)
     */
    public ColliderComponent(ColliderType type, float sx, float sy, float sz) {
        this.type = type;
        this.size.set(sx, sy, sz);
    }

    /**
     * If it is {@link #fitted}, takes the size of its object; if not, does nothing. Every mesh and
     * sprite there is comes from a unit cube or square, so that is its scale. A sphere takes the
     * largest side.
     *
     * @param scale the object's scale in the world
     */
    public void fit(Vector3f scale) {
        if (!fitted) return;
        size.set(scale).absolute().mul(0.5f);
        if (type == ColliderType.SPHERE) size.set(Math.max(size.x, Math.max(size.y, size.z)));
    }

    /**
     * Returns the sphere radius, which is stored in {@code size.x}.
     *
     * @return {@code size.x}
     */
    public float getRadius() {
        return size.x; // Convenience for Bounding Spheres
    }
}
