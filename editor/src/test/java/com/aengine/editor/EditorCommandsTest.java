package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.Projection;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.systems.AudioSystem;
import com.aengine.ecs.systems.PhysicsSystem;
import com.aengine.editor.handles.Handles;
import com.aengine.editor.handles.SceneMarks;
import com.aengine.editor.handles.Snapping;
import com.aengine.editor.handles.Tool;
import com.aengine.graphics.Camera;
import com.aengine.physics.PhysicsThread;
import com.aengine.utils.FileSystem;
import java.nio.file.Path;
import org.joml.Matrix4f;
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
        @Override public boolean isLookingAround() { return false; }
        @Override public void frame(Vector3f centre, float radius) { this.centre = new Vector3f(centre); this.radius = radius; }
        @Override public void keepSnapping(boolean on) { kept = on; }
        private Vector3f centre;
        private float radius;
        @Override public void keepBeams(boolean shown) { beams = shown; }
        private Boolean kept, beams;
    }

    @TempDir Path folder;
    private final Registry registry = new Registry();
    private final Object lock = new Object();
    private final UndoHistory history = new UndoHistory(lock);
    private final PlayMode play = new PlayMode(registry, new PhysicsThread(registry, new PhysicsSystem()), new AudioSystem());
    private final Window window = new Window();
    private final Snapping snapping = new Snapping();
    private final SceneMarks marks = new SceneMarks(registry);
    private final ViewportPicking picking = new ViewportPicking(registry, lock, history::record, snapping, marks);
    private final Handles handles = new Handles(registry, lock, history::record, snapping);
    private EditorCommands commands;

    @BeforeEach
    void anEmptyScene() {
        FileSystem.mountProject(folder.toString());
        commands = new EditorCommands(registry, lock, history, history::record, play,
            picking, handles, snapping, marks, new SceneFile(registry, history, false), window);
    }

    @AfterEach
    void asItWas() {
        EditorState.deselect();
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
    void theGroundIsMadeSolidAndThatCanBeUndone() {
        assertFalse(commands.isGroundSolid());
        commands.toggleSolidGround();
        assertTrue(commands.isGroundSolid());
        commands.undo();
        assertFalse(commands.isGroundSolid());
        commands.redo();
        assertTrue(commands.isGroundSolid());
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
    void aCameraSeesWhatTheViewSeesAndIsAnEntityLikeAnyOther() {
        window.camera.setPosition(3, 4, 5);
        window.camera.setYaw(-60);
        window.camera.setPitch(-30);
        commands.createCamera();
        int made = CameraComponent.inUse(registry);
        assertEquals(made, EditorState.getSelectedEntity());
        Camera seen = Camera.perspective(60, 1, 0.1f, 100);
        registry.getComponent(made, CameraComponent.class).aim(seen, EntityTree.world(registry, made, new Matrix4f()), 1);
        assertTrue(window.camera.getView().equals(seen.getView(), 1e-4f), "the same place and turn");
        assertEquals("Camera #1", registry.getComponent(made, NameComponent.class).name);

        registry.getComponent(made, CameraComponent.class).fov = 80;
        commands.duplicate();
        assertEquals(80, registry.getComponent(EditorState.getSelectedEntity(), CameraComponent.class).fov);
        commands.undo();
        EditorState.select(made);
        commands.delete();
        assertEquals(EntityTree.NONE, CameraComponent.inUse(registry));
        commands.undo();
        assertEquals(80, registry.getComponent(made, CameraComponent.class).fov);
    }

    @Test
    void fromAFlatViewTheCameraIsOrthographicAtZ0() {
        window.camera.setOrthographic(10, 1, -1, 1);
        window.camera.setPosition(3, 4, 0);
        commands.createCamera();
        int made = CameraComponent.inUse(registry);
        assertEquals(new Vector3f(3, 4, 0), position(made));
        assertEquals(Projection.ORTHOGRAPHIC, registry.getComponent(made, CameraComponent.class).projection);
    }

    @Test
    void inTheFlatViewACubeIsMadeInItsMiddle() {
        window.camera.setOrthographic(10, 1, -1, 1);
        window.camera.setPosition(3, 4, 0);
        commands.createCube();
        assertEquals(new Vector3f(3, 4, 0), position(EditorState.getSelectedEntity()));
    }

    @Test
    void theGridIsTurnedOnAndOff() {
        assertTrue(commands.isGridShown());
        commands.toggleGrid();
        assertFalse(commands.isGridShown());
    }

    @Test
    void theFirstCubeIsCube1() {
        commands.createCube();
        assertEquals("Cube #1", registry.getComponent(EditorState.getSelectedEntity(), NameComponent.class).name);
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

    /** Asked for with the mouse, or a release that was lost. */
    @Test
    void playUndoDeleteAndAnotherToolLetGo() {
        window.camera.setPosition(0, 0, 10);
        window.camera.setYaw(-90);
        commands.createCube();
        int cube = EditorState.getSelectedEntity();
        position(cube).zero();
        Runnable[] asked = { commands::play, commands::undo, () -> commands.useTool(Tool.MOVE), commands::clearSelection, commands::delete };
        for (int i = 0; i < asked.length; i++) {
            picking.press(window.camera, 0, 0, true);
            assertTrue(commands.isHolding(), "case " + i);
            picking.drag(window.camera, 0.1f, 0);
            asked[i].run();
            assertFalse(commands.isHolding(), "case " + i);
            if (commands.isPlaying()) commands.stopPlaying();
            if (registry.isAlive(cube)) position(cube).zero();
        }
    }

    @Test
    void escapeGivesUpWhatIsHeldAndIsNotAnEdit() {
        window.camera.setPosition(0, 0, 10);
        window.camera.setYaw(-90);
        commands.createCube();
        int cube = EditorState.getSelectedEntity();
        position(cube).zero();
        picking.press(window.camera, 0, 0, true);
        picking.drag(window.camera, 0.2f, 0);
        assertTrue(position(cube).x > 0.5f);
        commands.giveUpHolding();
        assertEquals(new Vector3f(), position(cube));
        commands.undo();
        assertEquals(0, registry.getEntityCount(), "the last change is still that it was created");
    }

    @Test
    void goingToAnEntityTakesInWhatIsInsideIt() {
        commands.createEmpty();
        int group = EditorState.getSelectedEntity();
        position(group).set(100, 0, 0);
        commands.focusSelection();
        assertEquals(new Vector3f(100, 0, 0), window.centre, "with no shape, it is where it stands");
        assertEquals(Math.sqrt(0.75), window.radius, 1e-5, "and one unit across");

        int[] cubes = new int[2];
        for (int i = 0; i < 2; i++) {
            commands.createCube();
            cubes[i] = EditorState.getSelectedEntity();
            position(cubes[i]).set(i * 4, 1, 2);
            assertTrue(EntityTree.put(registry, cubes[i], group));
        }
        EditorState.select(group);
        commands.focusSelection();
        assertEquals(0, window.centre.distance(2, 1, 2), 1e-4f);
        assertEquals(new Vector3f(2.5f, 0.5f, 0.5f).length(), window.radius, 1e-4f);

        registry.getComponent(cubes[0], TransformComponent.class).scale.set(0.001f);
        EditorState.select(cubes[0]);
        commands.focusSelection();
        assertEquals(0.05f, window.radius, "nothing is smaller than a tenth across");
    }

    @Test
    void whetherTheBeamsAreShownIsKeptForTheNextStart() {
        assertTrue(commands.areBeamsShown(), "from the start");
        commands.toggleBeams();
        assertFalse(commands.areBeamsShown());
        assertEquals(false, window.beams);
    }

    @Test
    void theButtonOfTheStepsIsKeptForTheNextStart() {
        assertFalse(commands.isSnapping());
        commands.toggleSnapping();
        assertTrue(commands.isSnapping());
        assertEquals(true, window.kept);
        commands.toggleSnapping();
        assertEquals(false, window.kept);
    }
}
