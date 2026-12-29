package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.UnknownComponents;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentRegistry;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Entities created and deleted, undone and redone, under the IDs they had. */
class EntityLifeEditTest {

    private final Registry registry = new Registry();
    private final UndoHistory history = new UndoHistory(new Object());

    @AfterEach
    void forgetSelection() { EditorState.deselect(); }

    /** What is made or added without a texture looks the same, and a file that gives no colour still means white. */
    @Test
    void whatHasNoTextureStartsInOneGrey() {
        Registry made = new Registry();
        assertEquals(SpriteComponent.UNTEXTURED, made.getComponent(EntityFactory.createCube(made, 0, 0, 0), MeshComponent.class).color);
        assertEquals(SpriteComponent.UNTEXTURED, made.getComponent(EntityFactory.createQuad(made, 0, 0), SpriteComponent.class).color);
        assertEquals(SpriteComponent.UNTEXTURED, ((MeshComponent) ComponentRegistry.engine().create(MeshComponent.class)).color);
        assertEquals(SpriteComponent.UNTEXTURED, ((SpriteComponent) ComponentRegistry.engine().create(SpriteComponent.class)).color);
        assertEquals(new Vector4f(1), new MeshComponent().color);
        assertEquals(new Vector4f(1), new SpriteComponent().color);
    }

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

    private String name(int id) { return registry.getComponent(id, NameComponent.class).name; }

    @Test
    void deletingAParentAndUndoingBringsTheWholeTreeBack() {
        int car = EntityFactory.createCube(registry, 1, 0, 0), wheel = EntityFactory.createCube(registry, 2, 0, 0), tyre = EntityFactory.createCube(registry, 3, 0, 0);
        EntityTree.put(registry, wheel, car);
        EntityTree.put(registry, tyre, wheel);
        TransformComponent at = registry.getComponent(tyre, TransformComponent.class);
        EditorState.select(tyre);
        history.record(EntityLifeEdit.delete(registry, car));
        assertEquals(0, registry.getEntityCount());
        assertFalse(EditorState.hasSelection(), "what was selected was inside");
        for (int i = 0; i < 2; i++) {
            history.undo();
            assertEquals(wheel, EntityTree.parentOf(registry, tyre));
            assertEquals(car, EntityTree.parentOf(registry, wheel));
            assertSame(at, registry.getComponent(tyre, TransformComponent.class));
            history.redo();
            assertEquals(0, registry.getEntityCount());
        }
    }

    @Test
    void aDuplicateSharesNothingWithTheOriginal() {
        int car = EntityFactory.createCube(registry, 1, 2, 3), wheel = EntityFactory.createCube(registry, 4, 5, 6);
        registry.getComponent(car, TransformComponent.class).rotation.set(10, 20, 30);
        EntityTree.put(registry, wheel, car);
        UnknownComponents unknown = new UnknownComponents();
        unknown.data.add("LightComponent", new com.google.gson.JsonObject());
        unknown.entry.addProperty("layer", 3);
        registry.addComponent(car, unknown);

        int copy = EntityFactory.duplicate(registry, car);
        assertEquals(4, registry.getEntityCount());
        Registry.FastEntityView inside = new Registry.FastEntityView();
        EntityTree.childrenOf(registry, copy, inside);
        assertEquals(1, inside.size());
        for (int[] pair : new int[][] {{car, copy}, {wheel, inside.get(0)}}) {
            TransformComponent a = registry.getComponent(pair[0], TransformComponent.class), b = registry.getComponent(pair[1], TransformComponent.class);
            assertNotSame(a, b);
            assertEquals(a.position, b.position);
            assertEquals(a.rotation, b.rotation);
            assertNotSame(registry.getComponent(pair[0], MeshComponent.class), registry.getComponent(pair[1], MeshComponent.class));
        }
        UnknownComponents copied = registry.getComponent(copy, UnknownComponents.class);
        assertEquals(unknown.entry, copied.entry);
        assertNotSame(unknown.data.get("LightComponent"), copied.data.get("LightComponent"));
        assertEquals(unknown.data, copied.data);
    }

    @Test
    void aDuplicateIsNamedAsTheNextOne() {
        int wheel = EntityFactory.createCube(registry, 0, 0, 0);
        registry.getComponent(wheel, NameComponent.class).name = "Wheel";
        int second = EntityFactory.duplicate(registry, wheel);
        assertEquals("Wheel (2)", name(second));
        assertEquals("Wheel (3)", name(EntityFactory.duplicate(registry, second)));
        assertEquals("Wheel (4)", name(EntityFactory.duplicate(registry, wheel)), "2 and 3 are taken");
        registry.getComponent(wheel, NameComponent.class).name = "Wheel (99999999999999)";
        assertEquals("Wheel (99999999999999) (2)", name(EntityFactory.duplicate(registry, wheel)));
    }
}
