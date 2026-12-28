package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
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
        assertEquals("Cube #" + cube, registry.getComponent(back, NameComponent.class).name, "its name comes back with it");
    }

    @Test
    void entitiesWithNothingToDrawAreNotWritten() {
        Registry registry = new Registry();
        registry.addComponent(registry.createEntity(), new TransformComponent());   // a camera, say

        JsonObject snapshot = SceneSerializer.serializeScene(registry, "RAM_BACKUP");
        assertEquals(0, snapshot.getAsJsonArray("entities").size());
    }

    /** What v0.17 wrote is read, and written back with nothing changed. */
    @Test
    void aSceneOfV017IsReadAndWrittenBackTheSame() throws Exception {
        String saved;
        try (var in = getClass().getResourceAsStream("/scenes/v0.17.scene")) { saved = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        Registry registry = new Registry();
        SceneLoader.load(registry, JsonParser.parseString(saved).getAsJsonObject());
        String again = SceneSerializer.serializeScene(registry, "Edited Scene").toString();
        assertEquals(JsonParser.parseString(saved), JsonParser.parseString(again));
    }
}
