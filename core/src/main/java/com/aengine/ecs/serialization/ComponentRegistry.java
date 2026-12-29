package com.aengine.ecs.serialization;

import com.aengine.ecs.Editable;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.ScriptComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.components.UnknownComponents;
import com.aengine.graphics.AssetManager;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Every component a scene can hold, each described once: its name in files, and the fields the
 * user sets ({@link Editable}). The scene reader, the prefab reader, the editor's scene writer
 * and its Inspector all go through it, so a component registered here is read, written and
 * edited everywhere, and none of them can know a different set.
 *
 * <p>The engine's own components are in {@link #engine()}. A component is registered with
 * {@link #register}: its fields are read once, then nothing reflective runs per frame.</p>
 *
 * <p>Reading is strict, as the theme and layout files are: a value of the wrong type, a field the
 * component does not have, or a component nobody registered is reported, and the component keeps
 * its default for it. One mistake costs one value, never the scene.</p>
 */
public final class ComponentRegistry {

    private static final ComponentRegistry ENGINE = engineComponents();

    private final Map<String, Type<?>> byName = new LinkedHashMap<>();
    private final Map<Class<?>, Type<?>> byClass = new HashMap<>();

    /** An empty registry; the engine's components are in {@link #engine()}. */
    public ComponentRegistry() { }

    /**
     * The engine's components: transform, sprite, mesh, camera, collider, rigidbody, script,
     * audio source and name, in the order the inspector and the files give them.
     *
     * @return the registry the scene and prefab readers use
     */
    public static ComponentRegistry engine() { return ENGINE; }

    private static ComponentRegistry engineComponents() {
        ComponentRegistry r = new ComponentRegistry();
        r.register(NameComponent.class, null);
        r.register(TransformComponent.class, null);
        // A sprite's texture is requested from the path, so the GPU loads it in the background.
        r.register(SpriteComponent.class, s ->
            s.texture = s.texturePath != null && !s.texturePath.isEmpty() ? AssetManager.getTexture(s.texturePath) : null,
            s -> s.color.set(SpriteComponent.UNTEXTURED));
        r.register(MeshComponent.class, null, m -> m.color.set(SpriteComponent.UNTEXTURED));
        r.register(CameraComponent.class, null);
        r.register(ColliderComponent.class, null, c -> {
            c.type = ColliderType.OBB;   // which turns with its object
            c.fitted = true;
        });
        r.register(RigidbodyComponent.class, null);
        r.register(ScriptComponent.class, null);
        // A sound whose path changed is loaded again by the audio system.
        r.register(AudioSourceComponent.class, a -> a.requiresHardwareInit = true);
        return r;
    }

    /**
     * Registers a component: its {@link Editable} fields, in the order declared. Its name in
     * files is the class's simple name — {@code TransformComponent}.
     *
     * @param type    the component's class; it needs a public constructor without arguments
     * @param refresh what to do once its fields have been read or changed — load the texture a
     *                path names, say; {@code null} for nothing
     * @param <T>     the component's type
     * @throws IllegalStateException for a class with no such constructor, a field the registry
     *                               cannot handle, two fields with one key, or a name already
     *                               registered — bugs in the engine, caught at startup
     */
    public <T> void register(Class<T> type, Consumer<? super T> refresh) { register(type, refresh, null); }

    /**
     * Registers a component that starts otherwise when the user adds it than when a file is read.
     *
     * @param type    the component's class
     * @param refresh as in {@link #register(Class, Consumer)}
     * @param asAdded what to change in one that {@link #create} makes; {@code null} for nothing. A
     *                file that leaves a field out means what its constructor gives
     * @param <T>     the component's type
     */
    public <T> void register(Class<T> type, Consumer<? super T> refresh, Consumer<? super T> asAdded) {
        Constructor<T> constructor;
        try {
            constructor = type.getConstructor();
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(type.getSimpleName() + " needs a public constructor without arguments to be registered.", e);
        }
        if (byName.containsKey(type.getSimpleName())) {
            throw new IllegalStateException("A component named " + type.getSimpleName()
                + " is already registered; files could not tell " + type.getName() + " from it.");
        }
        List<ComponentField> fields = new ArrayList<>();
        for (Field f : type.getDeclaredFields()) {
            if (!f.isAnnotationPresent(Editable.class)) continue;
            ComponentField field = new ComponentField(f);
            for (ComponentField other : fields) {
                if (other.key().equals(field.key())) {
                    throw new IllegalStateException(type.getSimpleName() + " has two @Editable fields with the key \""
                        + field.key() + "\"; a file could not tell them apart.");
                }
            }
            fields.add(field);
        }
        for (ComponentField field : fields) {
            if (field.setBy().isEmpty()) continue;
            boolean known = false;
            for (ComponentField other : fields) known |= other.key().equals(field.setBy()) && other.kind() == ComponentField.Kind.CHECK;
            if (!known || field.kind() != ComponentField.Kind.VECTOR3) {
                throw new IllegalStateException(type.getSimpleName() + "." + field.key() + " is set by \"" + field.setBy()
                    + "\": it must be a vector, and that an @Editable boolean beside it.");
            }
        }
        Type<T> entry = new Type<>(type.getSimpleName(), type, constructor, List.copyOf(fields), refresh, asAdded);
        byName.put(entry.name, entry);
        byClass.put(type, entry);
    }

    /** @return the registered components' names, in the order they were registered */
    public List<String> names() { return List.copyOf(byName.keySet()); }

    /**
     * The fields of a registered component, for the Inspector.
     *
     * @param type the component's class
     * @return its fields in order; empty for a class not registered
     */
    public List<ComponentField> fields(Class<?> type) {
        Type<?> entry = byClass.get(type);
        return entry != null ? entry.fields : Collections.emptyList();
    }

    /** @return the components registered, in the order they were: the one files and the Inspector follow */
    public List<Class<?>> types() {
        List<Class<?>> types = new ArrayList<>();
        for (Type<?> entry : byName.values()) types.add(entry.type);
        return types;
    }

    /**
     * Makes a component with its default values, on no entity yet.
     *
     * @param type a registered component
     * @return the new component
     */
    public Object create(Class<?> type) { return registered(type).createAsAdded(); }

    /**
     * Has a component take up fields that were set: loads the texture or the sound they name now.
     *
     * @param component a component of a registered type
     */
    public void refresh(Object component) { registered(component.getClass()).refresh(component); }

    private Type<?> registered(Class<?> type) {
        Type<?> entry = byClass.get(type);
        if (entry == null) throw new IllegalArgumentException(type.getName() + " is not a registered component.");
        return entry;
    }

    /** @return whether the class is a registered component */
    public boolean isRegistered(Class<?> type) { return byClass.containsKey(type); }

    /**
     * An entity's components as a scene file writes them: one object per registered component
     * it has, by name, each holding every field. Components not registered are left out.
     *
     * @param registry the world
     * @param entity   the entity
     * @return {@code {"TransformComponent": {...}, ...}}
     */
    public JsonObject write(Registry registry, int entity) {
        JsonObject out = new JsonObject();
        for (Type<?> entry : byName.values()) {
            Object component = registry.getComponent(entity, entry.type);
            if (component == null) continue;
            JsonObject fields = new JsonObject();
            for (ComponentField f : entry.fields) {
                JsonElement value = f.write(component);
                if (!value.isJsonNull()) fields.add(f.key(), value);
            }
            out.add(entry.name, fields);
        }
        UnknownComponents unknown = registry.getComponent(entity, UnknownComponents.class);
        if (unknown != null) {
            for (Map.Entry<String, JsonElement> e : unknown.data.entrySet()) {
                Type<?> entry = byName.get(e.getKey());
                if (entry == null) out.add(e.getKey(), e.getValue().deepCopy());
                else if (out.has(entry.name)) {   // gone if the component was taken off the entity
                    for (Map.Entry<String, JsonElement> f : e.getValue().getAsJsonObject().entrySet()) {
                        out.getAsJsonObject(entry.name).add(f.getKey(), f.getValue().deepCopy());
                    }
                }
            }
        }
        return out;
    }

    /** What an entity keeps for the file, made when it is first needed. */
    static UnknownComponents keep(Registry registry, int entity) {
        UnknownComponents unknown = registry.getComponent(entity, UnknownComponents.class);
        if (unknown == null) {
            unknown = new UnknownComponents();
            registry.addComponent(entity, unknown);
        }
        return unknown;
    }

    /**
     * Reads components onto an entity: each one it does not have yet is made with its defaults
     * and added; one it has is changed in place — a prefab's, overridden by a scene. Only the
     * fields written are set.
     *
     * @param registry   the world
     * @param entity     the entity
     * @param components {@code {"TransformComponent": {...}, ...}}
     * @param problems   told each value that was not used, and why
     */
    public void read(Registry registry, int entity, JsonObject components, Consumer<String> problems) {
        for (Map.Entry<String, JsonElement> e : components.entrySet()) {
            Type<?> entry = byName.get(e.getKey());
            if (entry == null) {
                problems.accept(e.getKey() + " is not a component the engine knows; it is kept in the file as it is");
                keep(registry, entity).data.add(e.getKey(), e.getValue());
                continue;
            }
            if (!e.getValue().isJsonObject()) {
                problems.accept(e.getKey() + " should be an object, { ... }; got " + ComponentField.shown(e.getValue()) + "; it is skipped");
                continue;
            }
            entry.read(registry, entity, e.getValue().getAsJsonObject(), problems);
        }
    }

    /** One registered component. */
    private static final class Type<T> {
        final String name;
        final Class<T> type;
        final Constructor<T> constructor;
        final List<ComponentField> fields;
        final Consumer<? super T> refresh;
        final Consumer<? super T> asAdded;

        Type(String name, Class<T> type, Constructor<T> constructor, List<ComponentField> fields, Consumer<? super T> refresh, Consumer<? super T> asAdded) {
            this.name = name;
            this.type = type;
            this.constructor = constructor;
            this.fields = fields;
            this.refresh = refresh;
            this.asAdded = asAdded;
        }

        T create() {
            try {
                return constructor.newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not make a " + name, e);
            }
        }

        T createAsAdded() {
            T made = create();
            if (asAdded != null) asAdded.accept(made);
            return made;
        }

        void refresh(Object component) { if (refresh != null) refresh.accept(type.cast(component)); }

        void read(Registry registry, int entity, JsonObject data, Consumer<String> problems) {
            T component = registry.getComponent(entity, type);
            boolean added = component == null;
            if (added) component = create();
            for (Map.Entry<String, JsonElement> e : data.entrySet()) {
                ComponentField field = field(e.getKey());
                if (field == null) {
                    problems.accept(name + "." + e.getKey() + " is not something a " + name + " holds; it is kept in the file as it is");
                    JsonObject kept = keep(registry, entity).data;
                    if (!kept.has(name)) kept.add(name, new JsonObject());
                    kept.getAsJsonObject(name).add(e.getKey(), e.getValue());
                    continue;
                }
                String problem = field.read(e.getValue(), component);
                if (problem != null) problems.accept(name + "." + problem);
            }
            refresh(component);
            if (added) registry.addComponent(entity, component);
        }

        private ComponentField field(String key) {
            for (ComponentField f : fields) if (f.key().equals(key)) return f;
            return null;
        }
    }
}
