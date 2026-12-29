package com.aengine.editor.handles;

import org.joml.Vector3f;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ColliderComponent;
import com.aengine.ecs.components.ColliderType;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorState;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The lines that show where the colliders are. */
class ColliderMarksTest {

    private final Registry registry = new Registry();
    private final ColliderMarks marks = new ColliderMarks(registry);
    private final Vector3f least = new Vector3f(), most = new Vector3f();
    private int lines;

    @AfterEach
    void nothingSelected() { EditorState.deselect(); }

    private int collider(ColliderComponent collider, Vector3f at, Vector3f turned, Vector3f scale) {
        int e = registry.createEntity();
        registry.addComponent(e, new TransformComponent(at, turned, scale));
        registry.addComponent(e, collider);
        return e;
    }

    private void draw(boolean all) {
        lines = 0;
        least.set(Float.MAX_VALUE);
        most.set(-Float.MAX_VALUE);
        marks.lines(all, (from, to, trigger) -> {
            lines++;
            least.min(from).min(to);
            most.max(from).max(to);
        });
    }

    private void assertReaches(float x, float y, float z, float toX, float toY, float toZ) {
        assertEquals(0, least.distance(x, y, z), 0.01f, "from " + least);
        assertEquals(0, most.distance(toX, toY, toZ), 0.01f, "to " + most);
    }

    @Test
    void aFittedBoxIsTheEdgesOfItsObject() {
        ColliderComponent fitted = new ColliderComponent();
        fitted.fitted = true;
        collider(fitted, new Vector3f(1, 2, 3), new Vector3f(), new Vector3f(4, 1, -2));
        draw(true);
        assertEquals(12, lines);
        assertReaches(-1, 1.5f, 2, 3, 2.5f, 4);
    }

    @Test
    void aBoxWithItsOwnSizeDoesNotFollowTheScaleNorTheTurn() {
        collider(new ColliderComponent(ColliderType.AABB), new Vector3f(), new Vector3f(0, 0, 45), new Vector3f(9, 9, 9));
        draw(true);
        assertReaches(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f);
    }

    @Test
    void anOrientedBoxTurns() {
        collider(new ColliderComponent(ColliderType.OBB), new Vector3f(), new Vector3f(0, 0, 45), new Vector3f(1, 1, 1));
        draw(true);
        float reach = (float) Math.sqrt(0.5);
        assertReaches(-reach, -reach, -0.5f, reach, reach, 0.5f);
    }

    @Test
    void aBallIsThreeCirclesAroundItsOffset() {
        ColliderComponent ball = new ColliderComponent(ColliderType.SPHERE, 2, 0, 0);
        ball.offset.set(1, 0, 0);
        collider(ball, new Vector3f(), new Vector3f(), new Vector3f(1, 1, 1));
        draw(true);
        assertReaches(-1, -2, -2, 3, 2, 2);
    }

    @Test
    void onlyTheSelectedOnesAndTheirInsidesUnlessAllAreAskedFor() {
        int car = collider(new ColliderComponent(), new Vector3f(), new Vector3f(), new Vector3f(1));
        int wheel = collider(new ColliderComponent(), new Vector3f(), new Vector3f(), new Vector3f(1));
        collider(new ColliderComponent(), new Vector3f(9, 9, 9), new Vector3f(), new Vector3f(1));
        assertTrue(EntityTree.put(registry, wheel, car));
        draw(false);
        assertEquals(0, lines);
        EditorState.select(car);
        draw(false);
        assertEquals(24, lines);
        draw(true);
        assertEquals(36, lines);
    }
}
