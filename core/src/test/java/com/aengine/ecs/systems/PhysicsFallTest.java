package com.aengine.ecs.systems;

import org.joml.Vector3f;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.GravityMode;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentRegistry;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How bodies fall, and what a force does to them. */
class PhysicsFallTest {

    private static final float STEP = 1 / 60f;

    private final Registry registry = new Registry();
    private final PhysicsSystem physics = new PhysicsSystem();

    private int body(float mass) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(new Vector3f()));
        RigidbodyComponent body = new RigidbodyComponent();
        body.mass = mass;
        body.airResistance = 0;
        registry.addComponent(e, body);
        return e;
    }

    private Vector3f velocity(int e) { return registry.getComponent(e, RigidbodyComponent.class).velocity; }

    @Test
    void whateverTheMassAllFallAlike() {
        int light = body(0.1f), one = body(1), heavy = body(500);
        for (int i = 0; i < 60; i++) physics.update(registry, STEP);
        assertEquals(-9.81f, velocity(one).y, 1e-3f);
        assertEquals(-9.81f, velocity(light).y, 1e-3f);
        assertEquals(-9.81f, velocity(heavy).y, 1e-3f);
    }

    @Test
    void aForceMovesTheHeavierLess() {
        int one = body(1), ten = body(10);
        for (int e : new int[] { one, ten }) registry.getComponent(e, RigidbodyComponent.class).applyForce(new Vector3f(60, 0, 0));
        physics.update(registry, STEP);
        assertEquals(1.0f, velocity(one).x, 1e-4f);
        assertEquals(0.1f, velocity(ten).x, 1e-4f);
        physics.update(registry, STEP);
        assertEquals(1.0f, velocity(one).x, 1e-4f, "it lasts one step");
    }

    @Test
    void theAirSlowsTheFallAndNothingElse() {
        int feather = body(1);
        rigidbody(feather).airResistance = 2;
        velocity(feather).set(3, 0, -4);
        steps(1200);
        assertEquals(-9.81f / 2, velocity(feather).y, 0.2f, "no faster than gravity over the air's resistance");
        assertEquals(3, velocity(feather).x, "sideways it goes on as it was");
        assertEquals(-4, velocity(feather).z);
    }

    @Test
    void inConstantGravityItFallsAtOneSpeedFromTheStart() {
        int leaf = constant(4);
        rigidbody(leaf).airResistance = 5;   // counts for nothing here
        rigidbody(leaf).friction = 5;
        velocity(leaf).x = 2;
        steps(60);
        assertEquals(-4, position(leaf).y, 1e-3f, "a second at 4 units per second");
        assertEquals(2, position(leaf).x, 1e-3f);
        steps(600);
        assertEquals(-4, velocity(leaf).y);
    }

    @Test
    void whatIsThrownUpInConstantGravityRisesAndComesDown() {
        int ball = constant(4);
        velocity(ball).y = 9.81f;
        steps(30);
        assertEquals(9.81f / 2, velocity(ball).y, 0.01f, "it slows as it rises");
        steps(60);
        assertEquals(-4, velocity(ball).y);
    }

    @Test
    void itRestsOnTheFloorInEitherGravity() {
        floor();
        for (GravityMode gravity : GravityMode.values()) {
            int box = body(3);
            rigidbody(box).gravity = gravity;
            rigidbody(box).fallSpeed = 20;
            rigidbody(box).restitution = gravity == GravityMode.CONSTANT ? 0.8f : 0;
            registry.addComponent(box, box());
            position(box).y = 5;
            steps(600);
            float lowest = Float.MAX_VALUE, highest = -Float.MAX_VALUE;
            for (int i = 0; i < 300; i++) {
                steps(1);
                lowest = Math.min(lowest, position(box).y);
                highest = Math.max(highest, position(box).y);
            }
            assertEquals(0.5f, lowest, 0.02f, gravity + " sinks in the floor");
            assertEquals(0.5f, highest, 0.02f, gravity + " jumps on the floor");
            assertTrue(rigidbody(box).isGrounded);
            registry.destroyEntity(box);
        }
    }

    @Test
    void pastTheEdgeOfTheFloorItFallsAgain() {
        floor();
        int box = constant(4);
        registry.addComponent(box, box());
        position(box).set(0, 0.5f, 0);
        steps(10);
        assertTrue(rigidbody(box).isGrounded);
        position(box).x = 100;
        steps(3);
        assertFalse(rigidbody(box).isGrounded);
        assertEquals(-4, velocity(box).y);
    }

    @Test
    void frictionStopsWhatSlidesOnTheFloorAndNotWhatFlies() {
        floor();
        int slow = sliding(0.5f, 0), fast = sliding(0, 10), flying = sliding(0.5f, 20);
        position(flying).y = 500;
        steps(30);
        assertEquals(5 - 0.5f * 9.81f * 0.5f, velocity(slow).x, 0.15f, "friction times gravity, each second");
        assertEquals(5, velocity(fast).x, "a floor without friction");
        assertEquals(5, velocity(flying).x);
        steps(60);
        assertEquals(0, velocity(slow).x, 1e-4f, "stopped, and not going back");
    }

    @Test
    void frictionDoesNotDependOnTheMass() {
        floor();
        int light = sliding(0.3f, 0), heavy = sliding(0.3f, 10);
        rigidbody(heavy).mass = 50;
        steps(30);
        assertEquals(velocity(light).x, velocity(heavy).x, 1e-3f);
        assertTrue(velocity(light).x < 4.5f);
    }

    @Test
    void aFittedColliderIsAsLargeAsItsObject() {
        fitted(new Vector3f(0, -0.5f, 0), new Vector3f(), new Vector3f(20, 1, -20));
        int middle = falling(0), nearTheEdge = falling(9.5f), past = falling(12);
        steps(300);
        assertEquals(1, position(middle).y, 0.02f);
        assertEquals(1, position(nearTheEdge).y, 0.02f);
        assertTrue(position(past).y < -10);
    }

    @Test
    void aFittedColliderTurnsWithItsObject() {
        fitted(new Vector3f(0, -0.5f, 0), new Vector3f(), new Vector3f(20, 1, 20));
        int box = fitted(new Vector3f(0, 4, 0), new Vector3f(0, 0, 45), new Vector3f(1));
        registry.addComponent(box, new RigidbodyComponent());
        steps(300);
        assertEquals(Math.sqrt(0.5), position(box).y, 0.02f, "it rests on its edge");
    }

    @Test
    void aFittedColliderInsideAScaledEntityIsAsLargeAsItLooks() {
        int parent = registry.createEntity();
        registry.addComponent(parent, new TransformComponent(new Vector3f(0, -5, 0), new Vector3f(), new Vector3f(10, 10, 10)));
        int floor = fitted(new Vector3f(0, 0.4f, 0), new Vector3f(), new Vector3f(2, 0.2f, 2));
        assertTrue(EntityTree.put(registry, floor, parent));
        registry.getComponent(floor, TransformComponent.class).position.set(0, 0.4f, 0);
        registry.getComponent(floor, TransformComponent.class).scale.set(2, 0.2f, 2);
        int box = falling(9);
        steps(300);
        assertEquals(1, position(box).y, 0.02f);
    }

    @Test
    void aFittedBallHasItsObjectsLargestSide() {
        ColliderComponent ball = new ColliderComponent(ColliderType.SPHERE);
        ball.fit(new Vector3f(4, 4, 4));
        assertEquals(0.5f, ball.getRadius(), "not fitted, it is as the user set it");
        ball.fitted = true;
        ball.fit(new Vector3f(1, -4, 2));
        assertEquals(2, ball.getRadius());
    }

    private int falling(float x) {
        int e = fitted(new Vector3f(x, 5, 0), new Vector3f(), new Vector3f(2, 2, 2));
        registry.addComponent(e, new RigidbodyComponent());
        return e;
    }

    private int fitted(Vector3f at, Vector3f turned, Vector3f scale) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(at, turned, scale));
        registry.addComponent(e, ComponentRegistry.engine().create(ColliderComponent.class));   // as the user adds one
        return e;
    }

    private RigidbodyComponent rigidbody(int e) { return registry.getComponent(e, RigidbodyComponent.class); }
    private Vector3f position(int e) { return registry.getComponent(e, TransformComponent.class).position; }
    private void steps(int count) { for (int i = 0; i < count; i++) physics.update(registry, STEP); }
    private static ColliderComponent box() { return new ColliderComponent(ColliderType.AABB, 0.5f, 0.5f, 0.5f); }

    private int constant(float speed) {
        int e = body(1);
        rigidbody(e).gravity = GravityMode.CONSTANT;
        rigidbody(e).fallSpeed = speed;
        return e;
    }

    /** A box on the floor going to +X at 5 units per second. */
    private int sliding(float friction, float z) {
        int e = body(1);
        registry.addComponent(e, box());
        rigidbody(e).friction = friction;
        position(e).set(0, 0.5f, z);
        velocity(e).x = 5;
        return e;
    }

    private void floor() {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(new Vector3f(0, -1, 0)));
        registry.addComponent(e, new ColliderComponent(ColliderType.AABB, 50, 1, 50));
    }

    @Test
    void withoutMassNothingMovesIt() {
        int fixed = body(0);
        for (int i = 0; i < 60; i++) physics.update(registry, STEP);
        assertEquals(new Vector3f(), velocity(fixed));
    }
}
