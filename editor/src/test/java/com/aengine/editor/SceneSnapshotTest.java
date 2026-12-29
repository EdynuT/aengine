package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.components.UnknownComponents;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Play, and Stop: the scene is what it was, down to the entities' numbers. */
class SceneSnapshotTest {

    private final Object lock = new Object();
    private final Registry registry = new Registry();
    private int camera, car, wheel, tree;

    private int entity(String name) {
        int id = registry.createEntity();
        registry.addComponent(id, new NameComponent(name));
        registry.addComponent(id, new TransformComponent(new Vector3f(id, 0, 0)));
        return id;
    }

    @BeforeEach
    void scene() {
        camera = registry.createEntity();
        registry.addComponent(camera, new TransformComponent());
        registry.addComponent(camera, camera());
        car = entity("Car");
        wheel = entity("Wheel");
        tree = entity("Tree");
        EntityTree.put(registry, wheel, car);
    }

    private static CameraComponent camera() { return new CameraComponent(); }
    private SceneSnapshot take() { synchronized (lock) { return SceneSnapshot.take(registry, lock); } }
    private void restore(SceneSnapshot snapshot) { synchronized (lock) { snapshot.restore(registry); } }
    private String name(int id) { return registry.getComponent(id, NameComponent.class).name; }
    private Vector3f position(int id) { return registry.getComponent(id, TransformComponent.class).position; }

    @Test
    void everyEntityComesBackUnderItsNumber() {
        SceneSnapshot snapshot = take();
        registry.getComponent(camera, CameraComponent.class).fov = 20;
        registry.destroyEntity(tree);
        entity("Bullet");
        entity("Bullet");
        position(car).set(7, 8, 9);
        registry.removeComponent(car, NameComponent.class);

        for (int time = 0; time < 2; time++) {
            restore(snapshot);
            assertEquals(4, registry.getEntityCount());
            assertEquals("Car", name(car));
            assertEquals("Wheel", name(wheel));
            assertEquals("Tree", name(tree));
            assertEquals(new Vector3f(car, 0, 0), position(car));
            assertEquals(60, registry.getComponent(camera, CameraComponent.class).fov, "the game's camera goes back too");
            registry.destroyEntity(camera);
            position(car).set(1, 1, 1);
        }
    }

    @Test
    void whatWasInsideIsInside() {
        Vector3f before = new Vector3f(position(wheel));
        SceneSnapshot snapshot = take();
        EntityTree.put(registry, wheel, tree);
        restore(snapshot);
        assertEquals(car, EntityTree.parentOf(registry, wheel));
        assertEquals(before, position(wheel));

        snapshot = take();
        registry.destroyEntity(car);
        restore(snapshot);
        assertEquals(car, EntityTree.parentOf(registry, wheel));
    }

    @Test
    void theHistoryStillUndoesWhatWasDoneBeforePlay() {
        UndoHistory history = new UndoHistory(lock);
        history.record(new TransformEdit(registry, car, new TransformComponent(position(car)), new TransformComponent(new Vector3f(5, 5, 5))));
        position(car).set(5, 5, 5);
        history.record(EntityLifeEdit.delete(registry, tree));

        SceneSnapshot snapshot = take();
        entity("Bullet");   // takes the number of the tree
        position(car).set(0, -100, 0);
        restore(snapshot);

        history.undo();
        assertEquals("Tree", name(tree));
        history.undo();
        assertEquals(new Vector3f(car, 0, 0), position(car));
    }

    /** Created, played with, and the creation undone and redone: it is as the scene had it, not as the play left it. */
    @Test
    void redoingACreationAfterAPlayIsNotAsThePlayLeftIt() {
        UndoHistory history = new UndoHistory(lock);
        int crate = entity("Crate");
        history.record(EntityLifeEdit.created(registry, crate));
        SceneSnapshot snapshot = take();
        position(crate).set(0, -100, 0);
        restore(snapshot);
        history.undo();
        history.redo();
        assertEquals(new Vector3f(crate, 0, 0), position(crate));
    }

    @Test
    void unknownComponentsComeBack() {
        UnknownComponents unknown = new UnknownComponents();
        unknown.data.addProperty("LightComponent", 3);
        registry.addComponent(car, unknown);
        record Marker(int value) {}
        registry.addComponent(car, new Marker(4));
        SceneSnapshot snapshot = take();
        registry.destroyEntity(car);
        restore(snapshot);
        assertEquals(3, registry.getComponent(car, UnknownComponents.class).data.get("LightComponent").getAsInt());
        assertEquals(4, registry.getComponent(car, Marker.class).value());
    }

    @Test
    void aCameraMadeWhilePlayingWithAReusedNumberGivesItBack() {
        SceneSnapshot snapshot = take();
        registry.destroyEntity(tree);
        int made = registry.createEntity();
        assertEquals(tree, made);
        registry.addComponent(made, camera());
        restore(snapshot);
        assertEquals("Tree", name(tree));
        assertFalse(registry.hasComponent(tree, CameraComponent.class));
    }

    @Test
    void withoutTheLockItIsRefused() {
        assertThrows(IllegalStateException.class, () -> SceneSnapshot.take(registry, lock));
        SceneSnapshot snapshot = take();
        assertThrows(IllegalStateException.class, () -> snapshot.restore(registry));
        assertEquals(4, registry.getEntityCount());
    }
}
