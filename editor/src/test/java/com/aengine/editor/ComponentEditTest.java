package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentField;
import com.aengine.ecs.serialization.ComponentRegistry;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** One field changed: undone, redone, and merged with the changes that run on from it. */
class ComponentEditTest {

    private final Registry registry = new Registry();
    private final UndoHistory history = new UndoHistory(new Object());
    private final int cube = EntityFactory.createCube(registry, 0, 0, 0);

    private static ComponentField field(Class<?> type, String key) {
        return ComponentRegistry.engine().fields(type).stream().filter(f -> f.key().equals(key)).findFirst().orElseThrow();
    }

    private ComponentEdit at(Class<?> type, String key, Object before, Object after, long nanos) {
        return new ComponentEdit(registry, cube, type, field(type, key), before, after, nanos);
    }

    private Vector3f position() { return registry.getComponent(cube, TransformComponent.class).position; }

    @Test
    void aFieldIsSetUndoneAndRedone() {
        ComponentEdit edit = ComponentEdit.set(registry, cube, TransformComponent.class, field(TransformComponent.class, "position"), new Vector3f(4, 5, 6));
        assertEquals(new Vector3f(4, 5, 6), position());
        history.record(edit);
        history.undo();
        assertEquals(new Vector3f(), position());
        history.redo();
        assertEquals(new Vector3f(4, 5, 6), position());
    }

    @Test
    void theSameValueOrNoComponentIsNoEdit() {
        assertNull(ComponentEdit.set(registry, cube, TransformComponent.class, field(TransformComponent.class, "position"), new Vector3f()));
        assertNull(ComponentEdit.set(registry, cube, AudioSourceComponent.class, field(AudioSourceComponent.class, "loop"), true));
    }

    @Test
    void aValueDraggedIsOneEdit() {
        for (int i = 0; i < 10; i++) {
            Vector3f before = new Vector3f(i, 0, 0), after = new Vector3f(i + 1, 0, 0);
            history.record(at(TransformComponent.class, "position", before, after, i * 100_000_000L));
        }
        history.undo();
        assertEquals(new Vector3f(), position());
        assertFalse(history.canUndo());
        history.redo();
        assertEquals(new Vector3f(10, 0, 0), position());
    }

    @Test
    void changesFarApartOrToAnotherFieldStaySeparate() {
        history.record(at(TransformComponent.class, "position", new Vector3f(), new Vector3f(1), 0));
        history.record(at(TransformComponent.class, "scale", new Vector3f(1), new Vector3f(2), 1));
        history.record(at(TransformComponent.class, "scale", new Vector3f(2), new Vector3f(3), 2 + ComponentEdit.MERGE_NANOS));
        for (int i = 0; i < 3; i++) history.undo();
        assertFalse(history.canUndo());
        assertEquals(new Vector3f(1), registry.getComponent(cube, TransformComponent.class).scale);
    }

    /** Another file is another sound: undoing must load the first again. A volume must not start it over. */
    @Test
    void aFileChangedIsLoadedAgainOnUndoAndANumberIsNot() {
        AudioSourceComponent audio = new AudioSourceComponent();
        registry.addComponent(cube, audio);
        audio.requiresHardwareInit = false;
        ComponentField path = ComponentRegistry.engine().fields(AudioSourceComponent.class).stream()
            .filter(f -> f.kind() == ComponentField.Kind.TEXT).findFirst().orElseThrow();
        ComponentEdit edit = ComponentEdit.set(registry, cube, AudioSourceComponent.class, path, "a.ogg");
        assertTrue(audio.requiresHardwareInit);
        audio.requiresHardwareInit = false;
        edit.undo();
        assertNull(audio.audioPath);
        assertTrue(audio.requiresHardwareInit);
        audio.requiresHardwareInit = false;
        ComponentEdit.set(registry, cube, AudioSourceComponent.class, field(AudioSourceComponent.class, "gain"), 0.5f).undo();
        assertFalse(audio.requiresHardwareInit);
    }

    @Test
    void anEditOfAnEntityThatLostTheComponentDoesNothing() {
        ComponentEdit edit = ComponentEdit.set(registry, cube, NameComponent.class, field(NameComponent.class, "name"), "Crate");
        registry.removeComponent(cube, NameComponent.class);
        assertDoesNotThrow(edit::undo);
    }
}
