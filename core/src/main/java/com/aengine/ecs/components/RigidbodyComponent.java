package com.aengine.ecs.components;

import com.aengine.ecs.Editable;
import org.joml.Vector3f;

/**
 * HARDWARE CONTEXT: ECS RIGIDBODY MEMORY BLOCK
 * Governs the kinetic and dynamic state of an entity.
 * Decoupled from the Collider to allow weightless triggers or mass-driven physics objects.
 */
public class RigidbodyComponent {

    /** Current velocity in world units per second. The physics system moves the transform by it every step. */
    public final Vector3f velocity = new Vector3f(0.0f, 0.0f, 0.0f);
    /**
     * Forces accumulated since the last physics step, without gravity. Add to it through
     * {@link #applyForce(Vector3f)}; the physics system turns it into acceleration and then
     * clears it.
     */
    public final Vector3f netForce = new Vector3f(0.0f, 0.0f, 0.0f);

    /** Mass; a value of zero or below behaves like an immovable body (see {@link #getInverseMass()}). */
    @Editable(label = "Mass", min = 0)
    public float mass = 1.0f;

    /** Bounciness factor (0.0 = lead block, 1.0 = super bouncy rubber ball). */
    @Editable(label = "Bounciness", min = 0, max = 1)
    public float restitution = 0.0f;

    /**
     * How much what it touches holds it back as it slides, against what presses the two together:
     * on a floor it loses {@code friction * 9.81} units per second, each second. It does nothing
     * in the air. Of two bodies that touch, the smaller friction counts.
     */
    @Editable(label = "Friction", min = 0)
    public float friction = 0.2f;

    /** If true, the object ignores gravity and forces (acts as an immovable wall/floor). */
    @Editable(label = "Kinematic")
    public boolean isKinematic = false;

    /** Whether it falls faster and faster, or at one speed. */
    @Editable(label = "Gravity")
    public GravityMode gravity = GravityMode.VARIABLE;

    /**
     * In {@link GravityMode#VARIABLE}: how much the air holds back what falls or rises, and only
     * that way: sideways it does nothing. It falls no faster than about {@code 9.81 / airResistance}.
     */
    @Editable(label = "Air resistance", min = 0)
    public float airResistance = 0.2f;

    /**
     * In {@link GravityMode#CONSTANT}: how many units it falls per second. What pushes it up still
     * does: it slows down as it rises, and then falls at this speed.
     */
    @Editable(label = "Fall speed", min = 0)
    public float fallSpeed = 10.0f;

    /** Whether something held it up in the last physics step. The physics system says it; not saved. */
    public boolean isGrounded = false;

    /** Creates a dynamic body at rest with a mass of 1 and default friction. */
    public RigidbodyComponent() {}

    /**
     * Cache-friendly helper for physics formulas.
     * Kinematic objects are treated as having infinite mass (inverse mass = 0).
     *
     * @return {@code 1 / mass}, or {@code 0} if the body is kinematic or its mass is not positive
     */
    public float getInverseMass() {
        if (isKinematic || mass <= 0.0f) {
            return 0.0f;
        }
        return 1.0f / mass;
    }

    /**
     * Applies a continuous force vector to the entity.
     * The force lasts for one physics step only; call again every step to keep pushing.
     * Ignored on kinematic bodies.
     *
     * @param force the force to add; the vector is read, not kept
     */
    public void applyForce(Vector3f force) {
        if (!isKinematic) {
            this.netForce.add(force);
        }
    }
}
