package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceTest {

    @TempDir Path folder;

    @Test
    void withoutAPathItIsTheDefaultProjectInTheUsersHome() {
        assertEquals(Path.of(System.getProperty("user.home"), "DefaultProject"), Path.of(new Workspace(null, null).path()));
    }

    @Test
    void aProjectThatDoesNotExistIsMadeWhereItWasAskedFor() {
        Path project = folder.resolve("Garage");
        new Workspace(project.toString(), null).open();
        assertTrue(Files.isDirectory(project.resolve("assets")));
    }

    @Test
    void aProjectStaysWhatItWasMade() {
        assertTrue(opened("Flat", true).isFlat());
        assertTrue(opened("Flat", false).isFlat(), "asked for 3D, it is 2D all the same");
        assertTrue(opened("Flat", null).isFlat());
        assertFalse(opened("Deep", null).isFlat(), "3D if nothing is said");
        assertFalse(opened("Deep", true).isFlat());
    }

    @Test
    void anOlderProjectIsWhatItsSceneIs() throws IOException {
        Path project = folder.resolve("Old"), scenes = project.resolve("assets/data/scenes");
        opened("Old", false);
        for (String manifest : new String[] { "{}", "{", "[]", "{\"type\": 3}", "{\"type\": \"4D\"}" }) {
            Files.writeString(project.resolve("config/project.json"), manifest);
            assertTrue(opened("Old", true).isFlat(), "nothing says otherwise");
            Files.writeString(scenes.resolve("scene_3d.scene"), "{}");
            assertFalse(opened("Old", true).isFlat(), manifest);
            Files.writeString(scenes.resolve("level_01.scene"), "{}");
            assertTrue(opened("Old", true).isFlat(), "it has one of each");
            assertFalse(opened("Old", null).isFlat());
            Files.delete(scenes.resolve("scene_3d.scene"));
            assertTrue(opened("Old", false).isFlat(), manifest);
            Files.delete(scenes.resolve("level_01.scene"));
        }
    }

    private Workspace opened(String name, Boolean flat) {
        Workspace workspace = new Workspace(folder.resolve(name).toString(), flat);
        workspace.open();
        return workspace;
    }

    @Test
    void aProjectsNameMayHaveAPercentSign() {
        assertFalse(opened("100% game", null).isFlat());
        assertTrue(Files.isDirectory(folder.resolve("100% game/assets")));
    }
}
