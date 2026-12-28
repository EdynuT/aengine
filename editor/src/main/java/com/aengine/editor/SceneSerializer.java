package com.aengine.editor;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.UnknownComponents;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.ecs.serialization.SceneLoader;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/**
 * Serialises the live ECS state back to the scene JSON format understood by
 * {@link com.aengine.ecs.serialization.SceneLoader}.
 *
 * <p>Every entity is written but the editor's camera, and every component that
 * {@link ComponentRegistry#engine()} describes, with what was read and not understood.</p>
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
     * <p>Entities are written by number, lowest first, each inline with its components and,
     * in {@code "children"}, the entities inside it.</p>
     *
     * @param registry  the world to write
     * @param sceneName the value of the scene's {@code "name"}
     * @return the scene as a JSON object, in the format {@code SceneLoader} reads
     */
    public static JsonObject serializeScene(Registry registry, String sceneName) {
        JsonObject root = new JsonObject();
        root.addProperty("name", sceneName);

        JsonArray entities = new JsonArray();
        Registry.FastEntityView all = new Registry.FastEntityView();
        registry.entities(all);
        Map<Integer, JsonObject> written = new HashMap<>();
        for (int i = 0; i < all.size(); i++) {
            int entity = all.get(i);
            if (registry.hasComponent(entity, CameraComponent.class)) continue;   // the editor's own
            UnknownComponents unknown = registry.getComponent(entity, UnknownComponents.class);
            JsonObject entry = unknown == null ? new JsonObject() : unknown.entry.deepCopy();
            entry.add("components", ComponentRegistry.engine().write(registry, entity));
            written.put(entity, entry);
        }
        for (int i = 0; i < all.size(); i++) {
            JsonObject entry = written.get(all.get(i));
            if (entry == null) continue;
            JsonObject parent = written.get(EntityTree.parentOf(registry, all.get(i)));
            if (parent == null) {
                entities.add(entry);
            } else {
                if (!parent.has("children")) parent.add("children", new JsonArray());
                parent.getAsJsonArray("children").add(entry);
            }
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
        Path file = FileSystem.resolve(virtualPath).toPath();
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            if (Files.exists(file)) {
                file = file.toRealPath();   // a link stays one, and what it points at is written
                keepWhatIsThere(file, root);
            }
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Logger.info(Logger.System.CORE,
                "Scene serialized: %d entities → %s", root.getAsJsonArray("entities").size(), file.toAbsolutePath());
            return true;
        } catch (IOException e) {
            Logger.error(Logger.System.CORE, e,
                "Failed to write scene file [%s]: %s", virtualPath, e.getMessage());
            return false;
        }
    }

    /**
     * Before a scene file is written over: what it says besides its entities goes into the new
     * one, and one that cannot be read, which the editor could not show, is copied beside it.
     */
    private static void keepWhatIsThere(Path file, JsonObject root) throws IOException {
        try {
            JsonObject old = SceneLoader.parse(Files.readString(file, StandardCharsets.UTF_8));
            for (Map.Entry<String, JsonElement> e : old.entrySet()) {
                if (!e.getKey().equals("entities")) root.add(e.getKey(), e.getValue());
            }
        } catch (JsonParseException | CharacterCodingException e) {
            Path copy = file.resolveSibling(file.getFileName() + ".unreadable");
            for (int i = 2; Files.exists(copy); i++) copy = file.resolveSibling(file.getFileName() + ".unreadable-" + i);
            Files.copy(file, copy);
            Logger.warn(Logger.System.CORE, "%s could not be read, so it was copied to %s before being written over", file, copy.getFileName());
        }
    }
}
