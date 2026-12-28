package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import org.junit.jupiter.api.Test;

/** Components put on an entity and taken off it. */
class ComponentLifeEditTest {

    private final Registry registry = new Registry();
    private final int cube = EntityFactory.createCube(registry, 0, 0, 0);

    @Test
    void aComponentRemovedComesBackWithItsValues() {
        ComponentLifeEdit.add(registry, cube, RigidbodyComponent.class);
        registry.getComponent(cube, RigidbodyComponent.class).mass = 7;
        ComponentLifeEdit edit = ComponentLifeEdit.remove(registry, cube, RigidbodyComponent.class);
        assertFalse(registry.hasComponent(cube, RigidbodyComponent.class));
        edit.undo();
        assertEquals(7, registry.getComponent(cube, RigidbodyComponent.class).mass);
        edit.redo();
        assertFalse(registry.hasComponent(cube, RigidbodyComponent.class));
    }

    @Test
    void anAdditionIsUndoneAndRedone() {
        ComponentLifeEdit edit = ComponentLifeEdit.add(registry, cube, RigidbodyComponent.class);
        edit.undo();
        assertFalse(registry.hasComponent(cube, RigidbodyComponent.class));
        edit.redo();
        assertTrue(registry.hasComponent(cube, RigidbodyComponent.class));
    }

    @Test
    void aComponentIsNotAddedTwice() {
        TransformComponent own = registry.getComponent(cube, TransformComponent.class);
        assertNull(ComponentLifeEdit.add(registry, cube, TransformComponent.class));
        assertSame(own, registry.getComponent(cube, TransformComponent.class));
    }

    @Test
    void theTransformAndTheNameAreNotRemoved() {
        assertNull(ComponentLifeEdit.remove(registry, cube, TransformComponent.class));
        assertNull(ComponentLifeEdit.remove(registry, cube, NameComponent.class));
        assertNull(ComponentLifeEdit.remove(registry, cube, RigidbodyComponent.class), "it has none");
        assertTrue(registry.hasComponent(cube, TransformComponent.class));
    }
}
