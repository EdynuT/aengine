package com.aengine.ecs;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Entities inside entities: where they are, and that moving one in or out leaves it there. */
class EntityTreeTest {

    private final Registry registry = new Registry();

    private int entity(float x, float y, float z) {
        int id = registry.createEntity();
        registry.addComponent(id, new TransformComponent(new Vector3f(x, y, z)));
        return id;
    }

    /** One that is measured from its parent as it is made, as a file's are. */
    private int inside(int parent, float x, float y, float z) {
        int id = registry.createEntity();
        assertTrue(EntityTree.put(registry, id, parent));
        registry.addComponent(id, new TransformComponent(new Vector3f(x, y, z)));
        return id;
    }

    private TransformComponent transform(int id) { return registry.getComponent(id, TransformComponent.class); }
    private Matrix4f world(int id) { return EntityTree.world(registry, id, new Matrix4f()); }
    private Vector3f at(int id) { return world(id).getTranslation(new Vector3f()); }

    private static void near(Vector3f expected, Vector3f actual, float by) {
        assertTrue(expected.distance(actual) <= by, expected + " but it is " + actual);
    }

    private static void near(Matrix4f expected, Matrix4f actual, float by) {
        assertTrue(expected.equals(actual, by), expected + "but it is\n" + actual);
    }

    private int turnedParent() {
        int parent = entity(10, 0, 0);
        transform(parent).rotation.set(0, 30, 0);
        transform(parent).scale.set(2);
        return parent;
    }

    @Test
    void aChildIsWhereItsParentPutsItAndStaysThereWhenTakenOut() {
        int child = inside(turnedParent(), 1, 0, 0);
        near(new Vector3f(11.732051f, 0, -1), at(child), 1e-5f);

        assertTrue(EntityTree.put(registry, child, EntityTree.NONE));
        assertEquals(EntityTree.NONE, EntityTree.parentOf(registry, child));
        near(new Vector3f(11.732051f, 0, -1), transform(child).position, 1e-5f);
        near(new Vector3f(0, 30, 0), transform(child).rotation, 1e-3f);
        near(new Vector3f(2, 2, 2), transform(child).scale, 1e-5f);
    }

    @Test
    void anEntityWithoutAParentIsWhereItsTransformSays() {
        int id = entity(1.1f, -2.2f, 3.3f);
        transform(id).rotation.set(12, 34, 56);
        transform(id).scale.set(0.3f, 2, 5);
        assertEquals(transform(id).modelMatrix(new Matrix4f()), world(id));
    }

    @Test
    void anEntityIsNotPutInsideItselfNorInsideWhatIsInsideIt() {
        int a = entity(1, 0, 0), b = inside(a, 1, 0, 0), c = inside(b, 1, 0, 0);
        for (int target : new int[] {a, b, c}) assertFalse(EntityTree.put(registry, a, target));
        assertFalse(EntityTree.put(registry, a, 99), "nor in one there is not");
        assertEquals(EntityTree.NONE, EntityTree.parentOf(registry, a));
        assertTrue(EntityTree.isInside(registry, c, a));
        assertFalse(EntityTree.isInside(registry, a, c));
        assertFalse(EntityTree.isInside(registry, a, a));
        near(new Vector3f(1, 0, 0), transform(a).position, 0);
    }

    @Test
    void childrenAreGivenByNumber() {
        int a = entity(0, 0, 0), b = entity(0, 0, 0), c = entity(0, 0, 0), d = entity(0, 0, 0);
        for (int id : new int[] {d, b, c}) EntityTree.put(registry, id, a);
        Registry.FastEntityView children = new Registry.FastEntityView();
        EntityTree.childrenOf(registry, a, children);
        assertEquals(3, children.size());
        for (int i = 0; i < 3; i++) assertEquals(b + i, children.get(i));
    }

    @Test
    void destroyingAParentDestroysWhatIsInside() {
        int a = entity(0, 0, 0), b = inside(a, 0, 0, 0), c = inside(b, 0, 0, 0), other = entity(0, 0, 0);
        registry.destroyEntity(a);
        for (int id : new int[] {a, b, c}) assertFalse(registry.isAlive(id));
        assertTrue(registry.isAlive(other));
        assertEquals(1, registry.getEntityCount());
        assertEquals(EntityTree.NONE, EntityTree.parentOf(registry, registry.createEntity()), "a number used again starts outside");
    }

    /** With Y at 90 degrees X and Z turn about one line, so the angles may be others; the place may not. */
    @Test
    void takenOutOfAParentTurned90DegreesItsMatrixIsTheSame() {
        for (float y : new float[] {90, -90, 270}) {
            int parent = entity(1, 2, 3);
            transform(parent).rotation.set(20, y, 35);
            int child = inside(parent, 1, 2, 3);
            Matrix4f before = world(child);
            EntityTree.put(registry, child, EntityTree.NONE);
            near(before, world(child), 1e-4f);
        }
    }

    @Test
    void aMirroredEntityStaysMirrored() {
        for (int axis = 0; axis < 3; axis++) {
            int parent = entity(1, 2, 3);
            transform(parent).rotation.set(10, 20, 30);
            transform(parent).scale.setComponent(axis, -1);
            int child = inside(parent, 4, 5, 6);
            transform(child).rotation.set(40, 50, 60);
            Matrix4f before = world(child);
            assertTrue(before.determinant3x3() < 0);
            EntityTree.put(registry, child, EntityTree.NONE);
            near(before, world(child), 1e-4f);
        }
    }

    /** A sprite may have no depth at all, and it still points somewhere. */
    @Test
    void anEntityFlatOnOneAxisKeepsItsRotation() {
        for (int axis = 0; axis < 3; axis++) {
            int child = inside(turnedParent(), 1, 0, 0);
            transform(child).rotation.set(10, 20, 30);
            transform(child).scale.setComponent(axis, 0);
            Matrix4f before = world(child);
            EntityTree.put(registry, child, EntityTree.NONE);
            near(before, world(child), 1e-4f);
        }
    }

    @Test
    void aParentFlattenedToNothingMakesNoNaN() {
        int parent = entity(1, 2, 3), child = entity(4, 5, 6);
        transform(parent).scale.set(0);
        EntityTree.put(registry, child, parent);
        assertTrue(transform(child).position.isFinite() && transform(child).rotation.isFinite() && transform(child).scale.isFinite());
        EntityTree.put(registry, child, EntityTree.NONE);
        assertTrue(transform(child).position.isFinite() && transform(child).rotation.isFinite() && transform(child).scale.isFinite());
    }

    /** Any place, in and out of parents of any place: the matrix does not change. */
    @Test
    void movingAboutTheTreeLeavesTheWorldAsItWas() {
        Random random = new Random(7);
        for (int round = 0; round < 500; round++) {
            int a = anywhere(random), b = anywhere(random), c = anywhere(random);
            Matrix4f before = world(c);
            EntityTree.put(registry, b, a);
            EntityTree.put(registry, c, b);
            near(before, world(c), 2e-3f);
            EntityTree.put(registry, c, a);
            EntityTree.put(registry, c, EntityTree.NONE);
            near(before, world(c), 2e-3f);
        }
    }

    /** Scaled the same on every axis: only then can a transform say every place exactly. */
    private int anywhere(Random random) {
        int id = entity(random.nextFloat(-20, 20), random.nextFloat(-20, 20), random.nextFloat(-20, 20));
        transform(id).rotation.set(random.nextFloat(-360, 360), random.nextFloat(-360, 360), random.nextFloat(-360, 360));
        transform(id).scale.set(random.nextFloat(0.5f, 2));
        return id;
    }

    /** A folder has no transform; what is in it does not move when it is put elsewhere. */
    @Test
    void whatIsInAnEntityWithNoTransformStaysWhereItIs() {
        int folder = registry.createEntity();
        registry.addComponent(folder, new NameComponent("Folder"));
        int thing = inside(folder, 1, 2, 3);
        near(new Vector3f(1, 2, 3), at(thing), 0);
        EntityTree.put(registry, folder, turnedParent());
        near(new Vector3f(1, 2, 3), at(thing), 1e-5f);
        EntityTree.put(registry, folder, EntityTree.NONE);
        near(new Vector3f(1, 2, 3), transform(thing).position, 1e-5f);
    }

    @Test
    void aPointOfTheWorldAsTheParentSeesIt() {
        int child = inside(turnedParent(), 0, 0, 0);
        Vector3f point = new Vector3f(11.732051f, 0, -1);
        EntityTree.toParentSpace(registry, child, point);
        near(new Vector3f(1, 0, 0), point, 1e-5f);
        int alone = entity(0, 0, 0);
        EntityTree.toParentSpace(registry, alone, point.set(1, 2, 3));
        near(new Vector3f(1, 2, 3), point, 0);
    }

    /** The JSON reader has a limit, so the tree must have one: a scene that is saved must open. */
    @Test
    void nestingStopsAtTheDeepestAFileCanHold() {
        int top = entity(0, 0, 0), last = top;
        for (int i = 1; i < EntityTree.DEEPEST; i++) last = inside(last, 1, 0, 0);
        near(new Vector3f(EntityTree.DEEPEST - 1, 0, 0), at(last), 1e-4f);
        assertFalse(EntityTree.put(registry, entity(0, 0, 0), last));
        assertFalse(EntityTree.put(registry, top, entity(0, 0, 0)), "what is inside counts too");
    }

    @Test
    void askingWhereAllocatesNothing() {
        int child = inside(inside(turnedParent(), 1, 2, 3), 4, 5, 6);
        Matrix4f dest = new Matrix4f();
        for (int i = 0; i < 20_000; i++) EntityTree.world(registry, child, dest);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 10_000; i++) EntityTree.world(registry, child, dest);
        long each = (threads.getCurrentThreadAllocatedBytes() - before) / 10_000;
        assertEquals(0, each);
    }

    /** As a scene file holds them: by number, and what is inside each right after it. */
    @Test
    void theOrderIsTheTreesAndAllocatesNothing() {
        EntityOrder order = new EntityOrder();
        order.update(registry);
        assertEquals(0, order.size());
        int[] e = new int[7];
        for (int i = 0; i < e.length; i++) e[i] = entity(0, 0, 0);
        registry.addComponent(e[0], new com.aengine.ecs.components.CameraComponent(60, 8, 6, 0.1f, 100, true));
        EntityTree.put(registry, e[1], e[5]);
        EntityTree.put(registry, e[3], e[5]);
        EntityTree.put(registry, e[6], e[1]);
        EntityTree.put(registry, e[4], e[0]);
        order.update(registry);
        StringBuilder read = new StringBuilder();
        for (int i = 0; i < order.size(); i++) read.append(order.get(i)).append('/').append(order.depth(i)).append(' ');
        assertEquals("2/0 4/0 5/0 1/1 6/2 3/1 ", read.toString(), "the camera is not the scene's, and what is in it is at the top");

        for (int i = 0; i < 500; i++) entity(0, 0, 0);
        for (int i = 0; i < 5_000; i++) order.update(registry);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000; i++) order.update(registry);
        assertEquals(0, (threads.getCurrentThreadAllocatedBytes() - before) / 1_000);
    }
}
