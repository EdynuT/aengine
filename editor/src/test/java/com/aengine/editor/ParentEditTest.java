package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Entities put inside others, and that undoing it is exact. */
class ParentEditTest {

    private final Registry registry = new Registry();
    private final int parent = EntityFactory.createCube(registry, 1.1f, 2.2f, 3.3f), child = EntityFactory.createCube(registry, 4.4f, 5.5f, 6.6f);

    private TransformComponent transform(int id) { return registry.getComponent(id, TransformComponent.class); }

    @Test
    void puttingInAndUndoingGivesTheExactNumbersBack() {
        transform(parent).rotation.set(11, 22, 33);
        transform(parent).scale.set(1.7f, 0.3f, 2.1f);
        transform(child).rotation.set(44, 55, 66);
        ParentEdit edit = ParentEdit.put(registry, child, parent);
        assertEquals(parent, EntityTree.parentOf(registry, child));
        Vector3f inside = new Vector3f(transform(child).position);
        assertNotEquals(new Vector3f(4.4f, 5.5f, 6.6f), inside);
        for (int i = 0; i < 50; i++) {
            edit.undo();
            assertEquals(EntityTree.NONE, EntityTree.parentOf(registry, child));
            assertEquals(new Vector3f(4.4f, 5.5f, 6.6f), transform(child).position);
            assertEquals(new Vector3f(44, 55, 66), transform(child).rotation);
            assertEquals(new Vector3f(1), transform(child).scale);
            edit.redo();
            assertEquals(inside, transform(child).position);
        }
    }

    @Test
    void whatIsInAFolderComesBackExactlyToo() {
        int folder = registry.createEntity();
        registry.addComponent(folder, new NameComponent("Folder"));
        ParentEdit.put(registry, child, folder);
        transform(parent).rotation.set(11, 22, 33);
        ParentEdit edit = ParentEdit.put(registry, folder, parent);
        assertNotEquals(new Vector3f(4.4f, 5.5f, 6.6f), transform(child).position);
        edit.undo();
        assertEquals(new Vector3f(4.4f, 5.5f, 6.6f), transform(child).position);
    }

    @Test
    void whatCannotBeIsNoEdit() {
        assertNull(ParentEdit.put(registry, child, child));
        assertNull(ParentEdit.put(registry, child, EntityTree.NONE), "it is there already");
        ParentEdit.put(registry, child, parent);
        assertNull(ParentEdit.put(registry, parent, child));
    }
}
