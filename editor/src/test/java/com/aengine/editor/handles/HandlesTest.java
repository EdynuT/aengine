package com.aengine.editor.handles;

import com.aengine.aegis.Aegis;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.RigidbodyComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorState;
import com.aengine.editor.TransformEdit;
import com.aengine.editor.UndoableEdit;
import com.aengine.graphics.Camera;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The handles over the selected entity, pressed and dragged as the pointer does, with no window. */
class HandlesTest {

    /** The view: square, this many units each way. */
    private static final float SIZE = 720;

    private final Registry registry = new Registry();
    private final List<UndoableEdit> edits = new ArrayList<>();
    private final Snapping snapping = new Snapping();
    private final Handles handles = new Handles(registry, new Object(), edits::add, snapping);
    private final Camera camera = Camera.perspective(60, 1, 0.1f, 1000);
    private final Camera flat = Camera.orthographic(-10, 10, -10, 10);

    private int entity;
    private TransformComponent t;

    HandlesTest() {
        camera.setYaw(-115);
        camera.setPitch(-25);
        camera.setPosition(4, 5, 9);
        flat.setOrthographic(20, 1, -1000, 1000);
        flat.setPosition(0, 0, 0);
        handles.resize(SIZE, SIZE);
        entity = entity(EntityTree.NONE, new Vector3f(0.3f, 0.2f, -0.1f), new Vector3f(), new Vector3f(1));
        select(entity);
    }

    @AfterEach
    void asItWas() { EditorState.deselect(); }

    private int entity(int parent, Vector3f position, Vector3f rotation, Vector3f scale) {
        int e = registry.createEntity();
        if (parent != EntityTree.NONE) EntityTree.put(registry, e, parent);
        registry.addComponent(e, new TransformComponent(position, rotation, scale));
        return e;
    }

    private void select(int e) {
        entity = e;
        t = registry.getComponent(e, TransformComponent.class);
        EditorState.select(e);
    }

    private Vector3f world(int e) { return EntityTree.world(registry, e, new Matrix4f()).getTranslation(new Vector3f()); }

    /** How much of the world a unit of the interface is, where the entity stands. */
    private float unit(Camera through) {
        if (through.isOrthographic()) return 20 / SIZE;
        float w = through.getViewProjection().transform(new Vector4f(world(entity), 1)).w;
        return 2 * w * (float) Math.tan(Math.toRadians(30)) / SIZE;
    }

    private static Vector3f seen(Camera through, Vector3f at) { return through.getViewProjection().transformProject(new Vector3f(at)); }

    /** A place on a handle: so many of the interface's units from the entity along three ways. */
    private Vector3f on(Camera through, float x, float y, float z) { return new Vector3f(x, y, z).mul(unit(through)).add(world(entity)); }

    private boolean press(Camera through, Vector3f at) {
        Vector3f p = seen(through, at);
        return handles.press(through, p.x, p.y);
    }

    private void drag(Camera through, Vector3f to) {
        Vector3f p = seen(through, to);
        handles.drag(through, p.x, p.y);
    }

    private static void near(Vector3f expected, Vector3f actual, float within, String message) {
        assertEquals(0, expected.distance(actual), within, () -> message + ": " + actual + " and not " + expected);
    }

    @Test
    void eachHandleChangesOnlyItsAxes() {
        Vector3f start = new Vector3f(t.position);
        for (int axis = 0; axis < 3; axis++) {
            Vector3f way = new Vector3f().setComponent(axis, 60);
            assertTrue(press(camera, on(camera, way.x, way.y, way.z)), "the arrow of axis " + axis);
            handles.drag(camera, 0.4f, 0.3f);
            for (int other = 0; other < 3; other++) {
                if (other == axis) assertTrue(Math.abs(t.position.get(other) - start.get(other)) > 0.01f, "axis " + axis);
                else               assertEquals(start.get(other), t.position.get(other), "axis " + axis);
            }
            handles.cancel();

            Vector3f square = new Vector3f(33).setComponent(axis, 0);
            assertTrue(press(camera, on(camera, square.x, square.y, square.z)), "the square across axis " + axis);
            handles.drag(camera, 0.4f, 0.3f);
            assertEquals(start.get(axis), t.position.get(axis), 1e-5f);
            assertTrue(start.distance(t.position) > 0.01f);
            handles.cancel();
        }
        handles.setTool(Tool.SCALE);
        for (int axis = 0; axis < 3; axis++) {
            Vector3f way = new Vector3f().setComponent(axis, 80);
            assertTrue(press(camera, on(camera, way.x, way.y, way.z)));
            drag(camera, on(camera, way.x * 2, way.y * 2, way.z * 2));
            Vector3f scale = new Vector3f(1).setComponent(axis, 1 + 80 / 90f);
            near(scale, t.scale, 1e-3f, "scaled on axis " + axis);
            handles.cancel();
        }
        assertTrue(press(camera, world(entity)));
        Vector3f p = seen(camera, world(entity));
        handles.drag(camera, p.x + 90 * 2 / SIZE, p.y);
        near(new Vector3f(2), t.scale, 1e-4f, "the middle is all three");
    }

    @Test
    void aMoveStaysUnderThePointer() {
        int car = entity(EntityTree.NONE, new Vector3f(1, -0.5f, 0.4f), new Vector3f(20, 50, 10), new Vector3f(2, 0.5f, 3));
        int wheel = entity(car, new Vector3f(0.1f, 0.4f, -0.2f), new Vector3f(5, 6, 7), new Vector3f(1));
        for (int e : new int[] { entity, wheel }) {
            select(e);
            Vector3f began = world(e), grabbed = on(camera, 50, 0, 0), to = new Vector3f(grabbed).add(0.8f, 0, 0);
            assertTrue(press(camera, grabbed));
            drag(camera, to);
            near(new Vector3f(began).add(0.8f, 0, 0), world(e), 2e-3f, "along X");
            handles.release();

            began = world(e);
            grabbed = on(camera, 33, 0, 33);
            to = new Vector3f(grabbed).add(0.5f, 0, -0.7f);
            assertTrue(press(camera, grabbed));
            drag(camera, to);
            near(new Vector3f(began).add(0.5f, 0, -0.7f), world(e), 2e-3f, "over the ground");
            handles.release();
        }
    }

    @Test
    void aMoveStaysUnderThePointerInTheFlatView() {
        assertTrue(press(flat, on(flat, 33, 33, 0)));
        drag(flat, on(flat, 33, 33, 0).add(3, -2, 0));
        near(new Vector3f(3.3f, -1.8f, -0.1f), t.position, 1e-3f, "both ways, and its Z is kept");
        handles.release();
        assertTrue(press(flat, on(flat, 0, 70, 0)));
        handles.drag(flat, 0.9f, 0.9f);
        assertEquals(3.3f, t.position.x, 1e-3f);
    }

    @Test
    void aTurnStaysUnderThePointer() {
        int car = entity(EntityTree.NONE, new Vector3f(1, -0.5f, 0.4f), new Vector3f(20, 50, 10), new Vector3f(2));
        int mirrored = entity(EntityTree.NONE, new Vector3f(), new Vector3f(0, 30, 0), new Vector3f(-1, 1, 1));
        int wheel = entity(car, new Vector3f(0.1f, 0.4f, -0.2f), new Vector3f(5, 6, 7), new Vector3f(1));
        int hand = entity(mirrored, new Vector3f(0.1f, 0.4f, -0.2f), new Vector3f(5, 6, 7), new Vector3f(1));
        handles.setTool(Tool.ROTATE);
        for (int e : new int[] { entity, wheel, hand }) {
            select(e);
            Matrix4f before = EntityTree.world(registry, e, new Matrix4f());
            float r = 90 * (float) Math.sqrt(0.5);
            Vector3f grabbed = on(camera, r, 0, r);   // the ring of Y, on the camera's side
            Vector3f local = before.invert(new Matrix4f()).transformPosition(new Vector3f(grabbed));
            Vector3f to = new Vector3f(grabbed).sub(world(e)).rotateY((float) Math.toRadians(35)).add(world(e));
            assertTrue(press(camera, grabbed));
            drag(camera, to);
            near(to, EntityTree.world(registry, e, new Matrix4f()).transformPosition(local), 1e-2f, "what was grabbed is where the pointer is");
            handles.release();
        }
        assertEquals(3, edits.size());
    }

    @Test
    void aTurnGoesOnPast180AndBack() {
        handles.setTool(Tool.ROTATE);
        assertTrue(press(flat, on(flat, 90, 0, 0)));
        for (int i = 1; i <= 50; i++) turnTo(i * 10);
        near(new Vector3f(0, 0, 500), t.rotation, 0.05f, "more than a turn");
        for (int i = 49; i >= 0; i--) turnTo(i * 10);
        assertEquals(new Vector3f(), t.rotation, "to the very start");
        handles.release();
        assertTrue(edits.isEmpty());
    }

    private void turnTo(float degrees) {
        float a = (float) Math.toRadians(degrees);
        drag(flat, on(flat, 90 * (float) Math.cos(a), 90 * (float) Math.sin(a), 0));
    }

    @Test
    void aRingSeenFromItsEdgeTurnsAsALine() {
        Camera level = Camera.perspective(60, 1, 0.1f, 1000);
        level.setYaw(-90);
        level.setPosition(0.3f, 0.2f, 10);   // on its level: the ring of Y is a line
        handles.setTool(Tool.ROTATE);
        Vector3f p = seen(level, world(entity));
        assertTrue(handles.press(level, p.x + 0.05f, p.y));
        handles.drag(level, p.x + 0.05f + 90 * 2 / SIZE, p.y);
        near(new Vector3f(0, (float) Math.toDegrees(1), 0), t.rotation, 0.1f, "one handle's length is one radian, and the near side goes right");
        handles.drag(level, 1, 1);
        assertTrue(t.rotation.isFinite());
    }

    @Test
    void aPressWithoutAMoveChangesNothing() {
        int car = entity(EntityTree.NONE, new Vector3f(1, -0.5f, 0.4f), new Vector3f(20, 50, 10), new Vector3f(2, 0.5f, 0));
        select(entity(car, new Vector3f(0.1f, 0.4f, -0.2f), new Vector3f(5, 6, 7), new Vector3f(1, 0, 3)));
        TransformComponent was = new TransformComponent(t.position, t.rotation, t.scale);
        int taken = 0;
        for (Tool tool : new Tool[] { Tool.MOVE, Tool.ROTATE, Tool.SCALE }) {
            handles.setTool(tool);
            for (float x = -100; x <= 100; x += 7) {
                for (float y = -100; y <= 100; y += 7) {
                    Vector3f p = seen(camera, world(entity)).add(x * 2 / SIZE, y * 2 / SIZE, 0);
                    if (!handles.press(camera, p.x, p.y)) continue;
                    taken++;
                    for (int i = 0; i < 3; i++) handles.drag(camera, p.x, p.y);
                    handles.release();
                    assertTrue(TransformEdit.same(was, t), tool + " at " + x + ", " + y);
                }
            }
        }
        assertTrue(taken > 100, "it was pressed " + taken + " times");
        assertTrue(edits.isEmpty());
    }

    @Test
    void oneDragIsOneEdit() {
        Vector3f was = new Vector3f(t.position);
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        for (int i = 0; i < 10; i++) handles.drag(camera, 0.05f * i, 0);
        Vector3f end = new Vector3f(t.position);
        handles.release();
        handles.release();
        assertEquals(1, edits.size());
        assertEquals("Move", edits.getFirst().name());
        edits.getFirst().undo();
        assertEquals(was, t.position);
        edits.getFirst().redo();
        assertEquals(end, t.position);
    }

    @Test
    void escapePutsItBackAndLeavesNoEdit() {
        Vector3f was = new Vector3f(t.position);
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        handles.drag(camera, 0.5f, 0);
        assertFalse(was.equals(t.position));
        handles.cancel();
        assertEquals(was, t.position);
        assertFalse(handles.isDragging());
        handles.release();
        assertTrue(edits.isEmpty());
    }

    @Test
    void besideTheHandlesThePressIsForWhatIsBehind() {
        assertFalse(press(camera, world(entity)), "Move leaves the middle to the entity's own body");
        assertFalse(press(camera, on(camera, 60, 60, 0)));
        assertFalse(press(camera, on(camera, 115, 0, 0)));
        handles.setTool(Tool.SELECT);
        assertFalse(press(camera, on(camera, 60, 0, 0)));
        handles.setTool(Tool.MOVE);
        EditorState.deselect();
        assertFalse(handles.press(camera, 0, 0));
    }

    @Test
    void anEntityBehindTheCameraHasNoHandles() {
        for (Tool tool : Tool.values()) {
            handles.setTool(tool);
            t.position.set(8, 9, 20);   // straight behind
            for (float x = -1; x <= 1; x += 0.05f) {
                for (float y = -1; y <= 1; y += 0.05f) assertFalse(handles.press(camera, x, y), tool + " at " + x + ", " + y);
            }
        }
    }

    @Test
    void anAxisPointingAtTheCameraIsNotThere() {
        Camera ahead = Camera.perspective(60, 1, 0.1f, 1000);
        ahead.setYaw(-90);
        t.position.set(0, 0, 0);
        ahead.setPosition(0, 0, 10);
        assertTrue(press(ahead, on(ahead, 60, 0, 0)));
        handles.release();
        assertFalse(press(ahead, on(ahead, 0, 0, 60)), "it would be a dot in the middle");
        assertFalse(press(ahead, on(ahead, 33, 0, 0).add(0, -0.3f, 0)), "nor are the squares seen edge-on");
    }

    @Test
    void aParentScaledToNothingGivesFiniteNumbers() {
        int gone = entity(EntityTree.NONE, new Vector3f(1, 0, 0), new Vector3f(20, 50, 10), new Vector3f(0));
        select(entity(gone, new Vector3f(1, 2, 3), new Vector3f(4, 5, 6), new Vector3f(1)));
        for (Tool tool : new Tool[] { Tool.MOVE, Tool.ROTATE, Tool.SCALE }) {
            handles.setTool(tool);
            for (float x = -90; x <= 90; x += 10) {
                Vector3f p = seen(camera, world(entity)).add(x * 2 / SIZE, x / SIZE, 0);
                if (!handles.press(camera, p.x, p.y)) continue;
                for (float at = -3; at <= 3; at += 0.37f) {
                    handles.drag(camera, at, -at * 0.5f);
                    assertTrue(t.position.isFinite() && t.rotation.isFinite() && t.scale.isFinite(), tool + ": " + t.position + t.rotation + t.scale);
                }
                handles.cancel();
            }
        }
    }

    @Test
    void anEntityDeletedWhileHeldIsLetGo() {
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        registry.destroyEntity(entity);
        int other = entity(EntityTree.NONE, new Vector3f(7, 7, 7), new Vector3f(), new Vector3f(1));
        assertEquals(entity, other, "its number is used again");
        handles.drag(camera, 0.5f, 0);
        assertFalse(handles.isDragging());
        assertEquals(new Vector3f(7, 7, 7), registry.getComponent(other, TransformComponent.class).position);
        assertTrue(edits.isEmpty());
    }

    @Test
    void aBodyHeldWhilePlayingGathersNoSpeed() {
        RigidbodyComponent body = new RigidbodyComponent();
        registry.addComponent(entity, body);
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        handles.drag(camera, 0.2f, 0.1f);
        Vector3f there = new Vector3f(t.position);
        for (int i = 0; i < 5; i++) {
            body.velocity.y -= 1;   // a step of the physics
            body.netForce.y = -3;
            t.position.y -= 0.1f;
            handles.drag(camera, 0.2f, 0.1f);
            assertEquals(there, t.position, "the pointer did not move");
            assertEquals(new Vector3f(), body.velocity);
            assertEquals(new Vector3f(), body.netForce);
        }
        body.velocity.y = -1;
        handles.release();
        assertEquals(new Vector3f(), body.velocity, "let go, it falls from rest");
    }

    @Test
    void ofTwoHandlesUnderThePointerTheNearerInDepthWins() {
        // Seen level and at 45 degrees, the arrows of X and Z lie one over the other, one coming nearer.
        Camera level = Camera.perspective(60, 1, 0.1f, 1000);
        t.position.set(0, 0, 0);
        for (int side = 1; side >= -1; side -= 2) {
            level.setPosition(-7 * side, 0, 7 * side);
            level.setYaw(side == 1 ? -45 : 135);
            assertTrue(handles.press(level, side * 40 * 2 / SIZE, 0));
            handles.drag(level, side * 60 * 2 / SIZE, 0);
            assertTrue(side == 1 ? t.position.z > 0.1f && t.position.x == 0 : t.position.x > 0.1f && t.position.z == 0, "side " + side + ": " + t.position);
            handles.cancel();
        }
    }

    @Test
    void theHandlesAreTheSameSizeAtAnyDistance() {
        Camera ahead = Camera.perspective(60, 1, 0.1f, 1000);
        ahead.setYaw(-90);
        t.position.set(0, 0, 0);
        for (float distance : new float[] { 2, 10, 300 }) {
            ahead.setPosition(0, 0, distance);
            assertTrue(handles.press(ahead, 85 * 2 / SIZE, 0), "at " + distance);
            handles.release();
            assertFalse(handles.press(ahead, 105 * 2 / SIZE, 0), "at " + distance);
        }
    }

    @Test
    void drawingAllocatesNothing() {
        Aegis aegis = Aegis.headless(4096);
        for (Tool tool : new Tool[] { Tool.MOVE, Tool.ROTATE, Tool.SCALE }) {
            handles.setTool(tool);
            Runnable frame = () -> {
                aegis.begin(800, 800);
                handles.hover(camera, 0.1f, 0.1f);
                handles.draw(camera, aegis, 0, 0, SIZE, SIZE);
                aegis.end();
            };
            for (int i = 0; i < 20_000; i++) frame.run();
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 1_000; i++) frame.run();
            assertEquals(0, (threads.getCurrentThreadAllocatedBytes() - before) / 1_000, tool + ", bytes a frame");
        }
    }

    private void turn(Snapping.Steps steps) {
        snapping.setSteps(steps);
        snapping.setOn(true);
    }

    @Test
    void aGlobalMoveLandsOnTheGrid() {
        turn(Snapping.Steps.FACTORY);
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        drag(camera, on(camera, 60, 0, 0).add(0.9f, 0, 0));
        assertEquals(new Vector3f(1, 0.2f, -0.1f), t.position, "from 0.3 to near 1.2; what is not dragged stays off the grid");
        handles.release();
        assertTrue(press(camera, on(camera, 33, 0, 33)));
        drag(camera, on(camera, 33, 0, 33).add(0.6f, 0, 0.7f));
        assertEquals(new Vector3f(1.5f, 0.2f, 0.5f), t.position);
    }

    @Test
    void aLocalMoveGoesByStepsFromWhereItBegan() {
        turn(Snapping.Steps.FACTORY);
        handles.setLocalAxes(true);
        t.rotation.set(0, 30, 0);
        Vector3f start = new Vector3f(t.position), ahead = new Vector3f(1, 0, 0).rotateY((float) Math.toRadians(30));
        Vector3f grabbed = on(camera, 60 * ahead.x, 0, 60 * ahead.z);
        assertTrue(press(camera, grabbed), "the arrow of X is turned as the entity is");
        drag(camera, new Vector3f(grabbed).fma(1.1f, ahead));
        near(new Vector3f(start).fma(1, ahead), t.position, 1e-4f, "two steps of a half");
    }

    @Test
    void aTurnAndAScaleGoBySteps() {
        turn(Snapping.Steps.FACTORY);
        handles.setTool(Tool.ROTATE);
        assertTrue(press(flat, on(flat, 90, 0, 0)));
        turnTo(5);
        assertEquals(new Vector3f(), t.rotation);
        turnTo(50);
        assertEquals(new Vector3f(0, 0, 45), t.rotation);
        handles.cancel();

        handles.setTool(Tool.SCALE);
        assertTrue(press(flat, on(flat, 80, 0, 0)));
        drag(flat, on(flat, 80 + 90 * 0.33f, 0, 0));
        assertEquals(new Vector3f(1.3f, 1, 1), t.scale);
        handles.cancel();
        t.scale.set(1, 2, 4);
        assertTrue(press(flat, world(entity)));
        drag(flat, on(flat, 90 * 0.52f, 0, 0));
        near(new Vector3f(1.5f, 3, 6), t.scale, 1e-5f, "all three together keep their proportions");
    }

    @Test
    void ctrlDoesTheOppositeOfTheButton() {
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        Vector3f to = on(camera, 60, 0, 0).add(0.9f, 0, 0);
        drag(camera, to);
        assertEquals(1.2f, t.position.x, 1e-3f);
        snapping.reverse(true);   // during the drag
        drag(camera, to);
        assertEquals(1, t.position.x);
        snapping.setOn(true);
        drag(camera, to);
        assertEquals(1.2f, t.position.x, 1e-3f);
        snapping.reverse(false);
        drag(camera, to);
        assertEquals(1, t.position.x);
    }

    @Test
    void ctrlHeldSinceBeforeThePressCounts() {
        snapping.reverse(true);
        assertTrue(press(camera, on(camera, 60, 0, 0)));
        Vector3f p = seen(camera, on(camera, 60, 0, 0));
        handles.drag(camera, p.x, p.y);
        assertEquals(0.3f, t.position.x, "a press alone still moves nothing");
        drag(camera, on(camera, 60, 0, 0).add(0.9f, 0, 0));
        assertEquals(1, t.position.x);
    }

    @Test
    void localAxesTurnWithTheEntity() {
        int mirrored = entity(EntityTree.NONE, new Vector3f(), new Vector3f(0, 30, 0), new Vector3f(-1, 1, 1));
        int hand = entity(mirrored, new Vector3f(0.1f, 0.4f, -0.2f), new Vector3f(0, 0, 20), new Vector3f(1));
        t.rotation.set(20, 40, 0);
        handles.setLocalAxes(true);
        handles.setTool(Tool.ROTATE);
        for (int e : new int[] { entity, hand }) {
            select(e);
            Matrix4f before = EntityTree.world(registry, e, new Matrix4f());
            Vector3f y = before.transformDirection(new Vector3f(0, 1, 0)).normalize(), x = before.transformDirection(new Vector3f(1, 0, 0)).normalize();
            Vector3f way = null;   // a place of the ring of Y that the camera sees from the front
            for (int i = 0; i < 12 && way == null; i++) {
                Vector3f w = new Vector3f(x).rotateAxis((float) Math.toRadians(30 * i + 15), y.x, y.y, y.z);
                if (w.dot(new Vector3f(4, 5, 9).sub(world(e)).normalize()) > 0.7f) way = w;
            }
            Vector3f grabbed = new Vector3f(way).mul(90 * unit(camera)).add(world(e));
            Vector3f local = before.invert(new Matrix4f()).transformPosition(new Vector3f(grabbed));
            Vector3f to = new Vector3f(way).rotateAxis((float) Math.toRadians(25), y.x, y.y, y.z).mul(90 * unit(camera)).add(world(e));
            assertTrue(press(camera, grabbed));
            drag(camera, to);
            Matrix4f after = EntityTree.world(registry, e, new Matrix4f());
            near(to, after.transformPosition(local), 1e-2f, "what was grabbed is where the pointer is");
            near(y, after.transformDirection(new Vector3f(0, 1, 0)).normalize(), 1e-3f, "its own Y did not move");
            handles.release();
        }
    }
}
