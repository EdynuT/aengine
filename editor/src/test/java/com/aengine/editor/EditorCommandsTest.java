package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.core.RenderMode;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.systems.AudioSystem;
import com.aengine.ecs.systems.PhysicsSystem;
import com.aengine.graphics.Camera;
import com.aengine.physics.PhysicsThread;
import com.aengine.utils.FileSystem;
import java.nio.file.Path;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditorCommandsTest {

    /** The editor's window, which only notes what was asked of it. */
    private static final class Window implements EditorCommands.Host {
        private final Camera camera = Camera.perspective(60, 1, 0.1f, 100);
        private boolean stopped, asked;

        @Override public Camera camera() { return camera; }
        @Override public void stop() { stopped = true; }
        @Override public void askToQuit() { asked = true; }
        @Override public void renameEntity(int entity) {}
    }

    @TempDir Path folder;
    private final RenderMode before = RenderMode.active();
    private final Registry registry = new Registry();
    private final Object lock = new Object();
    private final UndoHistory history = new UndoHistory(lock);
    private final PlayMode play = new PlayMode(registry, new PhysicsThread(registry, new PhysicsSystem()), new AudioSystem());
    private final Window window = new Window();
    private EditorCommands commands;

    @BeforeEach
    void anEmptyScene() {
        FileSystem.mountProject(folder.toString());
        RenderMode.setActive(RenderMode.MODE_3D);
        commands = new EditorCommands(registry, lock, history, history::record, play,
            new ViewportPicking(registry, lock, history::record), new SceneFile(registry, history), window);
    }

    @AfterEach
    void asItWas() {
        EditorState.deselect();
        RenderMode.setActive(before);
    }

    private Vector3f position(int e) { return registry.getComponent(e, TransformComponent.class).position; }

    @Test
    void whatIsCreatedStandsOnTheGroundAheadOfTheCameraAndIsSelected() {
        window.camera.setYaw(0);
        commands.createCube();
        assertEquals(new Vector3f(5, EditorCommands.GROUND_Y + 0.5f, 0), position(EditorState.getSelectedEntity()));
        commands.undo();
        assertEquals(0, registry.getEntityCount());
        commands.redo();
        assertEquals(1, registry.getEntityCount());
    }

    @Test
    void aChildIsCreatedInsideAndTakenOutToBesideItsParent() {
        commands.createEmpty();
        int parent = EditorState.getSelectedEntity();
        commands.createChild();
        int child = EditorState.getSelectedEntity();
        assertEquals(parent, EntityTree.parentOf(registry, child));
        assertTrue(commands.isSelectionInside());
        commands.takeOut();
        assertFalse(commands.isSelectionInside());
        commands.undo();
        assertEquals(parent, EntityTree.parentOf(registry, child));
    }

    @Test
    void theCopyIsSelectedAndDeletingItCanBeUndone() {
        commands.createCube();
        int cube = EditorState.getSelectedEntity();
        commands.duplicate();
        assertNotEquals(cube, EditorState.getSelectedEntity());
        commands.delete();
        assertEquals(1, registry.getEntityCount());
        assertFalse(commands.hasSelection());
        commands.undo();
        assertEquals(2, registry.getEntityCount());
    }

    @Test
    void theCameraIsNotDeleted() {
        int camera = registry.createEntity();
        registry.addComponent(camera, new CameraComponent(60, 1, 1, 0.1f, 100, true));
        EditorState.select(camera);
        commands.delete();
        assertTrue(registry.isAlive(camera));
        assertFalse(commands.canUndo());
    }

    @Test
    void quittingAsksOnlyWhenThereAreChangesNotSaved() {
        commands.createCube();
        commands.quit();
        assertTrue(window.asked);
        assertFalse(window.stopped);
        commands.save();
        window.asked = false;
        commands.quit();
        assertFalse(window.asked);
        assertTrue(window.stopped);
        assertFalse(commands.isReopening());
    }

    @Test
    void restartingSavesTheSceneAsEditedNotAsItPlays() {
        commands.createCube();
        int cube = EditorState.getSelectedEntity();
        float y = position(cube).y;
        commands.play();
        position(cube).y = -50;
        commands.restart();
        assertFalse(commands.isPlaying());
        assertEquals(y, position(cube).y);
        assertTrue(window.stopped);
        assertTrue(commands.isReopening());
    }
}
