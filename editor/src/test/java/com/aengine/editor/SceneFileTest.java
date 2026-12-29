package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.Projection;
import com.aengine.ecs.serialization.SceneLoader;
import com.aengine.utils.FileSystem;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Saving over a scene file: the old one is there until the new one is whole, and nothing in it is lost. */
class SceneFileTest {

    private static final String BROKEN = "{ \"entities\": [ { \"components\": { \"NameComponent\": { \"name\": \"Wall\" } } }, { oops";

    @TempDir Path folder;
    private Path file;
    private final Registry registry = new Registry();

    @BeforeEach
    void anEntity() {
        FileSystem.mountProject(folder.toString());
        file = folder.resolve("level.scene");
        registry.addComponent(registry.createEntity(), new NameComponent("Crate"));
    }

    private boolean save() { return SceneSerializer.save(registry, file.toString(), "Edited Scene"); }

    @Test
    void aSceneThatDoesNotParseLeavesTheRegistryAsItWas() throws Exception {
        for (String text : List.of(BROKEN, "", "[]", "{ \"entities\": 3 }")) {
            Files.writeString(file, text);
            assertFalse(SceneLoader.load(registry, file.toString()), text);
            assertEquals(1, registry.getEntityCount(), text);
        }
        assertFalse(SceneLoader.load(registry, folder.resolve("none.scene").toString()));
    }

    @Test
    void savingOverAFileThatCouldNotBeReadKeepsACopy() throws Exception {
        Files.writeString(file, BROKEN);
        assertTrue(save());
        assertEquals(BROKEN, Files.readString(folder.resolve("level.scene.unreadable")));
        assertTrue(SceneLoader.load(new Registry(), file.toString()));

        Files.writeString(file, "again");
        assertTrue(save());
        assertEquals(BROKEN, Files.readString(folder.resolve("level.scene.unreadable")), "the first copy is not written over");
        assertEquals("again", Files.readString(folder.resolve("level.scene.unreadable-2")));
    }

    @Test
    void aSaveThatFailsLeavesTheOldFile() throws Exception {
        assertTrue(save());
        String old = Files.readString(file);
        Files.createDirectories(folder.resolve("level.scene.tmp/in the way"));
        registry.addComponent(registry.createEntity(), new NameComponent("Another"));
        assertFalse(save());
        assertEquals(old, Files.readString(file));
    }

    @Test
    void theScenesOwnNameAndWhatElseItSaysAreKept() throws Exception {
        Files.writeString(file, "{ \"name\": \"Forest\", \"weather\": \"rain\", \"entities\": [] }");
        assertTrue(save());
        JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals("Forest", root.get("name").getAsString());
        assertEquals("rain", root.get("weather").getAsString());
        assertEquals(1, root.getAsJsonArray("entities").size());
    }

    @Test
    void a2DEditorOpensThe2DScene() {
        UndoHistory history = new UndoHistory(new Object());
        assertEquals("level_01.scene", new SceneFile(registry, history, true).name());
        assertEquals("scene_3d.scene", new SceneFile(registry, history, false).name());
    }

    @Test
    void aNew3DSceneHasGroundAndACameraUntilItIsSavedWithoutThem() throws Exception {
        Registry scene = new Registry();
        SceneFile file = new SceneFile(scene, new UndoHistory(new Object()), false);
        file.open();
        assertTrue(scene.isGroundSolid());
        assertNotEquals(EntityTree.NONE, CameraComponent.inUse(scene));
        assertTrue(file.isSaved(), "nothing of the user's would be lost");

        assertTrue(file.save());
        assertTrue(opened().isGroundSolid());
        scene.destroyEntity(CameraComponent.inUse(scene));
        scene.setGroundSolid(false);
        assertTrue(file.save());
        assertEquals(0, opened().getEntityCount(), "what was deleted does not come back");
        assertFalse(opened().isGroundSolid());
    }

    @Test
    void aNew2DSceneHasThemToo() {
        Registry scene = new Registry();
        new SceneFile(scene, new UndoHistory(new Object()), true).open();
        assertTrue(scene.isGroundSolid());
        int camera = CameraComponent.inUse(scene);
        assertEquals(Projection.ORTHOGRAPHIC, scene.getComponent(camera, CameraComponent.class).projection);
    }

    /** The 3D scene as its file says it is. */
    private static Registry opened() {
        Registry read = new Registry();
        new SceneFile(read, new UndoHistory(new Object()), false).open();
        return read;
    }

    @Test
    void itIsSavedUntilSomethingChangesAndOnceItIsWritten() throws Exception {
        Files.createDirectories(folder.resolve("assets/data/scenes"));
        UndoHistory history = new UndoHistory(new Object());
        SceneFile scene = new SceneFile(registry, history, false);
        assertTrue(scene.isSaved());
        history.record(EMPTY_EDIT);
        assertFalse(scene.isSaved());
        assertTrue(scene.save());
        assertTrue(scene.isSaved());
        assertTrue(Files.exists(folder.resolve("assets/data/scenes").resolve(scene.name())));
        history.undo();
        assertFalse(scene.isSaved(), "undone is a change too");
    }

    private static final UndoableEdit EMPTY_EDIT = new UndoableEdit() {
        @Override public String name() { return "Nothing"; }
        @Override public void undo() { }
        @Override public void redo() { }
    };
}
