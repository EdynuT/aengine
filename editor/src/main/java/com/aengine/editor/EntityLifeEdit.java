package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;

import java.util.ArrayList;
import java.util.List;

/**
 * An entity created, or deleted: undo takes away what was created, or puts back what was
 * deleted, and redo the other way.
 *
 * <p>The entity comes back under the ID it had, with the very components it had: the other
 * edits in the history name entities by ID, and must find the same one. That holds because the
 * history is walked in order — when this edit is undone, everything recorded after it has been
 * undone first, so the ID is still free to take back.</p>
 */
public final class EntityLifeEdit implements UndoableEdit {

    private final Registry registry;
    private final int entity;
    private final boolean created;
    private final List<Object> components = new ArrayList<>();
    private final String name;

    private EntityLifeEdit(Registry registry, int entity, boolean created) {
        this.registry = registry;
        this.entity = entity;
        this.created = created;
        NameComponent n = registry.getComponent(entity, NameComponent.class);
        this.name = n == null ? "entity" : n.name;
    }

    /**
     * Records an entity just created, with its components.
     *
     * @param registry the scene
     * @param entity   the entity, alive and complete
     * @return the edit, to record
     */
    public static EntityLifeEdit created(Registry registry, int entity) {
        return new EntityLifeEdit(registry, entity, true);
    }

    /**
     * Deletes an entity, keeping its components to put it back.
     *
     * @param registry the scene
     * @param entity   the entity to delete
     * @return the edit, already done, to record
     */
    public static EntityLifeEdit delete(Registry registry, int entity) {
        EntityLifeEdit edit = new EntityLifeEdit(registry, entity, false);
        edit.remove();
        return edit;
    }

    /** @return the entity created or deleted */
    public int entity() { return entity; }

    @Override public String name() { return (created ? "Create " : "Delete ") + name; }

    @Override public void undo() { if (created) remove(); else putBack(); }

    @Override public void redo() { if (created) putBack(); else remove(); }

    private void remove() {
        // As they are now: Play and Stop, or taking a component off, may have changed which they are.
        components.clear();
        registry.componentsOf(entity, components);
        registry.destroyEntity(entity);
        if (EditorState.getSelectedEntity() == entity) EditorState.deselect();
    }

    private void putBack() {
        if (!registry.restoreEntity(entity)) {
            throw new IllegalStateException("Entity " + entity + " cannot be brought back: its ID is in use");
        }
        for (Object component : components) registry.addComponent(entity, component);
    }
}
