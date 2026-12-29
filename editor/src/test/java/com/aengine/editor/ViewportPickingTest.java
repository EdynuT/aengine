package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.handles.SceneMarks;
import com.aengine.editor.handles.Snapping;
import com.aengine.graphics.Camera;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class ViewportPickingTest {

    private final Registry registry = new Registry();
    private final List<UndoableEdit> edits = new ArrayList<>();
    private final Snapping snapping = new Snapping();
    private final ViewportPicking picking = new ViewportPicking(registry, new Object(), edits::add, snapping, new SceneMarks(registry));
    /** Ten units to each side: a tenth of the viewport's half is one unit. */
    private final Camera flat = Camera.orthographic(-10, 10, -10, 10);
    /** The same, seeing far ahead and behind, as the editor's flat view does. */
    private final Camera deep = Camera.orthographic(-10, 10, -10, 10);
    { deep.setOrthographic(20, 1, -1000, 1000); }

    @AfterEach
    void asItWas() {
        EditorState.deselect();
    }

    private int sprite(float x, float y) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(new Vector3f(x, y, 0)));
        registry.addComponent(e, new SpriteComponent());
        return e;
    }

    private Vector3f position(int e) { return registry.getComponent(e, TransformComponent.class).position; }

    @Test
    void thePressSelectsTheSpriteOnTopAndNothingWhereThereIsNone() {
        sprite(0, 0);
        int top = sprite(0, 0);
        picking.press(flat, 0, 0, true);
        assertEquals(top, EditorState.getSelectedEntity());
        assertTrue(picking.isDragging());
        picking.press(flat, 0.9f, 0.9f, true);
        assertFalse(EditorState.hasSelection());
        assertFalse(picking.isDragging());
    }

    @Test
    void aSpriteFollowsThePointerAndTheWholeMoveIsOneEdit() {
        int e = sprite(0, 0);
        picking.press(flat, 0, 0, true);
        picking.drag(flat, 0.1f, 0);
        picking.drag(flat, 0.3f, -0.2f);
        picking.release();
        assertEquals(3.0f, position(e).x, 1e-4f);
        assertEquals(-2.0f, position(e).y, 1e-4f);
        assertEquals(1, edits.size());
        edits.getFirst().undo();
        assertEquals(new Vector3f(), position(e));
    }

    @Test
    void aPressThatMovesNothingIsNotAnEdit() {
        sprite(0, 0);
        picking.press(flat, 0, 0, true);
        picking.release();
        picking.release();
        assertTrue(edits.isEmpty());
    }

    @Test
    void whatIsDroppedLeavesNothingToUndo() {
        sprite(0, 0);
        picking.press(flat, 0, 0, true);
        picking.drag(flat, 0.1f, 0);
        picking.drop();
        picking.release();
        assertTrue(edits.isEmpty());
    }

    @Test
    void aChildFollowsThePointerInTheWorldWhateverItsParentsScale() {
        int parent = registry.createEntity();
        registry.addComponent(parent, new TransformComponent(new Vector3f(), new Vector3f(), new Vector3f(2, 2, 2)));
        int child = sprite(0, 0);
        ParentEdit.put(registry, child, parent);
        picking.press(flat, 0, 0, true);
        picking.drag(flat, 0.4f, 0);
        assertEquals(4.0f, EntityTree.world(registry, child, new org.joml.Matrix4f()).m30(), 1e-4f);
    }

    @Test
    void in3DTheNearestMeshIsHeldAndTheWheelTakesItAway() {
        Camera camera = Camera.perspective(60, 1, 0.1f, 100);
        Vector3f ahead = new Vector3f(), eye = new Vector3f();
        com.aengine.graphics.Picking.ray(camera.getViewProjection(), 0, 0, eye, ahead);
        int far = mesh(new Vector3f(ahead).mul(20).add(eye)), near = mesh(new Vector3f(ahead).mul(10).add(eye));
        Vector3f start = new Vector3f(position(near));

        picking.press(camera, 0, 0, true);
        assertEquals(near, EditorState.getSelectedEntity());
        picking.drag(camera, 0, 0);
        assertEquals(0, start.distance(position(near)), 1e-3f, "the pointer did not move, nor does what it holds");
        picking.wheel(1);
        picking.drag(camera, 0, 0);
        assertTrue(position(near).distance(eye) > start.distance(eye) + 0.5f);
        assertEquals(20, position(far).distance(eye), 1e-3f);
    }

    @Test
    void aMeshIsPickedInTheFlatView() {
        int far = mesh(new Vector3f(0, 0, -500)), near = mesh(new Vector3f(0, 0, 3));
        deep.setPosition(0, 0, 0);
        picking.press(deep, 0, 0, true);
        assertEquals(near, EditorState.getSelectedEntity());
        picking.drag(deep, 0.1f, 0);
        assertEquals(0, new Vector3f(1, 0, 3).distance(position(near)), 1e-4f, "it keeps its Z");
        picking.release();
        picking.press(deep, 0, 0, true);
        assertEquals(far, EditorState.getSelectedEntity());
    }

    @Test
    void aSpriteIsPickedBeforeAMeshNearerInZ() {
        int sprite = sprite(0, 0);
        mesh(new Vector3f(0, 0, 3));
        picking.press(deep, 0, 0, true);
        assertEquals(sprite, EditorState.getSelectedEntity());
    }

    @Test
    void ofTwoSpritesTheLaterInTheHierarchyIsPickedWhateverTheirZ() {
        int first = sprite(0, 0), later = sprite(0, 0);
        position(first).z = 5;
        picking.press(deep, 0, 0, true);
        assertEquals(later, EditorState.getSelectedEntity());
    }

    @Test
    void in3DASpriteIsPickedToo() {
        Camera camera = Camera.perspective(60, 1, 0.1f, 100);
        camera.setYaw(-90);
        camera.setPosition(0, 0, 10);
        int sprite = sprite(0, 0), behind = mesh(new Vector3f(0, 0, -5));
        picking.press(camera, 0, 0, true);
        assertEquals(sprite, EditorState.getSelectedEntity());
        position(behind).z = 5;
        picking.press(camera, 0, 0, true);
        assertEquals(behind, EditorState.getSelectedEntity(), "in 3D the nearest is");
        camera.setPosition(0, 0, -20);   // both are behind it now
        picking.press(camera, 0, 0, true);
        assertFalse(EditorState.hasSelection());
    }

    private int mesh(Vector3f at) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(at));
        registry.addComponent(e, new MeshComponent());
        return e;
    }

    @Test
    void aPressThatDoesNotHoldOnlySelects() {
        int e = sprite(0, 0);
        picking.press(flat, 0, 0, false);
        assertEquals(e, EditorState.getSelectedEntity());
        assertFalse(picking.isDragging());
    }

    @Test
    void aClickOnAMeshIn3DMovesItByNothingAtAll() {
        Camera camera = Camera.perspective(60, 1, 0.1f, 100);
        camera.setYaw(-90);
        camera.setPosition(0.1f, 0.2f, 10);
        int e = mesh(new Vector3f(0.3f, 0.7f, 0.1f));
        picking.press(camera, 0.03f, 0.05f, true);
        for (int i = 0; i < 3; i++) picking.drag(camera, 0.03f, 0.05f);
        assertTrue(picking.isDragging());
        picking.release();
        assertEquals(new Vector3f(0.3f, 0.7f, 0.1f), position(e));
        assertTrue(edits.isEmpty());
    }

    @Test
    void escapePutsWhatIsHeldBack() {
        int e = sprite(0, 0);
        picking.press(flat, 0, 0, true);
        picking.drag(flat, 0.3f, 0);
        picking.cancel();
        assertEquals(new Vector3f(), position(e));
        assertFalse(picking.isDragging());
        assertTrue(edits.isEmpty());
    }

    @Test
    void whatIsHeldWhilePlayingStaysUnderThePointerWithNoSpeed() {
        int e = sprite(0, 0);
        RigidbodyComponent body = new RigidbodyComponent();
        registry.addComponent(e, body);
        picking.press(flat, 0, 0, true);
        picking.drag(flat, 0.3f, 0);
        position(e).y -= 2;        // it fell
        body.velocity.y = -5;
        picking.drag(flat, 0.3f, 0);
        assertEquals(0, new Vector3f(3, 0, 0).distance(position(e)), 1e-4f, "the pointer did not move");
        assertEquals(new Vector3f(), body.velocity);
    }

    @Test
    void aBodyDraggedWithSnappingLandsOnTheGrid() {
        snapping.setOn(true);
        int e = sprite(0.2f, 0.1f);
        position(e).z = 0.3f;
        picking.press(deep, 0, 0, true);
        picking.drag(deep, 0, 0);
        assertEquals(new Vector3f(0.2f, 0.1f, 0.3f), position(e), "a press alone moves nothing");
        picking.drag(deep, 0.12f, -0.09f);
        assertEquals(new Vector3f(1.5f, -1, 0.3f), position(e), "flat, its Z is kept");
        picking.release();

        Camera camera = Camera.perspective(60, 1, 0.1f, 100);
        camera.setYaw(-90);
        camera.setPosition(0, 0, 10);
        int mesh = mesh(new Vector3f(0.1f, 0.2f, 0.3f));
        picking.press(camera, 0.01f, 0.01f, true);
        assertEquals(mesh, EditorState.getSelectedEntity());
        picking.drag(camera, 0.3f, 0.2f);
        for (int i = 0; i < 3; i++) assertEquals(0, position(mesh).get(i) % 0.5f, "on the grid: " + position(mesh));
    }
}
