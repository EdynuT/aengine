package com.aengine.ecs.systems;

import org.joml.Vector3f;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The scene's own ground: bodies stop on it wherever they fall. */
class PhysicsGroundTest {

    private final Registry registry = new Registry();
    private final PhysicsSystem physics = new PhysicsSystem();

    private Vector3f falling(ColliderType type, float x, float y, float z) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(new Vector3f(x, y, z)));
        registry.addComponent(e, new ColliderComponent(type));
        registry.addComponent(e, new RigidbodyComponent());
        return registry.getComponent(e, TransformComponent.class).position;
    }

    private void seconds(int count) { for (int i = 0; i < count * 60; i++) physics.update(registry, 1 / 60f); }

    @ParameterizedTest
    @EnumSource(ColliderType.class)
    void aBodyStopsOnItHoweverFarOut(ColliderType type) {
        registry.setGroundSolid(true);
        Vector3f near = falling(type, 0, 3, 0), far = falling(type, 4000, 3, -7000);
        seconds(6);
        assertEquals(Registry.GROUND_Y + 0.5f, near.y, 0.05f);
        assertEquals(Registry.GROUND_Y + 0.5f, far.y, 0.05f);
        assertEquals(4000, far.x, 0.01f);
    }

    @Test
    void aFastOneDoesNotGoThrough() {
        registry.setGroundSolid(true);
        Vector3f fast = falling(ColliderType.AABB, 0, 400, 0);
        for (int i = 0; i < 1200; i++) {
            physics.update(registry, 1 / 60f);
            assertTrue(fast.y > Registry.GROUND_Y - 3, "it is stopped where it landed");
        }
        assertEquals(Registry.GROUND_Y + 0.5f, fast.y, 0.05f);
    }

    @Test
    void withoutItTheyFallForEver() {
        Vector3f falls = falling(ColliderType.AABB, 0, 3, 0);
        seconds(3);
        assertTrue(falls.y < -20);
    }
}
