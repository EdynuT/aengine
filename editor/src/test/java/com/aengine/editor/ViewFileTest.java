package com.aengine.editor;

import org.joml.Matrix4f;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The editor's view is where it was left in each scene, and a broken file only costs that. */
class ViewFileTest {

    @TempDir Path project;
    private final EditorCamera left = new EditorCamera(false);
    private Path file;

    @BeforeEach
    void lookAround() {
        file = project.resolve(".aengine/view.json");
        left.resize(800, 600);
        left.camera().setPosition(3.1f, -2.7f, 12.3f);
        left.camera().setYaw(33.3f);
        left.camera().setPitch(-21.7f);
        left.wheel(2, 0, 0);
    }

    @Test
    void theViewIsWhereItWasLeft() {
        scene("a.scene").save(left);
        assertEquals(seenBy(left), seenBy(reopened("a.scene", false)));
    }

    @Test
    void theFlatViewIsToo() {
        left.setFlat(true);
        left.wheel(-3, 0.5f, 0.5f);
        scene("a.scene").save(left);
        EditorCamera back = reopened("a.scene", false);
        assertTrue(back.isFlat());
        assertEquals(seenBy(left), seenBy(back));
        left.setFlat(false);
        back.setFlat(false);
        assertEquals(seenBy(left), seenBy(back), "the 3D one behind it");
        scene("a.scene").save(left);
        back = reopened("a.scene", false);
        left.setFlat(true);
        back.setFlat(true);
        assertEquals(seenBy(left), seenBy(back), "the flat one, left behind the 3D one");
    }

    @Test
    void eachSceneHasItsOwn() {
        scene("a.scene").save(left);
        EditorCamera other = new EditorCamera(true);
        other.resize(800, 600);
        scene("b.scene").save(other);
        assertEquals(seenBy(left), seenBy(reopened("a.scene", false)));
        assertEquals(seenBy(other), seenBy(reopened("b.scene", true)));
    }

    @Test
    void aSceneNeverSeenIsSeenFromTheMiddle() {
        scene("a.scene").save(left);
        assertEquals(seenBy(fresh(false)), seenBy(reopened("b.scene", false)));
    }

    @Test
    void aBrokenFileIsLeftOutAndWrittenAgain() throws IOException {
        Files.createDirectories(file.getParent());
        for (String broken : new String[] { "", "[]", "{", "{\"a.scene\": 3}", "{\"a.scene\": {}}", "{\"a.scene\": {\"fov\": \"wide\"}}",
                "{\"a.scene\": {\"x\": 1e999, \"fov\": 45, \"flatHeight\": 10}}", "{\"a.scene\": {\"pitch\": 200, \"fov\": 45, \"flatHeight\": 10}}" }) {
            Files.writeString(file, broken);
            assertEquals(seenBy(fresh(false)), seenBy(reopened("a.scene", false)), broken);
            scene("a.scene").save(left);
            assertEquals(seenBy(left), seenBy(reopened("a.scene", false)), broken);
        }
        assertFalse(Files.exists(file.resolveSibling("view.json.tmp")));
    }

    private ViewFile scene(String name) { return new ViewFile(project.toString(), name); }

    private EditorCamera reopened(String scene, boolean flat) {
        EditorCamera view = fresh(flat);
        scene(scene).restore(view);
        return view;
    }

    private static EditorCamera fresh(boolean flat) {
        EditorCamera view = new EditorCamera(flat);
        view.resize(800, 600);
        return view;
    }

    private static Matrix4f seenBy(EditorCamera view) { return new Matrix4f(view.camera().getViewProjection()); }
}
