package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * One change made in the inspector — a name, a position, a rotation, a scale or a colour —
 * that Undo takes back and Redo makes again.
 *
 * <p>Changes to the same field of the same entity that follow each other within
 * {@link #MERGE_NANOS} become one: typing a name a letter at a time, or dragging a colour
 * slider, is undone in one step, as a text editor undoes a run of typing.</p>
 */
public final class InspectorEdit implements UndoableEdit {

    /** What the inspector changes. */
    public enum Field { NAME, POSITION, ROTATION, SCALE, COLOR }

    /** How close in time two changes to one field must be to merge: one second. */
    static final long MERGE_NANOS = 1_000_000_000L;

    private final Registry registry;
    private final int entity;
    private final Field field;
    private final Object before;
    private Object after;
    private long lastNanos;

    /**
     * A change of a name: what it was and what it became.
     *
     * @param registry the world the entity is in
     * @param entity   the entity
     * @param before   the name before
     * @param after    the name after
     */
    public InspectorEdit(Registry registry, int entity, String before, String after) {
        this(registry, entity, Field.NAME, before, after, System.nanoTime());
    }

    /**
     * A change of a position, rotation or scale. The vectors are copied.
     *
     * @param registry the world the entity is in
     * @param entity   the entity
     * @param field    {@link Field#POSITION}, {@link Field#ROTATION} or {@link Field#SCALE}
     * @param before   the value before
     * @param after    the value after
     */
    public InspectorEdit(Registry registry, int entity, Field field, Vector3f before, Vector3f after) {
        this(registry, entity, field, new Vector3f(before), new Vector3f(after), System.nanoTime());
    }

    /**
     * A change of a colour — the mesh's, or else the sprite's. The vectors are copied.
     *
     * @param registry the world the entity is in
     * @param entity   the entity
     * @param before   the colour before
     * @param after    the colour after
     */
    public InspectorEdit(Registry registry, int entity, Vector4f before, Vector4f after) {
        this(registry, entity, Field.COLOR, new Vector4f(before), new Vector4f(after), System.nanoTime());
    }

    /** Everything given; the time is passed in so tests can set it. */
    InspectorEdit(Registry registry, int entity, Field field, Object before, Object after, long nanos) {
        this.registry = registry;
        this.entity = entity;
        this.field = field;
        this.before = before;
        this.after = after;
        this.lastNanos = nanos;
    }

    @Override
    public String name() {
        return switch (field) {
            case NAME     -> "Rename entity";
            case POSITION -> "Move entity";
            case ROTATION -> "Rotate entity";
            case SCALE    -> "Scale entity";
            case COLOR    -> "Change colour";
        };
    }

    @Override public void undo() { apply(before); }
    @Override public void redo() { apply(after); }

    @Override
    public boolean absorb(UndoableEdit next) {
        if (!(next instanceof InspectorEdit e)) return false;
        if (e.entity != entity || e.field != field || e.registry != registry) return false;
        if (e.lastNanos - lastNanos > MERGE_NANOS) return false;
        after = e.after;
        lastNanos = e.lastNanos;
        return true;
    }

    /** Puts a value back on the entity. An entity that is gone, or lacks the component, is left alone. */
    private void apply(Object value) {
        switch (field) {
            case NAME -> {
                NameComponent n = registry.getComponent(entity, NameComponent.class);
                if (n != null) n.name = (String) value;
            }
            case POSITION, ROTATION, SCALE -> {
                TransformComponent t = registry.getComponent(entity, TransformComponent.class);
                if (t == null) return;
                Vector3f target = field == Field.POSITION ? t.position : field == Field.ROTATION ? t.rotation : t.scale;
                target.set((Vector3f) value);
            }
            case COLOR -> {
                Vector4f target = colorOf(registry, entity);
                if (target != null) target.set((Vector4f) value);
            }
        }
    }

    /**
     * The colour the inspector shows and edits for an entity: its mesh's, or else its sprite's.
     *
     * @param registry the world the entity is in
     * @param entity   the entity
     * @return the colour itself, to read or change, or null if it has neither
     */
    public static Vector4f colorOf(Registry registry, int entity) {
        MeshComponent m = registry.getComponent(entity, MeshComponent.class);
        if (m != null) return m.color;
        SpriteComponent s = registry.getComponent(entity, SpriteComponent.class);
        return s == null ? null : s.color;
    }
}
