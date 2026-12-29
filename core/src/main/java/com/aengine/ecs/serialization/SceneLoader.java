package com.aengine.ecs.serialization;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.joml.Matrix4f;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Map;
import java.util.function.Consumer;

/**
 * HARDWARE CONTEXT: DATA-DRIVEN SCENE ORCHESTRATOR
 * Parses world layouts and invokes Prefab instantiations. Applies spatial overrides
 * (Transformations) to prevent all prefabs from spawning at the exact same origin coordinate.
 */
public class SceneLoader {
    /** What {@link PrefabLoader} answers for a file it cannot read. */
    static final int NOT_READ = -1;

    /** The key of what {@link Registry#isGroundSolid} answers. */
    public static final String SOLID_GROUND = "solidGround";

    private SceneLoader() {}

    /**
     * Reads a scene file and adds its entities to the registry. Existing entities are kept;
     * call {@link Registry#clearScene()} first to replace the current scene.
     *
     * @param activeRegistry the registry to add the entities to
     * @param virtualPath    virtual path of the scene file, resolved through
     *                       {@link com.aengine.utils.FileSystem#resolve(String)}
     * @return whether it was read; if not, the reason is logged and the registry is as it was
     */
    public static boolean load(Registry activeRegistry, String virtualPath) {
        File file = FileSystem.resolve(virtualPath);
        if (!file.exists()) {
            Logger.error(Logger.System.CORE, "Scene load failed. Physical map not found: %s", file.getAbsolutePath());
            return false;
        }

        Registry.FastEntityView before = new Registry.FastEntityView();
        activeRegistry.entities(before);
        try {
            load(activeRegistry, parse(Files.readString(file.toPath(), StandardCharsets.UTF_8)));
            return true;
        } catch (Exception e) {
            Logger.error(Logger.System.CORE, e, "Failed to parse .scene format: %s. Reason: %s", virtualPath, e.getMessage());
            Registry.FastEntityView after = new Registry.FastEntityView();
            activeRegistry.entities(after);
            for (int i = 0; i < after.size(); i++) {
                if (Arrays.binarySearch(before.data, 0, before.size, after.get(i)) < 0) activeRegistry.destroyEntity(after.get(i));
            }
            return false;
        }
    }

    /**
     * Reads the text of a scene file as far as its shape: one object, whose entities are a list.
     *
     * @param text the file's text
     * @return the scene's root
     * @throws com.google.gson.JsonParseException if it is anything else
     */
    public static JsonObject parse(String text) {
        if (!(JsonParser.parseString(text) instanceof JsonObject root)) {
            throw new JsonParseException("a scene is one object, { ... }");
        }
        if (root.has("entities") && !root.get("entities").isJsonArray()) {
            throw new JsonParseException("\"entities\" is a list, [ ... ]");
        }
        return root;
    }

    /**
     * Adds the entities of an already parsed scene to the registry.
     *
     * <p>The scene holds a {@code "name"} and an {@code "entities"} array. Each entity is
     * written in one of two ways:</p>
     * <ul>
     *   <li><b>Prefab</b> — {@code {"prefab": "<virtual path>"}}: the prefab is instantiated
     *       through {@link PrefabLoader}; then {@code "components"}, if given, override its
     *       values field by field, and add components it lacks. {@code "transform"} —
     *       {@code position}, {@code rotation}, {@code scale} — is read as an override of its
     *       transform, as older scenes write it.</li>
     *   <li><b>Inline</b> — {@code {"components": {...}}}, as written by the editor.</li>
     * </ul>
     *
     * <p>The components and their fields are those of {@link ComponentRegistry#engine()}. A
     * value that cannot be used is logged with the entity it belongs to, and its component keeps
     * its default; an entry with neither {@code "prefab"} nor {@code "components"} is skipped.
     * One whose prefab cannot be read is an entity all the same, and saving writes the prefab
     * back.</p>
     *
     * <p>{@code "solidGround": true} gives the scene its ground: see {@link Registry#isGroundSolid}.</p>
     *
     * <p>{@code "rotationOrder": "YXZ"} says its rotations are as {@link TransformComponent#modelMatrix}
     * applies them. A scene without it is from when X came first: its angles are changed, in
     * {@code root} too, to those that turn its entities as they were.</p>
     *
     * <p>An entity may hold others, written the same two ways, in a {@code "children"} list: they
     * are inside it (see {@link EntityTree}), and their transforms are measured from it. A prefab
     * may hold them too.</p>
     *
     * @param activeRegistry the registry to add the entities to
     * @param root           the scene's root JSON object
     */
    public static void load(Registry activeRegistry, JsonObject root) {
        if (!root.has(ROTATION_ORDER)) {
            if (root.get("entities") instanceof JsonArray entities) reorderRotations(entities);
            root.addProperty(ROTATION_ORDER, YXZ);   // so it is not done again
        }
        String sceneName = root.get("name") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : "Unnamed_Scene";
        Logger.info(Logger.System.CORE, "Mounting Scene Workspace: [%s]", sceneName);
        if (root.get("entities") instanceof JsonArray entities) {
            readAll(activeRegistry, entities, EntityTree.NONE, "entity ", new ArrayDeque<>(),
                problem -> Logger.warn(Logger.System.CORE, "Scene [%s], %s", sceneName, problem));
        }
        if (root.get(SOLID_GROUND) instanceof JsonPrimitive p && p.isBoolean()) activeRegistry.setGroundSolid(p.getAsBoolean());
        Logger.info(Logger.System.CORE, "Scene [%s] loaded successfully into active ECS.", sceneName);
    }

    /** A scene's or a prefab's {@code "rotationOrder"}, and the only one there is; see {@link #load(Registry, JsonObject)}. */
    public static final String ROTATION_ORDER = "rotationOrder", YXZ = "YXZ";

    /** Changes the angles of these entities, and of those inside them, from X, Y, Z to the engine's order. */
    private static void reorderRotations(JsonArray entities) {
        for (JsonElement element : entities) if (element instanceof JsonObject entry) reorderRotations(entry);
    }

    /** The same for one entity and those inside it. A prefab it names says the order of its own file. */
    static void reorderRotations(JsonObject entry) {
        if (entry.get("transform") instanceof JsonObject transform) reorderRotation(transform);
        if (entry.get("components") instanceof JsonObject own && own.get("TransformComponent") instanceof JsonObject transform) {
            reorderRotation(transform);
        }
        if (entry.get("children") instanceof JsonArray children) reorderRotations(children);
    }

    private static void reorderRotation(JsonObject transform) {
        if (!(transform.get("rotation") instanceof JsonArray angles) || angles.size() != 3) return;
        float[] turn = new float[3];
        int turned = 0;
        for (int i = 0; i < 3; i++) {
            if (!(angles.get(i) instanceof JsonPrimitive p) || !p.isNumber()) return;   // reported when it is read
            turn[i] = p.getAsFloat();
            if (!Float.isFinite(turn[i])) return;
            if (turn[i] != 0) turned++;
        }
        if (turned < 2) return;   // about one axis there is no order

        TransformComponent t = new TransformComponent();
        EntityTree.takeApart(new Matrix4f().rotateXYZ((float) Math.toRadians(turn[0]), (float) Math.toRadians(turn[1]),
            (float) Math.toRadians(turn[2])), t);
        JsonArray changed = new JsonArray();
        for (int i = 0; i < 3; i++) changed.add(t.rotation.get(i));
        transform.add("rotation", changed);
    }

    /**
     * Reads the entities a scene, a prefab or another entity holds.
     *
     * @param parent  the entity to put them inside, or {@link EntityTree#NONE}
     * @param what    what a problem calls one of them, its index to follow
     * @param reading the prefab files being read, the one that holds these last
     */
    private static void readAll(Registry registry, JsonArray entries, int parent, String what, Deque<File> reading,
                                Consumer<String> problems) {
        for (int i = 0; i < entries.size(); i++) {
            String which = what + i + ": ";
            readOne(registry, entries.get(i), parent, reading, problem -> problems.accept(which + problem));
        }
    }

    private static void readOne(Registry registry, JsonElement read, int parent, Deque<File> reading, Consumer<String> problems) {
        if (!(read instanceof JsonObject entry)) {
            problems.accept("should be an object, { ... }; it is skipped");
            return;
        }
        String prefab = entry.get("prefab") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
        if (prefab == null && !(entry.get("components") instanceof JsonObject)) {
            problems.accept("has neither \"prefab\" nor \"components\"; it is skipped");
            return;
        }
        if (prefab != null && reading.contains(FileSystem.find(prefab))) {
            problems.accept(prefab + " is inside itself; it is skipped");
            return;
        }

        boolean found = true;
        int entity = NOT_READ;
        if (prefab != null) {
            entity = PrefabLoader.instantiate(registry, prefab, parent, reading);
            found = entity != NOT_READ;
            if (!found) problems.accept(prefab + " could not be read; the entity has only what the scene says of it");
        }
        if (!found || prefab == null) {
            entity = registry.createEntity();
            putInside(registry, entity, parent, problems);
        }

        ComponentRegistry components = ComponentRegistry.engine();
        if (prefab != null && entry.get("transform") instanceof JsonObject transform) {
            JsonObject override = new JsonObject();
            override.add("TransformComponent", transform);
            components.read(registry, entity, override, problems);
        }
        if (entry.get("components") instanceof JsonObject own) components.read(registry, entity, own, problems);
        for (Map.Entry<String, JsonElement> e : entry.entrySet()) {
            boolean kept = switch (e.getKey()) {
                case "components", "children" -> false;
                case "transform" -> prefab == null;
                case "prefab" -> !found;
                default -> true;
            };
            if (kept) ComponentRegistry.keep(registry, entity).entry.add(e.getKey(), e.getValue());
        }
        name(registry, entity, found ? null : prefab);
        readInside(registry, entry, entity, reading, problems);
    }

    /** Reads the entities an entity's object holds, in its {@code "children"}. */
    static void readInside(Registry registry, JsonObject holder, int entity, Deque<File> reading, Consumer<String> problems) {
        JsonElement children = holder.get("children");
        if (children instanceof JsonArray list) readAll(registry, list, entity, "child ", reading, problems);
        else if (children != null) problems.accept("\"children\" should be a list, [ ... ]; it is skipped");
    }

    /**
     * Puts a new entity inside another, before it has a transform: what the file says of that is
     * measured from the parent already. Past the deepest level it goes beside the parent.
     */
    static void putInside(Registry registry, int entity, int parent, Consumer<String> problems) {
        if (EntityTree.put(registry, entity, parent)) return;
        problems.accept("is more than " + EntityTree.DEEPEST + " levels deep; it is put beside the one it was in");
        EntityTree.put(registry, entity, EntityTree.parentOf(registry, parent));
    }

    /** Names an entity whose file does not: scenes were saved without names once. */
    private static void name(Registry registry, int entity, String missingPrefab) {
        if (!registry.hasComponent(entity, NameComponent.class)) {
            registry.addComponent(entity, new NameComponent(missingPrefab != null ? missingPrefab : "Entity #" + (entity + 1)));
        }
    }
}
