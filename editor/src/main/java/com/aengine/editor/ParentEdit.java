package com.aengine.editor;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/**
 * An entity put inside another, or taken out, where it stands. Undo gives back the very numbers
 * its transform had: worked out again from the matrices, they would be a little off each time.
 */
public final class ParentEdit implements UndoableEdit {

    private record Numbers(int entity, Vector3f position, Vector3f rotation, Vector3f scale) {}

    private final Registry registry;
    private final int entity, from, to;
    private final List<Numbers> before = new ArrayList<>(), after = new ArrayList<>();

    private ParentEdit(Registry registry, int entity, int to) {
        this.registry = registry;
        this.entity = entity;
        this.from = EntityTree.parentOf(registry, entity);
        this.to = to;
    }

    /**
     * Puts an entity inside another.
     *
     * @param parent the other, or {@link EntityTree#NONE}
     * @return the edit, already done, to record; null if it is there already or cannot be, as
     *         {@link EntityTree#put} says
     */
    public static ParentEdit put(Registry registry, int entity, int parent) {
        ParentEdit edit = new ParentEdit(registry, entity, parent);
        if (edit.from == parent) return null;
        edit.write(entity, edit.before);
        if (!EntityTree.put(registry, entity, parent)) return null;
        edit.write(entity, edit.after);
        return edit;
    }

    @Override public String name() { return to == EntityTree.NONE ? "Take out" : "Put inside"; }
    @Override public void undo() { move(from, before); }
    @Override public void redo() { move(to, after); }

    private void move(int parent, List<Numbers> numbers) {
        EntityTree.put(registry, entity, parent);
        for (Numbers n : numbers) {
            TransformComponent t = registry.getComponent(n.entity, TransformComponent.class);
            if (t == null) continue;
            t.position.set(n.position);
            t.rotation.set(n.rotation);
            t.scale.set(n.scale);
        }
    }

    /** The numbers the move changes: the entity's, or, if it has no transform, those of what is inside it. */
    private void write(int one, List<Numbers> out) {
        TransformComponent t = registry.getComponent(one, TransformComponent.class);
        if (t != null) {
            out.add(new Numbers(one, new Vector3f(t.position), new Vector3f(t.rotation), new Vector3f(t.scale)));
            return;
        }
        Registry.FastEntityView inside = new Registry.FastEntityView();
        EntityTree.childrenOf(registry, one, inside);
        for (int i = 0; i < inside.size(); i++) write(inside.get(i), out);
    }
}
