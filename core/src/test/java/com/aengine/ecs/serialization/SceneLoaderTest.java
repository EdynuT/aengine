package com.aengine.ecs.serialization;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.utils.FileSystem;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.StringJoiner;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Entities inside entities in the files, and that one that is wrong costs no other. */
class SceneLoaderTest {

    @TempDir Path project;
    private final Registry registry = new Registry();

    @BeforeEach
    void mount() { FileSystem.mountProject(project.toString()); }

    private static String named(String name, String more) {
        return "{ \"components\": { \"NameComponent\": { \"name\": \"" + name + "\" } }" + more + " }";
    }

    private static JsonObject json(String text) { return JsonParser.parseString(text).getAsJsonObject(); }

    private void load(String... entities) {
        SceneLoader.load(registry, json("{ \"entities\": [" + String.join(",", entities) + "] }"));
    }

    /** The tree as "a(b c(d)) e". */
    private String tree() { return level(EntityTree.NONE); }

    private String level(int parent) {
        Registry.FastEntityView all = new Registry.FastEntityView();
        registry.entities(all);
        StringJoiner out = new StringJoiner(" ");
        for (int i = 0; i < all.size(); i++) {
            if (EntityTree.parentOf(registry, all.get(i)) != parent) continue;
            String inside = level(all.get(i));
            out.add(registry.getComponent(all.get(i), NameComponent.class).name + (inside.isEmpty() ? "" : "(" + inside + ")"));
        }
        return out.toString();
    }

    @Test
    void entitiesInsideEntities() {
        load(named("a", ", \"children\": [" + named("b", "") + ", " + named("c", ", \"children\": [" + named("d", "") + "]") + "]"), named("e", ""));
        assertEquals("a(b c(d)) e", tree());
    }

    @Test
    void aChildsTransformIsMeasuredFromItsParent() {
        load("{ \"components\": { \"TransformComponent\": { \"position\": [10, 0, 0] } }, \"children\": ["
            + "{ \"components\": { \"TransformComponent\": { \"position\": [1, 2, 3] } } } ] }");
        assertEquals(1, registry.getComponent(1, TransformComponent.class).position.x);
        assertEquals(11, EntityTree.world(registry, 1, new org.joml.Matrix4f()).m30());
    }

    @Test
    void childrenThatAreNotAListAreAProblemAndNoMore() {
        load(named("a", ", \"children\": 7"), named("b", ""));
        assertEquals("a b", tree());
    }

    @Test
    void aChildThatIsNotAnObjectIsSkippedAndTheOthersLoad() {
        load(named("a", ", \"children\": [3, null, {}, " + named("b", "") + "]"));
        assertEquals("a(b)", tree());
    }

    @Test
    void whatNestsTooDeepIsPutBesideAndNothingIsLost() {
        int levels = EntityTree.DEEPEST + 10;
        String text = named("last", "");
        for (int i = 1; i < levels; i++) text = named("e", ", \"children\": [" + text + "]");
        load(text);
        assertEquals(levels, registry.getEntityCount());
    }

    @Test
    void aPrefabMayHoldEntitiesAndOtherPrefabs() throws Exception {
        Files.writeString(project.resolve("wheel.entity"), "{ \"name\": \"wheel\", \"children\": [" + named("tyre", "") + "] }");
        Files.writeString(project.resolve("car.entity"), "{ \"name\": \"car\", \"children\": [ { \"prefab\": \"wheel.entity\" }, { \"prefab\": \"wheel.entity\" } ] }");
        load("{ \"prefab\": \"car.entity\", \"children\": [" + named("driver", "") + "] }");
        assertEquals("car(wheel(tyre) wheel(tyre) driver)", tree());
    }

    @Test
    void aPrefabInsideItselfIsRefused() throws Exception {
        Files.writeString(project.resolve("a.entity"), "{ \"name\": \"a\", \"children\": [ { \"prefab\": \"b.entity\" }, " + named("c", "") + " ] }");
        Files.writeString(project.resolve("b.entity"), "{ \"name\": \"b\", \"children\": [ { \"prefab\": \"./a.entity\" } ] }");
        load("{ \"prefab\": \"a.entity\" }", named("d", ""));
        assertEquals("a(b c) d", tree());
    }

    @Test
    void anEntityWhosePrefabIsMissingIsThereAllTheSame() {
        load("{ \"prefab\": \"gone.entity\", \"children\": [" + named("a", "") + "] }", "{ \"prefab\": \"../../outside\" }", named("b", ""));
        assertEquals("gone.entity(a) ../../outside b", tree());
    }

    /** A file says in which order its own rotations are, whatever the scene that names it says of its own. */
    @Test
    void aPrefabFromBeforeLooksTheSame() throws Exception {
        String part = "{ %s \"components\": { \"TransformComponent\": { \"rotation\": [-16.825636, 40, 20] } } %s }";
        String inside = ", \"children\": [" + part.formatted("", "") + "]";
        Files.writeString(project.resolve("before.entity"), part.formatted("", inside));
        Files.writeString(project.resolve("now.entity"), part.formatted("\"rotationOrder\": \"YXZ\",", inside));
        Matrix4f old = new Matrix4f().rotateXYZ((float) Math.toRadians(-16.825636), (float) Math.toRadians(40), (float) Math.toRadians(20));

        Registry scene = new Registry();
        SceneLoader.load(scene, SceneLoader.parse("{ \"rotationOrder\": \"YXZ\", \"entities\": [ { \"prefab\": \"before.entity\" }, { \"prefab\": \"now.entity\" } ] }"));
        for (int e = 0; e < 2; e++) {
            assertTrue(old.equals(scene.getComponent(e, TransformComponent.class).modelMatrix(new Matrix4f()), 1e-5f), "entity " + e);
        }
        for (int e = 2; e < 4; e++) {
            assertEquals(new Vector3f(-16.825636f, 40, 20), scene.getComponent(e, TransformComponent.class).rotation, "entity " + e);
        }
    }
}
