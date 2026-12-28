package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.core.RenderMode;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.graphics.Camera;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class ViewportPickingTest {

    private final RenderMode before = RenderMode.active();
    private final Registry registry = new Registry();
    private final List<UndoableEdit> edits = new ArrayList<>();
    private final ViewportPicking picking = new ViewportPicking(registry, new Object(), edits::add);
    /** Ten units to each side: a tenth of the viewport's half is one unit. */
    private final Camera flat = Camera.orthographic(-10, 10, -10, 10);

    @BeforeEach
    void in2D() { RenderMode.setActive(RenderMode.MODE_2D); }

    @AfterEach
    void asItWas() {
        EditorState.deselect();
        RenderMode.setActive(before);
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
        picking.press(flat, 0, 0);
        assertEquals(top, EditorState.getSelectedEntity());
        assertTrue(picking.isDragging());
        picking.press(flat, 0.9f, 0.9f);
        assertFalse(EditorState.hasSelection());
        assertFalse(picking.isDragging());
    }

    @Test
    void aSpriteFollowsThePointerAndTheWholeMoveIsOneEdit() {
        int e = sprite(0, 0);
        picking.press(flat, 0, 0);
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
        picking.press(flat, 0, 0);
        picking.release();
        picking.release();
        assertTrue(edits.isEmpty());
    }

    @Test
    void whatIsDroppedLeavesNothingToUndo() {
        sprite(0, 0);
        picking.press(flat, 0, 0);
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
        picking.press(flat, 0, 0);
        picking.drag(flat, 0.4f, 0);
        assertEquals(4.0f, EntityTree.world(registry, child, new org.joml.Matrix4f()).m30(), 1e-4f);
    }

    @Test
    void in3DTheNearestMeshIsHeldAndTheWheelTakesItAway() {
        RenderMode.setActive(RenderMode.MODE_3D);
        Camera camera = Camera.perspective(60, 1, 0.1f, 100);
        Vector3f ahead = new Vector3f(), eye = new Vector3f();
        com.aengine.graphics.Picking.ray(camera.getViewProjection(), 0, 0, eye, ahead);
        int far = mesh(new Vector3f(ahead).mul(20).add(eye)), near = mesh(new Vector3f(ahead).mul(10).add(eye));
        Vector3f start = new Vector3f(position(near));

        picking.press(camera, 0, 0);
        assertEquals(near, EditorState.getSelectedEntity());
        picking.drag(camera, 0, 0);
        assertEquals(0, start.distance(position(near)), 1e-3f, "the pointer did not move, nor does what it holds");
        picking.wheel(1);
        picking.drag(camera, 0, 0);
        assertTrue(position(near).distance(eye) > start.distance(eye) + 0.5f);
        assertEquals(20, position(far).distance(eye), 1e-3f);
    }

    private int mesh(Vector3f at) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(at));
        registry.addComponent(e, new MeshComponent());
        return e;
    }
}
