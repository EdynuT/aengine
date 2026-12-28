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
}
