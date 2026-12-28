package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.TransformComponent;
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
 * <p>Only entities that possess a {@link TransformComponent} and a
 * {@link SpriteComponent} or a {@link MeshComponent} are written out — camera
 * entities and other infrastructure entities are intentionally excluded.</p>
 *
 * <p>Entities are written as inline component blocks (not prefab references)
 * to preserve any runtime mutations (colour changes, texture assignments, etc.)
 * that differ from the original prefab definition.</p>
 */
public final class SceneSerializer {

    private static final com.google.gson.Gson GSON =
        new GsonBuilder().setPrettyPrinting().create();

    private SceneSerializer() {}

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Serializes the ECS state directly into a memory JSON Object. Used for RAM backups.
     *
     * <p>Each entity with a transform and a sprite or a mesh is written inline with its
     * name, transform, sprite, mesh, collider, script and rigidbody (without velocity).</p>
     *
     * @param registry  the world to write
     * @param sceneName the value of the scene's {@code "name"}
     * @return the scene as a JSON object, in the format {@code SceneLoader} reads
     */
    public static JsonObject serializeScene(Registry registry, String sceneName) {
        JsonObject root = new JsonObject();
        root.addProperty("name", sceneName);

        JsonArray entities = new JsonArray();

        // Entities that are drawn: a transform and a sprite or a mesh. Cameras and the like are not scene content.
        var view = registry.getEntitiesWith(TransformComponent.class);
        for (int i = 0; i < view.size(); i++) {
            int entityId = view.get(i);
            if (!registry.hasComponent(entityId, SpriteComponent.class)
                    && !registry.hasComponent(entityId, MeshComponent.class)) continue;
            JsonObject entityObj = new JsonObject();
            entityObj.add("components", ComponentRegistry.engine().write(registry, entityId));
            entities.add(entityObj);
        }

        root.add("entities", entities);
        return root;
    }

    /**
     * Writes the current state of all renderable ECS entities to {@code virtualPath}.
     *
     * @param registry    the active ECS registry
     * @param virtualPath VFS path such as {@code "assets://data/scenes/level_01.scene"}
     * @param sceneName   human-readable scene name stored in the JSON root
     * @return whether it was written; if not, the log says why
     */
    public static boolean save(Registry registry, String virtualPath, String sceneName) {
        JsonObject root = serializeScene(registry, sceneName);
        File file = FileSystem.resolve(virtualPath);
        try {
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            try (FileWriter writer = new FileWriter(file)) {
                writer.write(GSON.toJson(root));
            }
            Logger.info(Logger.System.CORE,
                "Scene serialized: %d entities → %s", root.getAsJsonArray("entities").size(), file.getAbsolutePath());
            return true;
        } catch (IOException e) {
            Logger.error(Logger.System.CORE, e,
                "Failed to write scene file [%s]: %s", virtualPath, e.getMessage());
            return false;
        }
    }
}
