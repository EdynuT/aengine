package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.serialization.ComponentField;
import com.aengine.ecs.serialization.ComponentRegistry;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * One field of one component changed in the inspector, which Undo takes back and Redo makes again.
 *
 * <p>Changes to the same field that follow each other within {@link #MERGE_NANOS} become one:
 * typing a name a letter at a time, or dragging a number, is undone in one step, as a text
 * editor undoes a run of typing.</p>
 */
public final class ComponentEdit implements UndoableEdit {

    /** How close in time two changes to one field must be to merge: one second. */
    static final long MERGE_NANOS = 1_000_000_000L;

    private final Registry registry;
    private final int entity;
    private final Class<?> type;
    private final ComponentField field;
    private final Object before;
    private Object after;
    private long lastNanos;

    /**
     * A change already made, to record. Vectors are copied.
     *
     * @param type   the component's class
     * @param field  one of its fields, as {@link ComponentRegistry#fields} gives them
     * @param before the value before
     * @param after  the value after
     */
    public ComponentEdit(Registry registry, int entity, Class<?> type, ComponentField field, Object before, Object after) {
        this(registry, entity, type, field, before, after, System.nanoTime());
    }

    /** Everything given; the time is passed in so tests can set it. */
    ComponentEdit(Registry registry, int entity, Class<?> type, ComponentField field, Object before, Object after, long nanos) {
        this.registry = registry;
        this.entity = entity;
        this.type = type;
        this.field = field;
        this.before = copy(before);
        this.after = copy(after);
        this.lastNanos = nanos;
    }

    /**
     * Sets a field, now, and gives back the edit to record.
     *
     * @return null if the entity has no such component, or the value is the one it has
     */
    public static ComponentEdit set(Registry registry, int entity, Class<?> type, ComponentField field, Object value) {
        Object component = registry.getComponent(entity, type);
        if (component == null) return null;
        Object before = field.get(component);
        if (java.util.Objects.equals(before, value)) return null;
        ComponentEdit edit = new ComponentEdit(registry, entity, type, field, before, value);
        edit.apply(value);
        return edit;
    }

    @Override public String name() { return "Change " + field.label().toLowerCase(java.util.Locale.ROOT); }
    @Override public void undo() { apply(before); }
    @Override public void redo() { apply(after); }

    @Override
    public boolean absorb(UndoableEdit next) {
        if (!(next instanceof ComponentEdit e)) return false;
        if (e.entity != entity || e.field != field || e.type != type || e.registry != registry) return false;
        if (e.lastNanos - lastNanos > MERGE_NANOS) return false;
        after = e.after;
        lastNanos = e.lastNanos;
        return true;
    }

    private void apply(Object value) {
        Object component = registry.getComponent(entity, type);
        if (component == null) return;
        field.set(component, value);
        // Only a text can name a file: what was loaded from it is loaded again.
        if (field.kind() == ComponentField.Kind.TEXT) ComponentRegistry.engine().refresh(component);
    }

    private static Object copy(Object value) {
        return switch (value) {
            case Vector3f v -> new Vector3f(v);
            case Vector4f v -> new Vector4f(v);
            case null, default -> value;
        };
    }
}
