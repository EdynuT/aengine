package com.aengine.ecs.serialization;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileReader;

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
            Logger.error(Logger.System.CORE, e, "Failed to parse .scene format: %s. Reason: %s", virtualPath, e.getMessage());
        }
    }

    /**
     * Adds the entities of an already parsed scene to the registry.
     *
     * <p>The scene holds a {@code "name"} and an {@code "entities"} array. Each entity is
     * written in one of two ways:</p>
     * <ul>
     *   <li><b>Prefab</b> — {@code {"prefab": "<virtual path>", "transform": {...}}}: the
     *       prefab is instantiated through {@link PrefabLoader}, then any
     *       {@code position}, {@code rotation} or {@code scale} under {@code "transform"}
     *       replaces the prefab's value.</li>
     *   <li><b>Inline</b> — {@code {"components": {...}}}, as written by the editor.
     *       {@code TransformComponent}, {@code NameComponent}, {@code SpriteComponent}, {@code MeshComponent}, {@code ScriptComponent},
     *       {@code ColliderComponent} and {@code RigidbodyComponent} are read; rigidbody
     *       velocity is not.</li>
     * </ul>
     *
     * <p>An entry with neither {@code "prefab"} nor {@code "components"} is skipped.</p>
     *
     * @param activeRegistry the registry to add the entities to
     * @param root           the scene's root JSON object
     */
    public static void load(Registry activeRegistry, JsonObject root) {
        String sceneName = root.has("name") ? root.get("name").getAsString() : "Unnamed_Scene";
        Logger.info(Logger.System.CORE, "Mounting Scene Workspace: [%s]", sceneName);

        if (root.has("entities")) {
            JsonArray entities = root.getAsJsonArray("entities");
            
            for (JsonElement element : entities) {
                JsonObject entityData = element.getAsJsonObject();
                
                // =========================================================
                // MODE 1: Loading by Prefab (Empty Scene / Blueprint)
                // =========================================================
                if (entityData.has("prefab")) {
                    String prefabPath = entityData.get("prefab").getAsString();
                    
                    int entityId = PrefabLoader.instantiate(activeRegistry, prefabPath);
                    if (entityId == -1) continue;

                    if (entityData.has("transform")) {
                        JsonObject transformOverride = entityData.getAsJsonObject("transform");
                        TransformComponent transform = activeRegistry.getComponent(entityId, TransformComponent.class);
                        
                        if (transform != null) {
                            if (transformOverride.has("position")) {
                                JsonArray pos = transformOverride.getAsJsonArray("position");
                                transform.position.set(pos.get(0).getAsFloat(), pos.get(1).getAsFloat(), pos.get(2).getAsFloat());
                            }
                            if (transformOverride.has("rotation")) {
                                JsonArray rot = transformOverride.getAsJsonArray("rotation");
                                transform.rotation.set(rot.get(0).getAsFloat(), rot.get(1).getAsFloat(), rot.get(2).getAsFloat());
                            }
                            if (transformOverride.has("scale")) {
                                JsonArray scale = transformOverride.getAsJsonArray("scale");
                                transform.scale.set(scale.get(0).getAsFloat(), scale.get(1).getAsFloat(), scale.get(2).getAsFloat());
                            }
                        }
                    }
                } 
                // =========================================================
                // MODE 2: Inline Loading (File saved by the Editor / RAM Backup)
                // =========================================================
                else if (entityData.has("components")) {
                    JsonObject components = entityData.getAsJsonObject("components");
                    int entityId = activeRegistry.createEntity();

                    // Read TransformComponent
                    if (components.has("TransformComponent")) {
                        JsonObject tObj = components.getAsJsonObject("TransformComponent");
                        TransformComponent t = new TransformComponent();
                        if (tObj.has("position")) {
                            JsonArray pos = tObj.getAsJsonArray("position");
                            t.position.set(pos.get(0).getAsFloat(), pos.get(1).getAsFloat(), pos.get(2).getAsFloat());
                        }
                        if (tObj.has("rotation")) {
                            JsonArray rot = tObj.getAsJsonArray("rotation");
                            t.rotation.set(rot.get(0).getAsFloat(), rot.get(1).getAsFloat(), rot.get(2).getAsFloat());
                        }
                        if (tObj.has("scale")) {
                            JsonArray scale = tObj.getAsJsonArray("scale");
                            t.scale.set(scale.get(0).getAsFloat(), scale.get(1).getAsFloat(), scale.get(2).getAsFloat());
                        }
                        activeRegistry.addComponent(entityId, t);
                    }

                    // Read SpriteComponent, as a prefab's is read: without it every entity
                    // leaving Play mode came back with no sprite (KNOWN_ISSUES #1).
                    if (components.has("SpriteComponent")) {
                        activeRegistry.addComponent(entityId,
                            PrefabLoader.readSprite(components.getAsJsonObject("SpriteComponent")));
                    }

                    // Read NameComponent, as a prefab's is read.
                    if (components.has("NameComponent")) {
                        activeRegistry.addComponent(entityId,
                            PrefabLoader.readName(components.getAsJsonObject("NameComponent")));
                    }

                    // Read MeshComponent, as a prefab's is read.
                    if (components.has("MeshComponent")) {
                        activeRegistry.addComponent(entityId,
                            PrefabLoader.readMesh(components.getAsJsonObject("MeshComponent")));
                    }

                    // Read ScriptComponent
                    if (components.has("ScriptComponent")) {
                        JsonObject scriptObj = components.getAsJsonObject("ScriptComponent");
                        com.aengine.ecs.components.ScriptComponent scriptCmp = new com.aengine.ecs.components.ScriptComponent();
                        
                        if (scriptObj.has("scriptPath")) {
                            scriptCmp.scriptPath = scriptObj.get("scriptPath").getAsString();
                        }
                        
                        // O internalRuntimeState começa a null. O ScriptSystem fará a compilação no primeiro frame.
                        activeRegistry.addComponent(entityId, scriptCmp);
                    }

                    // Read ColliderComponent
                    if (components.has("ColliderComponent")) {
                        JsonObject cObj = components.getAsJsonObject("ColliderComponent");
                        
                        // 1. Extraction of the collider type from the JSON, with a fallback to AABB if not specified
                        ColliderType cType = ColliderType.AABB; // Fallback nativo
                        if (cObj.has("type")) {
                            cType = ColliderType.valueOf(cObj.get("type").getAsString());
                        }
                        
                        // 2. Instantiation of the ColliderComponent with the extracted type
                        ColliderComponent c = new ColliderComponent(cType);
                        
                        // 3. Filling vectors and flags
                        if (cObj.has("size")) { 
                            JsonArray arr = cObj.getAsJsonArray("size"); 
                            c.size.set(arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat()); 
                        }
                        if (cObj.has("offset")) { 
                            JsonArray arr = cObj.getAsJsonArray("offset"); 
                            c.offset.set(arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat()); 
                        }
                        if (cObj.has("isTrigger")) {
                            c.isTrigger = cObj.get("isTrigger").getAsBoolean();
                        }
                        
                        activeRegistry.addComponent(entityId, c);
                    }

                    // Read RigidbodyComponent
                    if (components.has("RigidbodyComponent")) {
                        JsonObject rbObj = components.getAsJsonObject("RigidbodyComponent");
                        RigidbodyComponent rb = new RigidbodyComponent();
                        if (rbObj.has("mass")) { 
                            rb.mass = rbObj.get("mass").getAsFloat();
                            // In a real scenario, you might want to recalculate inverse mass here
                            // if it's cached in the component logic. 
                        }
                        if (rbObj.has("friction")) rb.friction = rbObj.get("friction").getAsFloat();
                        if (rbObj.has("restitution")) rb.restitution = rbObj.get("restitution").getAsFloat();
                        if (rbObj.has("isKinematic")) rb.isKinematic = rbObj.get("isKinematic").getAsBoolean();
                        activeRegistry.addComponent(entityId, rb);
                    }
                }
            }
        }
        Logger.info(Logger.System.CORE, "Scene [%s] loaded successfully into active ECS.", sceneName);
    }
}
