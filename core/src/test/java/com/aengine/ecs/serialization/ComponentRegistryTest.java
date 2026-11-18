package com.aengine.ecs.serialization;

import com.aengine.ecs.Editable;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.ScriptComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every component described once: written, read back, and read strictly. */
class ComponentRegistryTest {

    private final ComponentRegistry components = ComponentRegistry.engine();

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void theEngineKnowsItsComponentsInOrder() {
        assertEquals(List.of("TransformComponent", "SpriteComponent", "ColliderComponent",
            "RigidbodyComponent", "ScriptComponent", "AudioSourceComponent"), components.names());
        assertEquals(List.of("position", "rotation", "scale"),
            components.fields(TransformComponent.class).stream().map(ComponentField::key).toList(),
            "fields in the order they are declared");
        assertEquals("texture", components.fields(SpriteComponent.class).get(0).key(), "the key files already use");
    }

    @Test
    void everyComponentComesBackAsItWasWritten() {
        Registry registry = new Registry();
        int e = registry.createEntity();
        TransformComponent t = new TransformComponent();
        t.position.set(1, 2, 3); t.rotation.set(0, 90, 0); t.scale.set(2, 2, 2);
        SpriteComponent s = new SpriteComponent();
        s.color.set(0.25f, 0.5f, 0.75f, 1.0f);
        ColliderComponent c = new ColliderComponent(ColliderType.OBB);
        c.size.set(3, 1, 0.5f); c.offset.set(0, 1, 0); c.isTrigger = true;
        RigidbodyComponent rb = new RigidbodyComponent();
        rb.mass = 2.5f; rb.restitution = 0.4f; rb.friction = 0.6f; rb.isKinematic = true;
        ScriptComponent script = new ScriptComponent();
        script.scriptPath = "assets://data/scripts/patrol.lua";
        AudioSourceComponent audio = new AudioSourceComponent();
        audio.audioPath = "assets://baked/audio/boom.aaud"; audio.gain = 0.5f; audio.loop = true; audio.maxDistance = 80;
        registry.addComponent(e, t); registry.addComponent(e, s); registry.addComponent(e, c);
        registry.addComponent(e, rb); registry.addComponent(e, script); registry.addComponent(e, audio);

        JsonObject written = components.write(registry, e);
        Registry other = new Registry();
        int back = other.createEntity();
        List<String> problems = new ArrayList<>();
        components.read(other, back, written, problems::add);

        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(new Vector3f(0, 90, 0), other.getComponent(back, TransformComponent.class).rotation);
        assertEquals(0.75f, other.getComponent(back, SpriteComponent.class).color.z);
        ColliderComponent c2 = other.getComponent(back, ColliderComponent.class);
        assertEquals(ColliderType.OBB, c2.type);
        assertEquals(new Vector3f(3, 1, 0.5f), c2.size);
        assertTrue(c2.isTrigger);
        assertEquals(0.4f, other.getComponent(back, RigidbodyComponent.class).restitution);
        assertEquals("assets://data/scripts/patrol.lua", other.getComponent(back, ScriptComponent.class).scriptPath);
        AudioSourceComponent a2 = other.getComponent(back, AudioSourceComponent.class);
        assertEquals("assets://baked/audio/boom.aaud", a2.audioPath);
        assertTrue(a2.loop);
        assertEquals(80.0f, a2.maxDistance);
    }

    @Test
    void runtimeStateIsNeverWritten() {
        Registry registry = new Registry();
        int e = registry.createEntity();
        RigidbodyComponent rb = new RigidbodyComponent();
        rb.velocity.set(5, 0, 0);
        registry.addComponent(e, rb);
        JsonObject written = components.write(registry, e).getAsJsonObject("RigidbodyComponent");
        assertFalse(written.has("velocity"));
        assertFalse(written.has("netForce"));
    }

    @Test
    void aWrongValueCostsThatValueOnly() {
        Registry registry = new Registry();
        int e = registry.createEntity();
        List<String> problems = new ArrayList<>();
        components.read(registry, e, json("""
            { "RigidbodyComponent": { "mass": "heavy", "friction": 0.9, "restitution": 3, "colour": 1 },
              "ColliderComponent":  { "type": "CAPSULE", "size": [1, 2], "isTrigger": "yes" },
              "TransformComponent": { "position": [1e39, 0, 0], "scale": [2, 2, 2] },
              "LightComponent":     { "intensity": 1 } }
            """), problems::add);

        RigidbodyComponent rb = registry.getComponent(e, RigidbodyComponent.class);
        assertEquals(1.0f, rb.mass, "a string is not a number: the default stays");
        assertEquals(0.9f, rb.friction, "the right value beside it is used");
        assertEquals(0.0f, rb.restitution, "outside 0 to 1");
        ColliderComponent c = registry.getComponent(e, ColliderComponent.class);
        assertEquals(ColliderType.AABB, c.type);
        assertEquals(new Vector3f(0.5f, 0.5f, 0.5f), c.size);
        TransformComponent t = registry.getComponent(e, TransformComponent.class);
        assertEquals(new Vector3f(0, 0, 0), t.position, "too large for a float");
        assertEquals(new Vector3f(2, 2, 2), t.scale);
        assertEquals(8, problems.size(), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("too large for a float")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("\"AABB\", \"OBB\" or \"SPHERE\"")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.startsWith("LightComponent is not a component")), problems.toString());
    }

    @Test
    void readingOntoAComponentChangesOnlyTheFieldsWritten() {
        // A scene overriding a prefab's values.
        Registry registry = new Registry();
        int e = registry.createEntity();
        TransformComponent t = new TransformComponent();
        t.position.set(1, 1, 1); t.scale.set(3, 3, 3);
        registry.addComponent(e, t);
        components.read(registry, e, json("{ \"TransformComponent\": { \"position\": [5, 0, 0] } }"), p -> { });
        assertEquals(new Vector3f(5, 0, 0), t.position);
        assertEquals(new Vector3f(3, 3, 3), t.scale, "untouched");
    }

    public static final class PrivateField { @Editable(label = "x") private float x; }
    public static final class WrongType { @Editable(label = "list") public List<String> list; }
    public static final class MutableVector { @Editable(label = "v") public Vector3f v = new Vector3f(); }
    public static final class NoEmptyConstructor { public NoEmptyConstructor(int a) { } }

    @Test
    void aComponentTheRegistryCannotHandleIsRefusedAtStartup() {
        ComponentRegistry r = new ComponentRegistry();
        assertThrows(IllegalStateException.class, () -> r.register(PrivateField.class, null));
        assertThrows(IllegalStateException.class, () -> r.register(WrongType.class, null));
        assertThrows(IllegalStateException.class, () -> r.register(MutableVector.class, null));
        assertThrows(IllegalStateException.class, () -> r.register(NoEmptyConstructor.class, null));
        assertNotNull(r.names());
    }
}
