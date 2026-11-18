package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Serialises the live ECS state back to the scene JSON format understood by
 * {@link com.aengine.ecs.serialization.SceneLoader}.
 *
 * <p>Every entity is written, with every component {@link ComponentRegistry#engine()} knows and
 * every field of it the user sets — except the editor's camera, the one entity with a
 * {@link CameraComponent}, which belongs to the editor and not to the scene. Entities are
 * written inline, not as prefab references, so whatever was changed after they were made is
 * kept.</p>
 */
public final class SceneSerializer {

    private static final com.google.gson.Gson GSON =
        new GsonBuilder().setPrettyPrinting().create();

    private SceneSerializer() {}

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Serializes the ECS state directly into a memory JSON Object, as a file holds it. Used for
     * RAM backups — the scene kept before Play — and by {@link #save}.
     *
     * @param registry  the world to write
     * @param sceneName the value of the scene's {@code "name"}
     * @return the scene as a JSON object, in the format {@code SceneLoader} reads
     */
    public static JsonObject serializeScene(Registry registry, String sceneName) {
        JsonObject root = new JsonObject();
        root.addProperty("name", sceneName);

        JsonArray entities = new JsonArray();
        ComponentRegistry components = ComponentRegistry.engine();
        for (int entityId : registry.getEntities()) {
            if (registry.hasComponent(entityId, CameraComponent.class)) continue;   // the editor's own
            JsonObject entityObj = new JsonObject();
            entityObj.add("components", components.write(registry, entityId));
            entities.add(entityObj);
        }

        root.add("entities", entities);
        return root;
    }

    /**
     * Writes the scene's entities to {@code virtualPath}, as {@link #serializeScene} gives them.
     *
     * @param registry    the active ECS registry
     * @param virtualPath VFS path such as {@code "assets://data/scenes/level_01.scene"}
     * @param sceneName   human-readable scene name stored in the JSON root
     */
    public static void save(Registry registry, String virtualPath, String sceneName) {
        JsonObject root = serializeScene(registry, sceneName);
        File file = FileSystem.resolve(virtualPath);
        try {
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            try (FileWriter writer = new FileWriter(file)) {
                writer.write(GSON.toJson(root));
            }
            Logger.info(Logger.System.CORE,
                "Scene serialized: %d entities → %s", root.getAsJsonArray("entities").size(), file.getAbsolutePath());
        } catch (IOException e) {
            Logger.error(Logger.System.CORE,
                "Failed to write scene file [%s]: %s", virtualPath, e.getMessage());
        }
    }

}
