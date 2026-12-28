package com.aengine.ecs.serialization;

import com.aengine.ecs.Editable;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.Projection;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.ScriptComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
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
        assertEquals(List.of("NameComponent", "TransformComponent", "SpriteComponent", "MeshComponent",
            "CameraComponent", "ColliderComponent", "RigidbodyComponent", "ScriptComponent", "AudioSourceComponent"), components.names());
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
        CameraComponent camera = new CameraComponent();
        camera.projection = Projection.ORTHOGRAPHIC; camera.fov = 75; camera.height = 12; camera.near = 0.5f; camera.far = 300; camera.primary = false;
        registry.addComponent(e, camera);
        registry.addComponent(e, new NameComponent("Crate")); registry.addComponent(e, new MeshComponent(MeshComponent.CUBE, new Vector4f(0.1f, 0.2f, 0.3f, 0.4f)));
        registry.addComponent(e, t); registry.addComponent(e, s); registry.addComponent(e, c);
        registry.addComponent(e, rb); registry.addComponent(e, script); registry.addComponent(e, audio);

        JsonObject written = components.write(registry, e);
        Registry other = new Registry();
        int back = other.createEntity();
        List<String> problems = new ArrayList<>();
        components.read(other, back, written, problems::add);

        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(written, components.write(other, back), "all of it, whatever is added to a component later");
        assertEquals("Crate", other.getComponent(back, NameComponent.class).name);
        assertEquals(0.4f, other.getComponent(back, MeshComponent.class).color.w);
        assertEquals(new Vector3f(0, 90, 0), other.getComponent(back, TransformComponent.class).rotation);
        assertEquals(0.75f, other.getComponent(back, SpriteComponent.class).color.z);
        CameraComponent camera2 = other.getComponent(back, CameraComponent.class);
        assertEquals(Projection.ORTHOGRAPHIC, camera2.projection);
        assertEquals(12, camera2.height);
        assertFalse(camera2.primary);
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
        assertEquals(3.0f, rb.restitution, "outside 0 to 1: said, and used as it always was");
        ColliderComponent c = registry.getComponent(e, ColliderComponent.class);
        assertEquals(ColliderType.AABB, c.type);
        assertFalse(c.fitted, "a file from before there was such a thing keeps its size");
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

    @Test
    void aMeshIsOneOfThoseThereAre() {
        Registry registry = new Registry();
        int e = registry.createEntity();
        List<String> problems = new ArrayList<>();
        components.read(registry, e, json("{ \"MeshComponent\": { \"mesh\": \"teapot\" } }"), problems::add);
        assertEquals(MeshComponent.CUBE, registry.getComponent(e, MeshComponent.class).mesh);
        assertEquals(List.of("MeshComponent.mesh should be one of \"cube\", in quotes; got \"teapot\"; the default is kept"), problems);
        assertEquals(List.of("cube"), List.of(components.fields(MeshComponent.class).get(0).choices()));
    }

    public static final class Marked {
        public static int shared = 1;
        public transient int handle = 2;
        public int state = 3;
        @Editable(label = "Saved") public int saved = 4;
    }

    @Test
    void onlyMarkedFieldsAreWritten() {
        ComponentRegistry r = new ComponentRegistry();
        r.register(Marked.class, null);
        Registry registry = new Registry();
        int e = registry.createEntity();
        registry.addComponent(e, r.create(Marked.class));
        assertEquals(json("{ \"Marked\": { \"saved\": 4 } }"), r.write(registry, e));
    }

    @Test
    void readingANumberDoesNotBox() {
        RigidbodyComponent rb = new RigidbodyComponent();
        ComponentField mass = components.fields(RigidbodyComponent.class).get(0);
        ComponentField kinematic = components.fields(RigidbodyComponent.class).get(3);
        assertEquals("mass", mass.key());
        assertEquals("isKinematic", kinematic.key());
        float sum = 0.0f;
        for (int i = 0; i < 20_000; i++) sum += mass.number(rb) + (kinematic.check(rb) ? 1 : 0);   // compiled, and what it needs loaded
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 10_000; i++) sum += mass.number(rb) + (kinematic.check(rb) ? 1 : 0);
        long bytes = threads.getCurrentThreadAllocatedBytes() - before;
        assertEquals(30_000.0f, sum);
        assertTrue(bytes < 1_000, bytes + " bytes for 10,000 readings");
    }
}
