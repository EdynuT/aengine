package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformEditTest {

    private final Registry registry = new Registry();
    private final int entity = registry.createEntity();
    private final TransformComponent before = new TransformComponent(new Vector3f(0.1f, 2, 3), new Vector3f(10, 20, 30), new Vector3f(1, 2, 1));

    private TransformEdit edit(TransformComponent after) {
        registry.addComponent(entity, after);
        return new TransformEdit(registry, entity, before, after);
    }

    @Test
    void itPutsBackAndMakesAgainTheVeryNumbers() {
        TransformComponent t = new TransformComponent(new Vector3f(4, 5, 6), new Vector3f(370, 0, 0), new Vector3f(-1, 2, 3));
        TransformComponent after = new TransformComponent(t.position, t.rotation, t.scale);
        TransformEdit edit = edit(t);
        edit.undo();
        assertTrue(TransformEdit.same(before, t));
        edit.redo();
        assertTrue(TransformEdit.same(after, t));
    }

    @Test
    void itIsCalledByWhatItDid() {
        TransformComponent t = new TransformComponent(new Vector3f(9), before.rotation, before.scale);
        assertEquals("Move", edit(t).name());
        t.position.set(before.position);
        t.rotation.y = 50;
        assertEquals("Rotate", new TransformEdit(registry, entity, before, t).name());
        t.rotation.set(before.rotation);
        t.scale.x = 3;
        assertEquals("Scale", new TransformEdit(registry, entity, before, t).name());
    }

    @Test
    void anEntityThatIsGoneIsLeftAlone() {
        TransformEdit edit = edit(new TransformComponent());
        registry.destroyEntity(entity);
        assertDoesNotThrow(edit::undo);
    }
}
