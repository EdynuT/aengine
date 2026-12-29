package com.aengine.ecs.serialization;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/**
 * Creates entities from prefab files: JSON descriptions of one entity and its components.
 *
 * <p>A prefab looks like this; every key is optional:</p>
 * <pre>{@code
 * {
 *   "name": "Crate",
 *   "rotationOrder": "YXZ",
 *   "components": {
 *     "TransformComponent": { "position": [0,0,0], "rotation": [0,0,0], "scale": [1,1,1] },
 *     "SpriteComponent":    { "texture": "assets://baked/textures/box.atex", "color": [1,1,1,1] },
 *     "ColliderComponent":  { "type": "AABB", "size": [0.5,0.5,0.5], "offset": [0,0,0] },
 *     "RigidbodyComponent": { "mass": 1, "restitution": 0, "friction": 0.2, "isKinematic": false },
 *     "ScriptComponent":    { "scriptPath": "assets://scripts/crate.lua" }
 *   }
 * }
 * }</pre>
 *
 * <p>The components and their fields are those of {@link ComponentRegistry#engine()}; a value
 * that cannot be used is logged, and its component keeps its default.</p>
 *
 * <p>{@code "rotationOrder"} is as in a scene: without it the file is from when X came first, and its
 * angles are changed as they are read. It is about this file only.</p>
 */
public class PrefabLoader {

    private PrefabLoader() {}

    /**
     * Reads a prefab file and creates one entity from it in the given registry.
     *
     * @param activeRegistry the registry to create the entity in
     * @param virtualPath    virtual path of the prefab file, resolved through
     *                       {@link com.aengine.utils.FileSystem#resolve(String)}
     * @return the new entity ID, or {@code -1} if the file is missing or is not a JSON object
     *         (the error is logged); then no entity is created
     */
    public static int instantiate(Registry activeRegistry, String virtualPath) {
        return instantiate(activeRegistry, virtualPath, EntityTree.NONE, new ArrayDeque<>());
    }

    /**
     * The same, inside another entity.
     *
     * @param parent  the entity to put it inside, or {@link EntityTree#NONE}
     * @param reading the prefab files being read, to which this one is added while it is
     */
    static int instantiate(Registry activeRegistry, String virtualPath, int parent, Deque<File> reading) {
        File file = FileSystem.find(virtualPath);
        if (file == null || !file.exists()) {
            Logger.error(Logger.System.CORE, "Prefab allocation failed. File not found: %s", file == null ? virtualPath : file.getAbsolutePath());
            return SceneLoader.NOT_READ;
        }

        JsonObject root;
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            JsonElement read = JsonParser.parseReader(reader);
            if (!read.isJsonObject()) {
                Logger.error(Logger.System.CORE, "Prefab %s must hold one JSON object, { ... }.", virtualPath);
                return SceneLoader.NOT_READ;
            }
            root = read.getAsJsonObject();
            if (!root.has(SceneLoader.ROTATION_ORDER)) SceneLoader.reorderRotations(root);
        } catch (Exception e) {
            Logger.error(Logger.System.CORE, e, "Failed to parse .entity format: %s. Reason: %s", virtualPath, e.getMessage());
            return SceneLoader.NOT_READ;
        }

        String entityName = root.get("name") instanceof com.google.gson.JsonPrimitive p && p.isString()
            ? p.getAsString() : "Unnamed_Entity";
        Consumer<String> problems = problem -> Logger.warn(Logger.System.CORE, "%s: %s", virtualPath, problem);
        int entityId = activeRegistry.createEntity();
        SceneLoader.putInside(activeRegistry, entityId, parent, problems);
        Logger.debug(Logger.System.CORE, "Instantiating Prefab [%s] to Entity ID: %d", entityName, entityId);

        if (root.get("components") instanceof JsonObject components) {
            ComponentRegistry.engine().read(activeRegistry, entityId, components, problems);
        } else if (root.has("components")) {
            Logger.warn(Logger.System.CORE, "%s: \"components\" should be an object, { ... }; the entity has none", virtualPath);
        }
        if (root.has("name") && !activeRegistry.hasComponent(entityId, NameComponent.class)) {
            activeRegistry.addComponent(entityId, new NameComponent(entityName));
        }
        reading.addLast(file);
        SceneLoader.readInside(activeRegistry, root, entityId, reading, problems);
        reading.removeLast();
        return entityId;
    }
}
