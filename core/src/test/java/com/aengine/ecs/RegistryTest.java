package com.aengine.ecs;

import com.aengine.ecs.components.TransformComponent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Entity IDs: created, destroyed and handed out again. */
class RegistryTest {

    @Test
    void destroyingAnEntityTwiceDoesNotHandItsIdOutTwice() {
        // KNOWN_ISSUES #6
        Registry registry = new Registry();
        int a = registry.createEntity();
        registry.destroyEntity(a);
        registry.destroyEntity(a);
        int first = registry.createEntity();
        int second = registry.createEntity();
        assertNotEquals(first, second);
        assertEquals(2, registry.getEntityCount());
    }

    @Test
    void destroyingAnIdThatWasNeverCreatedIsIgnored() {
        Registry registry = new Registry();
        registry.destroyEntity(42);
        assertEquals(0, registry.createEntity(), "42 was not queued for reuse");
        assertEquals(1, registry.getEntityCount());
    }

    @Test
    void aDestroyedIdIsReused() {
        Registry registry = new Registry();
        int a = registry.createEntity();
        registry.createEntity();
        registry.destroyEntity(a);
        assertEquals(a, registry.createEntity());
    }

    @Test
    void theLowestDestroyedIdIsReusedFirst() {
        Registry registry = new Registry();
        int a = registry.createEntity(), b = registry.createEntity(), c = registry.createEntity();
        registry.destroyEntity(a);
        registry.destroyEntity(b);
        registry.destroyEntity(c);
        assertEquals(a, registry.createEntity());
        assertEquals(b, registry.createEntity());
        assertEquals(c, registry.createEntity());
    }

    @Test
    void whatIsNoEntityHasNoComponents() {
        Registry registry = new Registry();
        registry.addComponent(registry.createEntity(), new TransformComponent());
        assertNull(registry.getComponent(EntityTree.NONE, TransformComponent.class));
        assertFalse(registry.hasComponent(EntityTree.NONE, TransformComponent.class));
        registry.removeComponent(EntityTree.NONE, TransformComponent.class);
        assertEquals(EntityTree.NONE, EntityTree.parentOf(registry, EntityTree.NONE));
    }
}
