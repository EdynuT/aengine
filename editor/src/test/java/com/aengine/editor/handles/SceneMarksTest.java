package com.aengine.editor.handles;

import com.aengine.aegis.Aegis;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.Projection;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorState;
import com.aengine.editor.ViewportPicking;
import com.aengine.graphics.Camera;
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

/** The icons and beams of what has no shape, seen from Z = 10 towards -Z, with no window. */
class SceneMarksTest {

    private static final int SIZE = 720;

    private final Registry registry = new Registry();
    private final SceneMarks marks = new SceneMarks(registry);
    private final Camera view = Camera.perspective(60, 1, 0.1f, 1000);

    SceneMarksTest() {
        view.setYaw(-90);
        view.setPitch(0);
        view.setPosition(0, 0, 10);
        marks.resize(SIZE, SIZE);
        marks.setAspect(2);
    }

    @AfterEach
    void asItWas() { EditorState.deselect(); }

    private int entity(Object what, Vector3f position, Vector3f rotation) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(position, rotation, new Vector3f(1, 1, 1)));
        if (what instanceof CameraComponent c) registry.addComponent(e, c);
        if (what instanceof AudioSourceComponent a) registry.addComponent(e, a);
        return e;
    }

    private int camera(float x, float y, float z, float turnX, float turnY, float turnZ) {
        return entity(new CameraComponent(), new Vector3f(x, y, z), new Vector3f(turnX, turnY, turnZ));
    }

    /** Puts it inside another, its place now measured from there: {@link EntityTree#put} would keep it where it is. */
    private void putAsItIs(int e, int parent) {
        TransformComponent t = registry.getComponent(e, TransformComponent.class);
        Vector3f position = new Vector3f(t.position), rotation = new Vector3f(t.rotation);
        assertTrue(EntityTree.put(registry, e, parent));
        t.position.set(position);
        t.rotation.set(rotation);
    }

    /** What is under the middle of the icon an entity has. */
    private int underIconOf(int e) {
        assertTrue(marks.placeIcon(view, e));
        return marks.under(view, marks.middleX / SIZE * 2 - 1, 1 - marks.middleY / SIZE * 2);
    }

    @Test
    void aCameraIsSelectedByItsIcon() {
        int camera = camera(2, 1, 0, 0, 0, 0), sound = entity(new AudioSourceComponent(), new Vector3f(-2, 0, 0), new Vector3f());
        assertEquals(camera, underIconOf(camera));
        assertEquals(sound, underIconOf(sound));
        assertEquals(-1, marks.under(view, 0, -0.9f));

        ViewportPicking picking = new ViewportPicking(registry, new Object(), new ArrayList<>()::add, new Snapping(), marks);
        assertTrue(marks.placeIcon(view, camera));
        picking.press(view, marks.middleX / SIZE * 2 - 1, 1 - marks.middleY / SIZE * 2, false);
        assertEquals(camera, EditorState.getSelectedEntity());

        registry.addComponent(sound, new MeshComponent());
        assertEquals(-1, marks.under(view, view.getViewProjection().transform(new Vector4f(-2, 0, 0, 1)).x / 10, 0), "a mesh is seen by itself");
    }

    @Test
    void theNearestIconWins() {
        int far = entity(new AudioSourceComponent(), new Vector3f(0, 0, -5), new Vector3f());
        int near = entity(new AudioSourceComponent(), new Vector3f(0, 0, 4), new Vector3f());
        entity(new AudioSourceComponent(), new Vector3f(0, 0, 1), new Vector3f());
        assertEquals(near, marks.under(view, 0, 0));
        assertEquals(near, underIconOf(far));
    }

    @Test
    void anIconBehindTheCameraIsNotThere() {
        int behind = camera(0, 0, 15, 0, 0, 0);
        assertFalse(marks.placeIcon(view, behind));
        assertEquals(-1, marks.under(view, 0, 0));
    }

    @Test
    void anIconIsAsLargeFromAnyDistance() {
        for (float z : new float[] { 5, 0, -200 }) {
            int sound = entity(new AudioSourceComponent(), new Vector3f(0, 0, z), new Vector3f());
            float inside = (SceneMarks.REACH - 1) * 2 / SIZE, outside = (SceneMarks.REACH + 1) * 2 / SIZE;
            assertEquals(sound, marks.under(view, inside, 0), "at " + z);
            assertEquals(-1, marks.under(view, outside, 0), "at " + z);
            registry.destroyEntity(sound);
        }
    }

    private record Line(Vector3f from, Vector3f to) {}

    private List<Line> edges(int e) {
        List<Line> all = new ArrayList<>();
        marks.edges(e, (a, b) -> all.add(new Line(new Vector3f(a), new Vector3f(b))));
        return all;
    }

    private static Vector3f most(List<Line> lines) {
        Vector3f most = new Vector3f(Float.NEGATIVE_INFINITY);
        for (Line l : lines) most.max(l.from).max(l.to);
        return most;
    }

    private static Vector3f least(List<Line> lines) {
        Vector3f least = new Vector3f(Float.POSITIVE_INFINITY);
        for (Line l : lines) least.min(l.from).min(l.to);
        return least;
    }

    private static void near(float x, float y, float z, Vector3f is) {
        assertTrue(is.distance(x, y, z) < 1e-3f, is + " is not " + x + ", " + y + ", " + z);
    }

    @Test
    void whatACameraSeesFollowsItsFields() {
        int e = camera(1, 2, 3, 0, 0, 0);
        CameraComponent c = registry.getComponent(e, CameraComponent.class);
        c.projection = Projection.PERSPECTIVE;
        c.fov = 90;
        c.far = 10;
        assertEquals(8, edges(e).size(), "a pyramid");
        near(1 + 20, 2 + 10, 3, most(edges(e)));
        near(1 - 20, 2 - 10, 3 - 10, least(edges(e)));
        c.far = 5000;
        near(1 - 40, 2 - 20, 3 - 20, least(edges(e)));

        c.projection = Projection.ORTHOGRAPHIC;
        c.height = 6;
        c.far = 10;
        assertEquals(12, edges(e).size(), "a box");
        assertEquals(1 + 6, most(edges(e)).x, 1e-3f);
        assertEquals(2 + 3, most(edges(e)).y, 1e-3f);
        assertEquals(1 - 6, least(edges(e)).x, 1e-3f);

        int parent = entity(null, new Vector3f(100, 0, 0), new Vector3f(0, 90, 0));
        putAsItIs(e, parent);
        assertTrue(least(edges(e)).x > 80, "it goes where the entity it is inside does");
    }

    /** How much is drawn. */
    private int drawn(Aegis aegis) {
        aegis.begin(SIZE, SIZE);
        marks.draw(view, aegis, 0, 0, SIZE, SIZE);
        aegis.end();
        return aegis.drawList().indexCount();
    }

    @Test
    void theLinesOfACameraBesideTheViewDoNotCrossTheScreen() {
        // Behind the view and looking away from it: divided by W without a cut, it would be seen.
        camera(3, 0, 30, 0, 180, 0);
        assertEquals(0, drawn(Aegis.headless(4096)));
    }

    @Test
    void theLensPointsWhereTheCameraLooks() {
        int e = camera(0, 0, 0, 0, -90, 0);   // towards +X, the right of the view
        assertTrue(marks.placeIcon(view, e));
        assertEquals(1, marks.aheadX, 1e-3f);
        assertEquals(0, marks.aheadY, 1e-3f);
        assertEquals(SIZE / 2f - SceneMarks.LENS, marks.middleX, 1e-2f, "the end of the lens is where the camera is");
        registry.getComponent(e, TransformComponent.class).rotation.set(90, 0, 0);
        assertTrue(marks.placeIcon(view, e));
        assertEquals(-1, marks.aheadY, 1e-3f, "up, and the screen counts down");
        registry.getComponent(e, TransformComponent.class).rotation.set(0, 0, 0);
        assertTrue(marks.placeIcon(view, e));
        assertEquals(1, marks.aheadX, 1e-3f, "seen from right behind it stays upright");
        assertEquals(-1, marks.upY, 1e-3f);
        assertEquals(SIZE / 2f, marks.middleX, 1e-2f);
    }

    @Test
    void lookingLeftTheIconIsNotUpsideDown() {
        for (int turn = 5; turn < 360; turn += 10) {
            if (turn > 85 && turn < 95 || turn > 265 && turn < 275) continue;
            // Around Z of a camera that looks right: everywhere on the plane of the screen.
            int parent = entity(null, new Vector3f(), new Vector3f(0, 0, turn)), e = camera(0, 0, 0, 0, -90, 0);
            putAsItIs(e, parent);
            assertTrue(marks.placeIcon(view, e));
            assertEquals(Math.cos(Math.toRadians(turn)), marks.aheadX, 1e-3, "at " + turn);
            assertEquals(-Math.sin(Math.toRadians(turn)), marks.aheadY, 1e-3, "at " + turn);
            assertTrue(marks.upY < 0, "at " + turn);
            assertEquals(0, marks.aheadX * marks.upX + marks.aheadY * marks.upY, 1e-3, "at " + turn);
        }
    }

    @Test
    void hiddenBeamsLeaveTheIcons() {
        int e = camera(0, 0, 0, 0, -90, 0);
        Aegis aegis = Aegis.headless(4096);
        int with = drawn(aegis);
        marks.setBeamsShown(false);
        int without = drawn(aegis);
        assertTrue(without > 0 && without < with, without + " of " + with);
        assertEquals(e, underIconOf(e));
    }

    @Test
    void drawingAHundredIconsAllocatesNothing() {
        for (int i = 0; i < 100; i++) {
            Vector3f at = new Vector3f(i % 10 - 5, i / 10 - 5, 0);
            entity(i % 2 == 0 ? new CameraComponent() : new AudioSourceComponent(), at, new Vector3f(i, i * 7, 0));
        }
        Aegis aegis = Aegis.headless(8192);
        Runnable frame = () -> {
            aegis.begin(SIZE, SIZE);
            marks.under(view, 0.1f, 0.1f);
            marks.draw(view, aegis, 0, 0, SIZE, SIZE);
            aegis.end();
        };
        for (int i = 0; i < 5_000; i++) frame.run();
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000; i++) frame.run();
        assertEquals(0, (threads.getCurrentThreadAllocatedBytes() - before) / 1_000, "bytes a frame");
    }
}
