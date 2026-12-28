package com.aengine.ecs.systems;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** The physics of entities inside entities: a body is what its colliders say, wherever in the tree it is. */
class PhysicsParentTest {

    private static final float STEP = 1 / 60f;

    private final Registry registry = new Registry();
    private final PhysicsSystem physics = new PhysicsSystem();

    private int entity(int parent, float x, float y, float z, Object... components) {
        int id = registry.createEntity();
        assertTrue(EntityTree.put(registry, id, parent));
        registry.addComponent(id, new TransformComponent(new Vector3f(x, y, z)));
        for (Object c : components) registry.addComponent(id, c);
        return id;
    }

    private static ColliderComponent box(float x, float y, float z) { return new ColliderComponent(ColliderType.AABB, x, y, z); }
    private static ColliderComponent ball(float radius) { return new ColliderComponent(ColliderType.SPHERE, radius, radius, radius); }
    private static RigidbodyComponent kinematic() {
        RigidbodyComponent body = new RigidbodyComponent();
        body.isKinematic = true;
        return body;
    }

    private void floor() { entity(EntityTree.NONE, 0, -1, 0, box(50, 1, 50)); }
    private void steps(int count) { for (int i = 0; i < count; i++) physics.update(registry, STEP); }
    private TransformComponent transform(int id) { return registry.getComponent(id, TransformComponent.class); }
    private Vector3f at(int id) { return EntityTree.world(registry, id, new Matrix4f()).getTranslation(new Vector3f()); }

    @Test
    void aWheelsColliderHoldsTheCarUp() {
        floor();
        int car = entity(EntityTree.NONE, 0, 3, 0, new RigidbodyComponent());
        int wheel = entity(car, 0, -1, 0, ball(0.5f));
        steps(600);
        assertEquals(1.5f, at(car).y, 0.05f);
        assertEquals(0.5f, at(wheel).y, 0.05f);
        assertEquals(-1, transform(wheel).position.y, "the wheel is where it was in the car");
    }

    @Test
    void aBodyDoesNotCollideWithItsOwnParts() {
        int car = entity(EntityTree.NONE, 0, 0, 0, new RigidbodyComponent(), box(1, 1, 1));
        entity(car, 0.5f, 0, 0, ball(1));
        entity(car, 0.7f, 0, 0, ball(1));
        steps(60);
        assertEquals(0, at(car).x);
        assertEquals(0, at(car).z);
        assertFalse(registry.getComponent(car, ColliderComponent.class).isColliding);
    }

    @Test
    void aFallingBodyInsideAnotherFallsStraight() {
        int parent = entity(EntityTree.NONE, 5, 0, 0);
        transform(parent).rotation.set(0, 0, 90);
        transform(parent).scale.set(2);
        int body = entity(parent, 1, 1, 1, new RigidbodyComponent());
        Vector3f before = at(body);
        steps(60);
        assertEquals(before.x, at(body).x, 1e-4f);
        assertEquals(before.z, at(body).z, 1e-4f);
        assertTrue(at(body).y < before.y - 4, "it fell " + (before.y - at(body).y));
    }

    @Test
    void aBodyIsNotCarriedByWhatPhysicsDoesToItsParent() {
        int parent = entity(EntityTree.NONE, 0, 100, 0, new RigidbodyComponent());
        int child = entity(parent, 3, 0, 0, new RigidbodyComponent());
        int grandchild = entity(child, 3, 0, 0, new RigidbodyComponent());
        int alone = entity(EntityTree.NONE, 9, 100, 0, new RigidbodyComponent());
        steps(120);
        for (int id : new int[] {parent, child, grandchild}) assertEquals(at(alone).y, at(id).y, 1e-3f);
        transform(parent).position.x += 10;
        steps(1);
        assertEquals(13, at(child).x, 1e-3f, "but whoever moves the parent moves it");
    }

    @Test
    void aColliderWhoseBodyWasRemovedStandsStill() {
        int car = entity(EntityTree.NONE, 0, 1, 0, new RigidbodyComponent());
        int part = entity(car, 0, 0, 0, box(1, 1, 1));
        int ball = entity(EntityTree.NONE, 0, 4, 0, new RigidbodyComponent(), ball(0.5f));
        registry.removeComponent(car, RigidbodyComponent.class);
        steps(300);
        assertEquals(1, at(part).y);
        assertEquals(2.5f, at(ball).y, 0.05f);
    }

    @Test
    void aKinematicBodysPartsPushAndAreNotPushed() {
        int lift = entity(EntityTree.NONE, 0, 0, 0, kinematic());
        int plate = entity(lift, 0, 0, 0, box(2, 0.5f, 2));
        int ball = entity(EntityTree.NONE, 0, 1.2f, 0, new RigidbodyComponent(), ball(0.5f));
        for (int i = 0; i < 120; i++) {
            transform(lift).position.y += 0.01f;
            steps(1);
        }
        assertEquals(1.2f, at(plate).y, 1e-4f);
        assertTrue(at(ball).y > 2, "it is at " + at(ball).y);
    }

    /** Or a door would push the car it is on, and never stop. */
    @Test
    void aKinematicPartDoesNotPushTheBodyThatCarriesIt() {
        int car = entity(EntityTree.NONE, 0, 0, 0, new RigidbodyComponent(), box(1, 1, 1));
        int door = entity(car, 0.9f, 0, 0, kinematic(), box(0.2f, 1, 1));
        steps(60);
        assertEquals(0, at(car).x);
        assertEquals(0.9f, at(door).x, 1e-5f);
        assertEquals(at(car).y, at(door).y, 1e-5f);
    }

    /** The angles its matrix gives back jump at 90 degrees; the box they turn must not. */
    @Test
    void aParentTurningPast90DegreesDoesNotJump() {
        int parent = entity(EntityTree.NONE, 0, 0, 0);
        entity(parent, 0, 0, 0, new ColliderComponent(ColliderType.OBB, 2, 0.5f, 0.5f));
        for (float turn = 0; turn < 360; turn += 1) {
            transform(parent).rotation.set(0, turn, 0);
            double c = Math.cos(Math.toRadians(turn)), s = -Math.sin(Math.toRadians(turn));
            int on = entity(EntityTree.NONE, (float) c * 1.9f, 0, (float) s * 1.9f, kinematicTrigger(), new RigidbodyComponent());
            int off = entity(EntityTree.NONE, (float) -s * 1.5f, 0, (float) c * 1.5f, kinematicTrigger(), new RigidbodyComponent());
            steps(1);
            assertTrue(registry.getComponent(on, ColliderComponent.class).isColliding, "at " + turn);
            assertFalse(registry.getComponent(off, ColliderComponent.class).isColliding, "at " + turn);
            registry.destroyEntity(on);
            registry.destroyEntity(off);
        }
    }

    private static ColliderComponent kinematicTrigger() {
        ColliderComponent small = ball(0.1f);
        small.isTrigger = true;
        return small;
    }

    @Test
    void aStepThatFailsLeavesTheNextOneRight() {
        floor();
        int car = entity(EntityTree.NONE, 0, 3, 0, new RigidbodyComponent());
        entity(car, 0, -1, 0, ball(0.5f));
        int broken = entity(EntityTree.NONE, 0, 0.2f, 0, new ColliderComponent(null));
        assertThrows(RuntimeException.class, () -> steps(200));
        registry.destroyEntity(broken);
        steps(600);
        assertEquals(1.5f, at(car).y, 0.05f);
    }

    @Test
    void aStepAllocatesNothing() {
        floor();
        for (int i = 0; i < 20; i++) {
            int car = entity(EntityTree.NONE, i * 5 - 40, 1.5f, 0, new RigidbodyComponent());
            transform(car).rotation.set(0, 30, 0);
            entity(car, 0, -1, 0, ball(0.5f));
            entity(car, 0, 5, 0, ball(0.5f), new RigidbodyComponent());
        }
        steps(3000);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        steps(1000);
        long each = (threads.getCurrentThreadAllocatedBytes() - before) / 1000;
        assertEquals(0, each);
    }

    /** Bodies and boxes with no parent, to the bit: the sum is that of the code before there were parents. */
    @Test
    void withoutParentsNothingChanged() {
        floor();
        Random random = new Random(7);
        int[] bodies = new int[40];
        for (int i = 0; i < bodies.length; i++) {
            RigidbodyComponent body = new RigidbodyComponent();
            body.restitution = random.nextFloat();
            body.mass = random.nextFloat(0.5f, 4);
            body.isKinematic = i % 9 == 0;
            ColliderType type = ColliderType.values()[i % ColliderType.values().length];
            bodies[i] = entity(EntityTree.NONE, random.nextFloat(-3, 3), random.nextFloat(1, 12), random.nextFloat(-3, 3), body,
                new ColliderComponent(type, random.nextFloat(0.3f, 0.8f), random.nextFloat(0.3f, 0.8f), random.nextFloat(0.3f, 0.8f)));
            transform(bodies[i]).rotation.set(random.nextFloat(360), random.nextFloat(360), random.nextFloat(360));
        }
        steps(300);
        long sum = 17;
        for (int id : bodies) {
            Vector3f p = transform(id).position;
            sum = 31 * (31 * (31 * sum + Float.floatToIntBits(p.x)) + Float.floatToIntBits(p.y)) + Float.floatToIntBits(p.z);
        }
        assertEquals(7433372740764403461L, sum);
    }
}
