package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Inspector changes, undone and redone, and merged when they run together. */
class InspectorEditTest {

    private final Registry registry = new Registry();
    private final UndoHistory history = new UndoHistory(new Object());

    @Test
    void aPositionIsUndoneAndRedone() {
        int cube = EntityFactory.createCube(registry, 0, 0, 0);
        TransformComponent t = registry.getComponent(cube, TransformComponent.class);
        Vector3f before = new Vector3f(t.position);
        t.position.set(4, 5, 6);
        history.record(new InspectorEdit(registry, cube, InspectorEdit.Field.POSITION, before, t.position));

        history.undo();
        assertEquals(new Vector3f(0, 0, 0), t.position);
        history.redo();
        assertEquals(new Vector3f(4, 5, 6), t.position);
    }

    @Test
    void typingANameIsUndoneInOneStep() {
        int cube = EntityFactory.createCube(registry, 0, 0, 0);
        NameComponent n = registry.getComponent(cube, NameComponent.class);
        String original = n.name;
        long now = 0;
        String[] typed = { "P", "Pl", "Pla" };
        String previous = original;
        for (String name : typed) {
            n.name = name;
            history.record(new InspectorEdit(registry, cube, InspectorEdit.Field.NAME, previous, name, now));
            previous = name;
            now += 100_000_000L;   // a tenth of a second between letters
        }

        history.undo();
        assertEquals(original, n.name, "the three letters, one step");
        assertFalse(history.canUndo());
        history.redo();
        assertEquals("Pla", n.name);
    }

    @Test
    void changesFarApartOrToAnotherFieldStaySeparate() {
        int cube = EntityFactory.createCube(registry, 0, 0, 0);
        Vector4f color = registry.getComponent(cube, MeshComponent.class).color;
        Vector4f first = new Vector4f(color);
        Vector4f red = new Vector4f(1, 0, 0, 1), green = new Vector4f(0, 1, 0, 1);

        color.set(red);
        history.record(new InspectorEdit(registry, cube, InspectorEdit.Field.COLOR, first, red, 0L));
        color.set(green);
        history.record(new InspectorEdit(registry, cube, InspectorEdit.Field.COLOR, red, green,
                                         InspectorEdit.MERGE_NANOS + 1));

        history.undo();
        assertEquals(red, color, "two seconds apart: two steps");
        history.undo();
        assertEquals(first, color);
    }
}
