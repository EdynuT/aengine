package com.aengine.editor;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.SceneLoader;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** A scene written by the editor and read back, as entering and leaving Play mode does. */
class SceneRoundTripTest {

    @Test
    void anEntityComesBackWithItsSpriteAfterPlay() {
        Registry registry = new Registry();
        int entity = registry.createEntity();
        TransformComponent t = new TransformComponent();
        t.position.set(1.0f, 2.0f, 0.0f);
        registry.addComponent(entity, t);
        SpriteComponent sprite = new SpriteComponent();
        sprite.color.set(0.25f, 0.5f, 0.75f, 1.0f);
        registry.addComponent(entity, sprite);

        JsonObject snapshot = SceneSerializer.serializeScene(registry, "RAM_BACKUP");
        registry.clearScene();
        SceneLoader.load(registry, snapshot);

        var view = registry.getEntitiesWith(TransformComponent.class, SpriteComponent.class);
        assertEquals(1, view.size(), "the entity keeps its sprite (KNOWN_ISSUES #1)");
        SpriteComponent back = registry.getComponent(view.get(0), SpriteComponent.class);
        assertNotNull(back);
        assertEquals(0.5f, back.color.y);
        assertEquals(2.0f, registry.getComponent(view.get(0), TransformComponent.class).position.y);

        // A second Play and Stop keeps it too: the entity is still written out.
        JsonObject again = SceneSerializer.serializeScene(registry, "RAM_BACKUP");
        registry.clearScene();
        SceneLoader.load(registry, again);
        assertEquals(1, registry.getEntitiesWith(TransformComponent.class, SpriteComponent.class).size());
    }

    @Test
    void aCubeComesBackWithItsMeshAndNoSprite() {
        Registry registry = new Registry();
        int cube = EntityFactory.createCube(registry, 3.0f, -1.0f, -2.0f);
        registry.getComponent(cube, MeshComponent.class).color.set(0.1f, 0.2f, 0.3f, 1.0f);

        JsonObject snapshot = SceneSerializer.serializeScene(registry, "RAM_BACKUP");
        registry.clearScene();
        SceneLoader.load(registry, snapshot);

        var view = registry.getEntitiesWith(TransformComponent.class, MeshComponent.class);
        assertEquals(1, view.size(), "a mesh-only entity is written out and read back");
        int back = view.get(0);
        MeshComponent mesh = registry.getComponent(back, MeshComponent.class);
        assertEquals(MeshComponent.CUBE, mesh.mesh);
        assertEquals(0.2f, mesh.color.y);
        assertEquals(-2.0f, registry.getComponent(back, TransformComponent.class).position.z);
        assertFalse(registry.hasComponent(back, SpriteComponent.class), "a cube is not a sprite");
        assertEquals("Cube #" + (cube + 1), registry.getComponent(back, NameComponent.class).name, "its name comes back with it");
    }

    @Test
    void entitiesWithNothingToDrawAreWrittenToo() {
        Registry registry = new Registry();
        int wall = registry.createEntity(), named = registry.createEntity();
        registry.addComponent(wall, new TransformComponent());
        registry.addComponent(wall, new ColliderComponent());
        registry.addComponent(named, new NameComponent("Marker"));
        Registry back = saveAndLoad(registry);
        assertEquals(2, back.getEntityCount());
        assertEquals(1, back.getEntitiesWith(TransformComponent.class, ColliderComponent.class).size());
    }

    @Test
    void aCameraIsSavedAndReadBack() {
        Registry registry = new Registry();
        int car = registry.createEntity(), camera = registry.createEntity();
        registry.addComponent(car, new NameComponent("Car"));
        registry.addComponent(camera, new NameComponent("Eye"));
        registry.addComponent(car, new TransformComponent());
        registry.addComponent(camera, new TransformComponent());
        CameraComponent held = new CameraComponent();
        held.fov = 75;
        registry.addComponent(camera, held);
        EntityTree.put(registry, camera, car);
        String text = SceneSerializer.serializeScene(registry, "s").toString();
        Registry other = new Registry();
        SceneLoader.load(other, JsonParser.parseString(text).getAsJsonObject());
        assertEquals(75, other.getComponent(CameraComponent.inUse(other), CameraComponent.class).fov);
        assertEquals(text, SceneSerializer.serializeScene(other, "s").toString());
    }

    /** A plugin that is not installed, a field of a later version: the file keeps them. */
    @Test
    void whatTheEngineDoesNotKnowIsWrittenBackAsItWas() {
        JsonObject scene = JsonParser.parseString("""
            { "entities": [ { "components": {
                "NameComponent": { "name": "Lamp" },
                "LightComponent": { "intensity": 3, "tint": [1, 0.5] },
                "Broken": 7,
                "RigidbodyComponent": { "mass": 2, "drag": 0.5 } } } ] }
            """).getAsJsonObject();
        Registry registry = new Registry();
        SceneLoader.load(registry, scene);
        Registry again = saveAndLoad(saveAndLoad(registry));
        var components = SceneSerializer.serializeScene(again, "s").getAsJsonArray("entities").get(0).getAsJsonObject().getAsJsonObject("components");
        assertEquals(JsonParser.parseString("{ \"intensity\": 3, \"tint\": [1, 0.5] }"), components.get("LightComponent"));
        assertEquals(7, components.get("Broken").getAsInt());
        assertEquals(0.5f, components.getAsJsonObject("RigidbodyComponent").get("drag").getAsFloat());
        assertEquals(2.0f, components.getAsJsonObject("RigidbodyComponent").get("mass").getAsFloat());

        int lamp = 0;
        again.removeComponent(lamp, RigidbodyComponent.class);
        components = SceneSerializer.serializeScene(again, "s").getAsJsonArray("entities").get(0).getAsJsonObject().getAsJsonObject("components");
        assertFalse(components.has("RigidbodyComponent"), "a component taken off is not brought back by its unknown field");
    }

    @Test
    void whatIsInsideIsWrittenInside() {
        JsonObject scene = JsonParser.parseString("""
            { "name": "s", "entities": [
              { "components": { "NameComponent": { "name": "Car" }, "TransformComponent": { "position": [10.0, 0.0, 0.0], "rotation": [0.0, 30.0, 0.0], "scale": [2.0, 2.0, 2.0] } },
                "children": [
                  { "components": { "NameComponent": { "name": "Wheel" }, "TransformComponent": { "position": [1.1, 0.0, 0.0], "rotation": [0.0, 0.0, 0.0], "scale": [1.0, 1.0, 1.0] } },
                    "children": [ { "components": { "NameComponent": { "name": "Tyre" } } } ] },
                  { "components": { "NameComponent": { "name": "Door" } } } ] },
              { "components": { "NameComponent": { "name": "Tree" } } } ] }
            """).getAsJsonObject();
        Registry registry = new Registry();
        SceneLoader.load(registry, scene);
        assertEquals(scene, JsonParser.parseString(SceneSerializer.serializeScene(registry, "s").toString()));
    }

    /** What an entity says beside its components, and a prefab whose file is not there. */
    @Test
    void whatAnEntryHoldsBesideIsWrittenBack() {
        com.aengine.utils.FileSystem.mountProject(System.getProperty("java.io.tmpdir"));
        JsonObject scene = JsonParser.parseString("""
            { "entities": [
              { "components": {}, "layer": 3 },
              { "prefab": "no such file.entity", "transform": { "position": [1, 2, 3] } } ] }
            """).getAsJsonObject();
        Registry registry = new Registry();
        SceneLoader.load(registry, scene);
        var entities = SceneSerializer.serializeScene(saveAndLoad(registry), "s").getAsJsonArray("entities");
        assertEquals(3, entities.get(0).getAsJsonObject().get("layer").getAsInt());
        JsonObject missing = entities.get(1).getAsJsonObject();
        assertEquals("no such file.entity", missing.get("prefab").getAsString());
        assertEquals(2, missing.getAsJsonObject("components").getAsJsonObject("TransformComponent").getAsJsonArray("position").get(1).getAsFloat());
    }

    private static Registry saveAndLoad(Registry registry) {
        Registry back = new Registry();
        SceneLoader.load(back, JsonParser.parseString(SceneSerializer.serializeScene(registry, "s").toString()).getAsJsonObject());
        return back;
    }

    /** What v0.17 wrote is read, and written back with nothing changed but the names it did not have. */
    @Test
    void aSceneOfV017IsReadAndWrittenBackTheSame() throws Exception {
        String saved;
        try (var in = getClass().getResourceAsStream("/scenes/v0.17.scene")) { saved = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        Registry registry = new Registry();
        SceneLoader.load(registry, JsonParser.parseString(saved).getAsJsonObject());
        String again = SceneSerializer.serializeScene(registry, "Edited Scene").toString();
        JsonObject expected = JsonParser.parseString(saved).getAsJsonObject();
        for (int i = 0; i < 2; i++) {
            JsonObject name = new JsonObject();
            name.addProperty("name", "Entity #" + (i + 1));
            expected.getAsJsonArray("entities").get(i).getAsJsonObject().getAsJsonObject("components").add("NameComponent", name);
        }
        expected.addProperty("rotationOrder", "YXZ");   // the one it is written in now
        // What a body and a collider have gained since, as a new one has it.
        for (var entity : expected.getAsJsonArray("entities")) {
            JsonObject body = entity.getAsJsonObject().getAsJsonObject("components").getAsJsonObject("RigidbodyComponent");
            JsonObject collider = entity.getAsJsonObject().getAsJsonObject("components").getAsJsonObject("ColliderComponent");
            if (collider != null) collider.addProperty("fitted", false);
            if (body == null) continue;
            body.addProperty("gravity", "VARIABLE");
            body.addProperty("airResistance", 0.2);
            body.addProperty("fallSpeed", 10.0);
        }
        assertEquals(expected, JsonParser.parseString(again));
    }
}
