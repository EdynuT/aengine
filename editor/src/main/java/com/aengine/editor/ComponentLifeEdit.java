package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentRegistry;

/** A component put on an entity, or taken off it; taken off, it is kept, and comes back as it was. */
public final class ComponentLifeEdit implements UndoableEdit {

    private final Registry registry;
    private final int entity;
    private final Class<?> type;
    private final boolean added;
    private Object component;

    private ComponentLifeEdit(Registry registry, int entity, Class<?> type, boolean added, Object component) {
        this.registry = registry;
        this.entity = entity;
        this.type = type;
        this.added = added;
        this.component = component;
    }

    /**
     * Puts a new component on an entity.
     *
     * @return the edit, already done, to record; null if the entity has one of the kind
     */
    public static ComponentLifeEdit add(Registry registry, int entity, Class<?> type) {
        if (registry.hasComponent(entity, type)) return null;
        ComponentLifeEdit edit = new ComponentLifeEdit(registry, entity, type, true, ComponentRegistry.engine().create(type));
        edit.redo();
        return edit;
    }

    /**
     * Takes a component off an entity.
     *
     * @return the edit, already done, to record; null if it has none, or if {@link #isRemovable} says no
     */
    public static ComponentLifeEdit remove(Registry registry, int entity, Class<?> type) {
        if (!isRemovable(type) || !registry.hasComponent(entity, type)) return null;
        ComponentLifeEdit edit = new ComponentLifeEdit(registry, entity, type, false, null);
        edit.redo();
        return edit;
    }

    /** Whether an entity can go without it: not without its name, nor its transform. */
    public static boolean isRemovable(Class<?> type) {
        return type != NameComponent.class && type != TransformComponent.class;
    }

    @Override public String name() { return (added ? "Add " : "Remove ") + type.getSimpleName(); }
    @Override public void undo() { if (added) takeOff(); else putOn(); }
    @Override public void redo() { if (added) putOn(); else takeOff(); }

    private void takeOff() {
        component = registry.getComponent(entity, type);   // as it is now
        registry.removeComponent(entity, type);
    }

    private void putOn() {
        if (component != null) registry.addComponent(entity, component);
    }
}
