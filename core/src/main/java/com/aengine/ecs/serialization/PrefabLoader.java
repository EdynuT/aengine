package com.aengine.ecs.serialization;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.ScriptComponent;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.joml.Vector3f;

import java.io.File;
import java.io.FileReader;

/**
 * Creates entities from prefab files: JSON descriptions of one entity and its components.
 *
 * <p>A prefab looks like this; every key is optional:</p>
 * <pre>{@code
 * {
 *   "name": "Crate",
 *   "components": {
 *     "TransformComponent": { "position": [0,0,0], "rotation": [0,0,0], "scale": [1,1,1] },
 *     "SpriteComponent":    { "texture": "assets://baked/textures/box.atex", "color": [1,1,1,1] },
 *     "ColliderComponent":  { "type": "AABB", "size": [0.5,0.5,0.5], "offset": [0,0,0] },
 *     "RigidbodyComponent": { "mass": 1, "restitution": 0, "friction": 0.2,
 *                             "isKinematic": false, "velocity": [0,0,0] },
 *     "ScriptComponent":    { "scriptPath": "assets://scripts/crate.lua" }
 *   }
 * }
 * }</pre>
 *
 * <p>Component keys that are not listed above are ignored. {@code isTrigger} on the
 * collider is not read from prefabs.</p>
 */
public class PrefabLoader {

    private static final Gson gson = new Gson();

    private PrefabLoader() {}

    /**
     * Reads a prefab file and creates one entity from it in the given registry.
     *
     * <p>If the file cannot be parsed part-way through, the entity already created is
     * left in the registry with the components added so far, and {@code -1} is returned.</p>
     *
     * @param activeRegistry the registry to create the entity in
     * @param virtualPath    virtual path of the prefab file, resolved through
     *                       {@link com.aengine.utils.FileSystem#resolve(String)}
     * @return the new entity ID, or {@code -1} if the file is missing or invalid (the
     *         error is logged)
     */
    public static int instantiate(Registry activeRegistry, String virtualPath) {
        File file = FileSystem.resolve(virtualPath);
        
        if (!file.exists()) {
            Logger.error(Logger.System.CORE, "Prefab allocation failed. File not found: %s", file.getAbsolutePath());
            return -1;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonObject root = gson.fromJson(reader, JsonObject.class);
            String entityName = root.has("name") ? root.get("name").getAsString() : "Unnamed_Entity";
            
            // Call createEntity on the passed instance, not the class
            int entityId = activeRegistry.createEntity();
            Logger.debug(Logger.System.CORE, "Instantiating Prefab [%s] to Entity ID: %d", entityName, entityId);

            if (root.has("components")) {
                JsonObject components = root.getAsJsonObject("components");

                // Parse Transform
                if (components.has("TransformComponent")) {
                    JsonObject transformData = components.getAsJsonObject("TransformComponent");
                    TransformComponent transform = new TransformComponent();
                    
                    fillVector3(transformData, "position", transform.position);
                    fillVector3(transformData, "rotation", transform.rotation);
                    fillVector3(transformData, "scale", transform.scale);
                    
                    activeRegistry.addComponent(entityId, transform);
                }

                // Parse Sprite
                if (components.has("SpriteComponent")) {
                    activeRegistry.addComponent(entityId, readSprite(components.getAsJsonObject("SpriteComponent")));
                }
                
                // Parse Name
                if (components.has("NameComponent")) {
                    activeRegistry.addComponent(entityId, readName(components.getAsJsonObject("NameComponent")));
                }

                // Parse Mesh
                if (components.has("MeshComponent")) {
                    activeRegistry.addComponent(entityId, readMesh(components.getAsJsonObject("MeshComponent")));
                }

                // Parse Collider
                if (components.has("ColliderComponent")) {
                    JsonObject colData = components.getAsJsonObject("ColliderComponent");
                    
                    // Extract enumerated type (Default: AABB)
                    String typeStr = colData.has("type") ? colData.get("type").getAsString() : "AABB";
                    ColliderType type = ColliderType.valueOf(typeStr);
                    
                    ColliderComponent collider = new ColliderComponent(type);
                    
                    fillVector3(colData, "size", collider.size);
                    fillVector3(colData, "offset", collider.offset);
                    
                    activeRegistry.addComponent(entityId, collider);
                }

                // Parse Rigidbody
                if (components.has("RigidbodyComponent")) {
                    JsonObject rigidData = components.getAsJsonObject("RigidbodyComponent");
                    RigidbodyComponent rb = new RigidbodyComponent();
                    
                    if (rigidData.has("mass")) rb.mass = rigidData.get("mass").getAsFloat();
                    if (rigidData.has("restitution")) rb.restitution = rigidData.get("restitution").getAsFloat();
                    if (rigidData.has("friction")) rb.friction = rigidData.get("friction").getAsFloat();
                    if (rigidData.has("isKinematic")) rb.isKinematic = rigidData.get("isKinematic").getAsBoolean();
                    
                    fillVector3(rigidData, "velocity", rb.velocity);
                    
                    activeRegistry.addComponent(entityId, rb);
                }
                
                // Parse Script
                if (components.has("ScriptComponent")) {
                    JsonObject scriptData = components.getAsJsonObject("ScriptComponent");
                    ScriptComponent script = new ScriptComponent();
                    
                    if (scriptData.has("scriptPath")) {
                        script.scriptPath = scriptData.get("scriptPath").getAsString();
                    }
                    
                    activeRegistry.addComponent(entityId, script);
                }
            }

            return entityId;

        } catch (Exception e) {
            Logger.error(Logger.System.CORE, e, "Failed to parse .entity format: %s. Reason: %s", virtualPath, e.getMessage());
            return -1;
        }
    }

    // Helper updated to use JOML Vector3f instead of float[]
    /**
     * A sprite from its JSON — {@code "texture"} and {@code "color"}, both optional — as a
     * prefab and a scene saved by the editor write it. The texture is requested from the
     * {@link com.aengine.graphics.AssetManager}, which loads it in the background.
     */
    static SpriteComponent readSprite(JsonObject spriteData) {
        SpriteComponent sprite = new SpriteComponent();
        if (spriteData.has("texture")) {
            String texturePath = spriteData.get("texture").getAsString();
            sprite.texture = com.aengine.graphics.AssetManager.getTexture(texturePath);
            sprite.texturePath = texturePath;
        }
        if (spriteData.has("color")) {
            JsonArray colorArray = spriteData.getAsJsonArray("color");
            sprite.color.x = colorArray.get(0).getAsFloat();
            sprite.color.y = colorArray.get(1).getAsFloat();
            sprite.color.z = colorArray.get(2).getAsFloat();
            sprite.color.w = colorArray.get(3).getAsFloat();
        }
        return sprite;
    }

    /** A name from its JSON, {@code {"name": "..."}}; without {@code "name"}, the empty name. */
    static NameComponent readName(JsonObject nameData) {
        return new NameComponent(nameData.has("name") ? nameData.get("name").getAsString() : "");
    }

    /**
     * A mesh from its JSON — {@code "mesh"} and {@code "color"}, both optional — as a prefab
     * and a scene saved by the editor write it. Without {@code "mesh"} it is the cube.
     */
    static MeshComponent readMesh(JsonObject meshData) {
        MeshComponent mesh = new MeshComponent();
        if (meshData.has("mesh")) {
            mesh.mesh = meshData.get("mesh").getAsString();
        }
        if (meshData.has("color")) {
            JsonArray colorArray = meshData.getAsJsonArray("color");
            mesh.color.set(colorArray.get(0).getAsFloat(), colorArray.get(1).getAsFloat(),
                           colorArray.get(2).getAsFloat(), colorArray.get(3).getAsFloat());
        }
        return mesh;
    }

    private static void fillVector3(JsonObject source, String key, Vector3f targetVector) {
        if (source.has(key)) {
            JsonArray array = source.getAsJsonArray(key);
            targetVector.x = array.get(0).getAsFloat();
            targetVector.y = array.get(1).getAsFloat();
            targetVector.z = array.get(2).getAsFloat();
        }
    }
}
