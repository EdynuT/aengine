package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Entities created and deleted, undone and redone, under the IDs they had. */
class EntityLifeEditTest {

    private final Registry registry = new Registry();
    private final UndoHistory history = new UndoHistory(new Object());

    @AfterEach
    void forgetSelection() { EditorState.deselect(); }

    @Test
    void aCreationIsUndoneAndRedoneUnderTheSameId() {
        int cube = EntityFactory.createCube(registry, 1, 2, 3);
        history.record(EntityLifeEdit.created(registry, cube));

        history.undo();
        assertFalse(registry.isAlive(cube));
        history.redo();
        assertTrue(registry.isAlive(cube));
        assertEquals(new Vector3f(1, 2, 3), registry.getComponent(cube, TransformComponent.class).position);
        assertNotNull(registry.getComponent(cube, MeshComponent.class));
    }

    @Test
    void aDeletedEntityComesBackWithItsComponentsAndSelectionIsDropped() {
        int cube = EntityFactory.createCube(registry, 0, 0, 0);
        EditorState.select(cube);
        history.record(EntityLifeEdit.delete(registry, cube));
        assertFalse(registry.isAlive(cube));
        assertEquals(-1, EditorState.getSelectedEntity());

        history.undo();
        assertTrue(registry.isAlive(cube));
        assertNotNull(registry.getComponent(cube, MeshComponent.class));
    }

    @Test
    void anOlderEditStillFindsItsEntityAfterADeleteIsUndone() {
        int cube = EntityFactory.createCube(registry, 0, 0, 0);
        history.record(EntityLifeEdit.created(registry, cube));
        TransformComponent t = registry.getComponent(cube, TransformComponent.class);
        t.position.set(5, 0, 0);
        history.record(new MoveEntityEdit(registry, cube, new Vector3f(), t.position));
        history.record(EntityLifeEdit.delete(registry, cube));

        // Something else is created meanwhile, and undone: it took the freed ID.
        int other = EntityFactory.createCube(registry, 9, 9, 9);
        assertEquals(cube, other);
        history.record(EntityLifeEdit.created(registry, other));
        history.undo();

        history.undo();   // the delete
        history.undo();   // the move
        assertEquals(new Vector3f(0, 0, 0), registry.getComponent(cube, TransformComponent.class).position);
        history.undo();   // the creation
        assertFalse(registry.isAlive(cube));
        history.redo();
        history.redo();
        assertEquals(new Vector3f(5, 0, 0), registry.getComponent(cube, TransformComponent.class).position);
    }

    @Test
    void anIdInUseIsNotRestored() {
        int a = registry.createEntity();
        assertFalse(registry.restoreEntity(a), "alive");
        registry.destroyEntity(a);
        assertTrue(registry.restoreEntity(a));
        assertFalse(registry.restoreEntity(99), "never handed out");
    }
}
