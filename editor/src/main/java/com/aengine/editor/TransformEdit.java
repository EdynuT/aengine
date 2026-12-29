package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;

/** An entity moved, turned or scaled in the scene, from the press to the release. */
public final class TransformEdit implements UndoableEdit {

    private final Registry registry;
    private final int entity;
    private final TransformComponent before, after;

    /**
     * @param registry the scene
     * @param entity   the entity changed
     * @param before   its transform before; copied
     * @param after    its transform now; copied
     */
    public TransformEdit(Registry registry, int entity, TransformComponent before, TransformComponent after) {
        this.registry = registry;
        this.entity = entity;
        this.before = copy(before);
        this.after = copy(after);
    }

    private static TransformComponent copy(TransformComponent t) {
        return new TransformComponent(t.position, t.rotation, t.scale);
    }

    /** @return whether two transforms say the very same */
    public static boolean same(TransformComponent a, TransformComponent b) {
        return a.position.equals(b.position) && a.rotation.equals(b.rotation) && a.scale.equals(b.scale);
    }

    /** Makes one transform say what another does. */
    public static void set(TransformComponent t, TransformComponent to) {
        t.position.set(to.position);
        t.rotation.set(to.rotation);
        t.scale.set(to.scale);
    }

    /** By what it did: a turn or a scale leaves the entity where it stands. */
    @Override
    public String name() {
        if (!before.scale.equals(after.scale)) return "Scale";
        return before.rotation.equals(after.rotation) ? "Move" : "Rotate";
    }

    @Override public void undo() { put(before); }
    @Override public void redo() { put(after); }

    private void put(TransformComponent to) {
        TransformComponent t = registry.getComponent(entity, TransformComponent.class);
        if (t != null) set(t, to);
    }
}
