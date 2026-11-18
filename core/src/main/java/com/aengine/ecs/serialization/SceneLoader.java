package com.aengine.ecs.serialization;

import com.aengine.ecs.Registry;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.io.FileReader;
import java.util.function.Consumer;

/**
 * HARDWARE CONTEXT: DATA-DRIVEN SCENE ORCHESTRATOR
 * Parses world layouts and invokes Prefab instantiations. Applies spatial overrides
 * (Transformations) to prevent all prefabs from spawning at the exact same origin coordinate.
 */
public class SceneLoader {
    private static final Gson gson = new Gson();

    private SceneLoader() {}

    /**
     * Reads a scene file and adds its entities to the registry. Existing entities are kept;
     * call {@link Registry#clearScene()} first to replace the current scene.
     *
     * @param activeRegistry the registry to add the entities to
     * @param virtualPath    virtual path of the scene file, resolved through
     *                       {@link com.aengine.utils.FileSystem#resolve(String)}
     */
    public static void load(Registry activeRegistry, String virtualPath) {
        File file = FileSystem.resolve(virtualPath);
        
        if (!file.exists()) {
            Logger.error(Logger.System.CORE, "Scene load failed. Physical map not found: %s", file.getAbsolutePath());
            return;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonObject root = gson.fromJson(reader, JsonObject.class);
            load(activeRegistry, root);
        } catch (Exception e) {
            Logger.error(Logger.System.CORE, "Failed to parse .scene format: %s. Reason: %s", virtualPath, e.getMessage());
        }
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
     * its default; an entry with neither {@code "prefab"} nor {@code "components"} is skipped.</p>
     *
     * @param activeRegistry the registry to add the entities to
     * @param root           the scene's root JSON object
     */
    public static void load(Registry activeRegistry, JsonObject root) {
        String sceneName = root.get("name") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : "Unnamed_Scene";
        Logger.info(Logger.System.CORE, "Mounting Scene Workspace: [%s]", sceneName);
        ComponentRegistry components = ComponentRegistry.engine();

        if (root.get("entities") instanceof JsonArray entities) {
            for (int index = 0; index < entities.size(); index++) {
                final int at = index;
                Consumer<String> problems = problem ->
                    Logger.warn(Logger.System.CORE, "Scene [%s], entity %d: %s", sceneName, at, problem);
                if (!(entities.get(index) instanceof JsonObject entityData)) {
                    problems.accept("should be an object, { ... }; it is skipped");
                    continue;
                }

                if (entityData.get("prefab") instanceof JsonPrimitive prefab && prefab.isString()) {
                    int entityId = PrefabLoader.instantiate(activeRegistry, prefab.getAsString());
                    if (entityId == -1) continue;
                    if (entityData.get("transform") instanceof JsonObject transform) {
                        JsonObject override = new JsonObject();
                        override.add("TransformComponent", transform);
                        components.read(activeRegistry, entityId, override, problems);
                    }
                    if (entityData.get("components") instanceof JsonObject overrides) {
                        components.read(activeRegistry, entityId, overrides, problems);
                    }
                } else if (entityData.get("components") instanceof JsonObject inline) {
                    int entityId = activeRegistry.createEntity();
                    components.read(activeRegistry, entityId, inline, problems);
                } else {
                    problems.accept("has neither \"prefab\" nor \"components\"; it is skipped");
                }
            }
        }
        Logger.info(Logger.System.CORE, "Scene [%s] loaded successfully into active ECS.", sceneName);
    }
}
