package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceTest {

    @TempDir Path folder;

    @Test
    void withoutAPathItIsTheDefaultProjectInTheUsersHome() {
        assertEquals(Path.of(System.getProperty("user.home"), "DefaultProject"), Path.of(new Workspace(null).path()));
    }

    @Test
    void aProjectThatDoesNotExistIsMadeWhereItWasAskedFor() {
        Path project = folder.resolve("Garage");
        new Workspace(project.toString()).open();
        assertTrue(Files.isDirectory(project.resolve("assets")));
    }
}
