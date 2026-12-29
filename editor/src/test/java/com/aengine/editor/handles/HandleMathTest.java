package com.aengine.editor.handles;

import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.graphics.Camera;

import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandleMathTest {

    private final Camera camera = Camera.perspective(90, 1, 0.1f, 100);   // at 0, looking along -Z
    private final Vector4f line = new Vector4f();

    private boolean segment(Vector3f from, Vector3f to) { return HandleMath.segment(camera.getViewProjection(), from, to, line); }

    @Test
    void aLineInFrontIsWhereItIsSeen() {
        assertTrue(segment(new Vector3f(-1, 0, -2), new Vector3f(1, 1, -2)));
        assertEquals(0, line.distance(new Vector4f(-0.5f, 0, 0.5f, 0.5f)), 1e-4f);
    }

    @Test
    void aLineThatPassesTheCameraIsCutThere() {
        assertTrue(segment(new Vector3f(0.5f, 0, -1), new Vector3f(0.5f, 0, 5)));
        assertEquals(0.5f, line.x, 1e-4f);
        assertTrue(line.z > 0.9f && line.z < 1.5f, "it leaves by its own side, and no farther than needed: " + line.z);
        assertEquals(0, line.w, 1e-4f);
    }

    @Test
    void whatIsBehindOrBesideIsNotThere() {
        assertFalse(segment(new Vector3f(0, 0, 1), new Vector3f(3, 0, 5)));
        assertFalse(segment(new Vector3f(50, 0, -1), new Vector3f(60, 3, -1)));
    }

    @Test
    void withoutPerspectiveItIsTheSame() {
        camera.setOrthographic(10, 1, -100, 100);
        assertTrue(segment(new Vector3f(-2.5f, 0, 50), new Vector3f(2.5f, 5, -50)));
        assertEquals(0, line.distance(new Vector4f(-0.5f, 0, 0.5f, 1)), 1e-4f);
    }

    // Along an axis, on a plane, round a centre

    private static final Vector3f X = new Vector3f(1, 0, 0), Y = new Vector3f(0, 1, 0), Z = new Vector3f(0, 0, 1);
    private static final Vector3f[] AXES = { X, Y, Z };

    private static Vector3f v(float x, float y, float z) { return new Vector3f(x, y, z); }

    @Test
    void alongAnAxisIsWhereTheRayPassesClosest() {
        assertEquals(3, HandleMath.alongAxis(v(4, 7, 10), v(0, 0, -2), v(1, 2, 0), X), 1e-5f, "a ray of any length");
        assertEquals(-2, HandleMath.alongAxis(v(4, 0, 10), v(0, 0, -1), v(4, 2, 0), Y), 1e-5f);
    }

    @Test
    void anAxisAlongTheRayHasNoSuchPlace() {
        float four = (float) Math.toRadians(4), six = (float) Math.toRadians(6);
        Vector3f eye = v(0, 1, 10);
        assertTrue(Float.isNaN(HandleMath.alongAxis(eye, v(0, 0, -1), v(0, 0, 0), Z)));
        assertTrue(Float.isNaN(HandleMath.alongAxis(eye, v(0, -(float) Math.sin(four), -(float) Math.cos(four)), v(0, 0, 0), Z)));
        assertFalse(Float.isNaN(HandleMath.alongAxis(eye, v(0, -(float) Math.sin(six), -(float) Math.cos(six)), v(0, 0, 0), Z)));
        assertTrue(Float.isNaN(HandleMath.alongAxis(eye, v(0, (float) Math.sin(six), -(float) Math.cos(six)), v(0, 0, 0), Z)),
            "past where the axis vanishes, the nearest is behind the camera");
    }

    @Test
    void aPlaneIsMetInFrontAndNotEdgeOn() {
        Vector3f met = new Vector3f();
        assertTrue(HandleMath.onPlane(v(1, 5, 2), v(0, -3, 0), v(9, 1, 9), Y, met));
        assertEquals(0, met.distance(1, 1, 2), 1e-5f);
        assertFalse(HandleMath.onPlane(v(1, 5, 2), v(0, 1, 0), v(9, 1, 9), Y, met), "it is behind");
        assertFalse(HandleMath.onPlane(v(1, 5, 2), v(1, 0, 0), v(9, 1, 9), Y, met), "never");
        float four = (float) Math.toRadians(4), six = (float) Math.toRadians(6);
        assertFalse(HandleMath.onPlane(v(1, 5, 2), v((float) Math.cos(four), -(float) Math.sin(four), 0), v(9, 1, 9), Y, met));
        assertTrue(HandleMath.onPlane(v(1, 5, 2), v((float) Math.cos(six), -(float) Math.sin(six), 0), v(9, 1, 9), Y, met));
    }

    @Test
    void aTurnIsCountedAroundTheNormal() {
        Vector3f centre = v(1, 1, 1);
        assertEquals(90, HandleMath.turn(centre, Z, v(3, 1, 1), v(1, 9, 1)), 1e-4f);
        assertEquals(-90, HandleMath.turn(centre, Z, v(1, 9, 1), v(3, 1, 1)), 1e-4f);
        assertEquals(170, HandleMath.turn(centre, Z, v(2, 1, 1), v(1 + (float) Math.cos(Math.toRadians(170)), 1 + (float) Math.sin(Math.toRadians(170)), 1)), 1e-3f);
        assertEquals(0, HandleMath.turn(centre, Z, centre, v(3, 1, 1)), "the centre is in no direction");
    }

    // Steps and scale

    @Test
    void aStepTakesTheNearestMultiple() {
        assertEquals(1.5f, HandleMath.snapped(1.3f, 0.5f));
        assertEquals(-1.5f, HandleMath.snapped(-1.3f, 0.5f));
        assertEquals(0.3f, HandleMath.snapped(0.32f, 0.1f), "and not 0.3000001");
        assertEquals(1.3f, HandleMath.snapped(1.3f, 0));
        for (int i = -50; i <= 50; i++) assertEquals(i / 10f, HandleMath.snapped(i / 10f + 0.02f, 0.1f), "nor 1.3000001");
        assertEquals(-45, HandleMath.snapped(-50, 15));
        assertEquals("0.0", "" + HandleMath.snapped(-0.1f, 0.5f), "no -0.0 for the Inspector");
    }

    @Test
    void scalingThroughZeroMirrors() {
        assertEquals(-3, HandleMath.scaled(2, -1.5f, 0));
        assertEquals(3, HandleMath.scaled(-2, -1.5f, 0));
    }

    @Test
    void aScaleNeverRestsOnZero() {
        assertEquals(0.001f, HandleMath.scaled(2, 0.0001f, 0));
        assertEquals(-0.001f, HandleMath.scaled(2, -0.0001f, 0));
        assertEquals(0.001f, HandleMath.scaled(2, 0, 0));
        assertEquals(-0.001f, HandleMath.scaled(-2, 0, 0), "on the side it began");
        assertEquals(0.001f, HandleMath.scaled(0, 1, 0));
        assertEquals(0.5f, HandleMath.scaled(0, 1.5f, 0), "what was flat opens again");
    }

    @Test
    void aScaleInStepsSkipsZero() {
        assertEquals(1.2f, HandleMath.scaled(1, 1.18f, 0.1f));
        assertEquals(0.1f, HandleMath.scaled(1, 0.02f, 0.1f));
        assertEquals(-0.1f, HandleMath.scaled(1, -0.02f, 0.1f));
        assertEquals(-0.1f, HandleMath.scaled(-1, 0, 0.1f));
    }

    @Test
    void aFactorIsHowFarInHandleLengths() {
        assertEquals(1, HandleMath.factor(0.7f, 0.7f, 2));
        assertEquals(2, HandleMath.factor(2.7f, 0.7f, 2), 1e-6f);
        assertEquals(-0.5f, HandleMath.factor(-2.3f, 0.7f, 2), 1e-6f);
    }

    // Angles

    private static final Matrix3f NO_PARENT = new Matrix3f();

    private static float rad(float degrees) { return (float) Math.toRadians(degrees); }

    /** What the angles turn a thing to, as TransformComponent.modelMatrix does. */
    private static Matrix3f matrix(Vector3f angles) {
        return new Matrix3f().rotateY(rad(angles.y)).rotateX(rad(angles.x)).rotateZ(rad(angles.z));
    }

    private static void same(Matrix3f expected, Matrix3f actual, String message) {
        assertTrue(expected.equals(actual, 2e-3f), () -> message + "\n" + expected + "\n" + actual);
    }

    private static void near(float x, float y, float z, Vector3f angles, String message) {
        assertEquals(0, angles.distance(x, y, z), 2e-2f, () -> message + ": " + angles);
    }

    /** Drags a ring by small steps, as the pointer does, and says where it ends. */
    private static Vector3f drag(Matrix3f parent, Vector3f start, Vector3f axis, float degrees) {
        Vector3f now = new Vector3f(start), before = new Vector3f();
        int steps = Math.round(Math.abs(degrees));
        for (int i = 1; i <= steps; i++) {
            before.set(now);
            HandleMath.turned(parent, start, axis, degrees * i / steps, now, now);
            assertTrue(before.distance(now) < 8, "a jump from " + before + " to " + now);
        }
        return now;
    }

    @Test
    void turningBackGivesTheVeryStart() {
        Vector3f start = v(12.345f, 678.9f, -200.1f), now = v(1, 2, 3);
        HandleMath.turned(NO_PARENT, start, X, 0, now, now);
        assertEquals(start, now);
    }

    @Test
    void turningOnYPast90DoesNotTouchXAndZ() {
        near(30, 200, 0, drag(NO_PARENT, v(30, 0, 0), Y, 200), "Y alone");
        near(30, 200, 20, drag(NO_PARENT, v(30, 0, 20), Y, 200), "whatever Z is");
    }

    @Test
    void turningOnXPast90DoesNotTouchYAndZ() {
        near(170, 0, 0, drag(NO_PARENT, v(0, 0, 0), X, 170), "X alone, and not 10, 180, 180");
        near(-170, 0, 0, drag(NO_PARENT, v(0, 0, 0), X, -170), "the other way");
    }

    @Test
    void twoFullTurnsRead720() {
        for (int axis = 0; axis < 3; axis++) {
            Vector3f end = v(0, 0, 0).setComponent(axis, 720);
            near(end.x, end.y, end.z, drag(NO_PARENT, v(0, 0, 0), AXES[axis], 720), "axis " + axis);
        }
    }

    @Test
    void aTurnThroughExactly90HasNoJump() {
        for (float x : new float[] { 90, 270, 450, -90, -270 }) {
            Vector3f start = v(x - Math.signum(x) * 2, 25, 0);
            Vector3f side = matrix(v(0, 25, 0)).transform(v(1, 0, 0));   // the axis X tilts about
            Vector3f now = new Vector3f(start);
            for (int i = 1; i <= 4; i++) {
                HandleMath.turned(NO_PARENT, start, side, Math.signum(x) * i, now, now);
                near(start.x + Math.signum(x) * i, 25, 0, now, "at " + (start.x + Math.signum(x) * i));
            }
        }
    }

    @Test
    void at90ZIsKeptAndYTakesTheRest() {
        for (float x : new float[] { 90, -90, 270, 450 }) {
            Vector3f start = v(x, 40, 15), now = new Vector3f(start);
            HandleMath.turned(NO_PARENT, start, Y, 10, now, now);
            near(x, 50, 15, now, "X at " + x);
            same(new Matrix3f().rotateY(rad(10)).mul(matrix(start)), matrix(now), "it is where it was turned to, X at " + x);
        }
    }

    @Test
    void aTurnInsideATurnedParentIsAroundTheWorldsAxis() {
        Random random = new Random(7);
        for (int i = 0; i < 300; i++) {
            Matrix3f parent = matrix(angles(random));
            if (i % 2 == 0) parent.scale(-1, 1, 1);   // mirrored
            Vector3f start = angles(random), now = new Vector3f();
            float degrees = random.nextFloat(-180, 180);
            HandleMath.turned(parent, start, AXES[i % 3], degrees, start, now);
            Matrix3f expected = new Matrix3f().rotate(rad(degrees), AXES[i % 3]).mul(parent).mul(matrix(start));
            same(expected, new Matrix3f(parent).mul(matrix(now)), "case " + i);
        }
    }

    private static Vector3f angles(Random random) {
        return v(random.nextFloat(-180, 180), random.nextFloat(-180, 180), random.nextFloat(-180, 180));
    }

    @Test
    void aTurnUnderAMirroredParentGoesTheWayThePointerDoes() {
        Matrix3f parent = new Matrix3f().scale(-1, 1, 1);
        Vector3f[] starts = { v(20, 30, 0), v(0, 30, 0), v(20, 30, 40) };   // each can be turned exactly on X, Y, Z
        for (int axis = 0; axis < 3; axis++) {
            Vector3f start = starts[axis], all = new Vector3f(), own = new Vector3f();
            Vector3f inTheWorld = parent.transform(matrix(start).transform(new Vector3f(AXES[axis])));
            Matrix3f expected = new Matrix3f().rotate(rad(25), inTheWorld).mul(parent).mul(matrix(start));
            HandleMath.turned(parent, start, inTheWorld, 25, start, all);
            same(expected, new Matrix3f(parent).mul(matrix(all)), "turned, axis " + axis);
            assertTrue(HandleMath.turnedLocally(start, axis, -25, own));
            same(expected, new Matrix3f(parent).mul(matrix(own)), "turnedLocally, axis " + axis);
        }
    }

    @Test
    void aLocalTurnChangesOneNumberWhenThatIsExact() {
        Vector3f dest = v(7, 7, 7);
        assertTrue(HandleMath.turnedLocally(v(10, 20, 30), 2, 400, dest));
        assertEquals(v(10, 20, 430), dest);
        assertTrue(HandleMath.turnedLocally(v(10, 20, 0), 0, 5, dest));
        assertEquals(v(15, 20, 0), dest);
        assertTrue(HandleMath.turnedLocally(v(0, 20, 0), 1, 5, dest));
        assertEquals(v(0, 25, 0), dest);
        assertFalse(HandleMath.turnedLocally(v(10, 20, 30), 0, 5, dest));
        assertFalse(HandleMath.turnedLocally(v(10, 20, 0), 1, 5, dest));
        assertEquals(v(0, 25, 0), dest, "left as it was");
    }

    @Test
    void aTurnInTheWorldChangesOneNumberWhenThatIsExact() {
        Vector3f[] starts = { v(10, 0, 30), v(10, 20, 30), v(0, 0, 30) };
        for (int axis = 0; axis < 3; axis++) {
            Vector3f to = new Vector3f();
            assertTrue(HandleMath.turnedInTheWorld(starts[axis], axis, 25, to));
            assertEquals(new Vector3f(starts[axis]).setComponent(axis, starts[axis].get(axis) + 25), to);
            same(new Matrix3f().rotate(rad(25), AXES[axis]).mul(matrix(starts[axis])), matrix(to), "axis " + axis);
        }
        assertFalse(HandleMath.turnedInTheWorld(v(0, 1, 0), 0, 25, new Vector3f()));
        assertFalse(HandleMath.turnedInTheWorld(v(1, 0, 0), 2, 25, new Vector3f()));
    }

    @Test
    void nothingIsAllocated() {
        Vector3f start = v(10, 20, 30), now = v(10, 20, 30), eye = v(0, 1, 10), ahead = v(0, -0.5f, -1), origin = v(0, 0, 0);
        Runnable all = () -> {
            HandleMath.alongAxis(eye, ahead, origin, X);
            HandleMath.onPlane(eye, ahead, origin, Y, now);
            HandleMath.turn(origin, Y, X, Z);
            HandleMath.turned(NO_PARENT, start, X, 5, start, now);
            HandleMath.turnedLocally(start, 2, 5, now);
        };
        for (int i = 0; i < 50_000; i++) all.run();
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 10_000; i++) all.run();
        assertEquals(0, (threads.getCurrentThreadAllocatedBytes() - before) / 10_000);
    }
}
