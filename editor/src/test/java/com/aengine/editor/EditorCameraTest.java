package com.aengine.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.core.Input;
import com.aengine.core.Keys;

import java.lang.reflect.Field;
import java.util.Arrays;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the editor's camera does with the keys and the mouse. */
class EditorCameraTest {

    private EditorCamera camera;

    @BeforeEach
    void in3D() {
        camera = new EditorCamera(false);
        camera.resize(800, 600);
    }

    @AfterEach
    void letGo() throws ReflectiveOperationException {
        hold();
        rightButton(false);
        mouse(0, 0);
    }

    @Test
    void spaceRaisesAndCtrlSpaceLowers() throws ReflectiveOperationException {
        assertEquals( 6, climbedInASecond(Keys.SPACE), 1e-4);
        assertEquals(-6, climbedInASecond(Keys.CTRL_L, Keys.SPACE), 1e-4);
        assertEquals(-6, climbedInASecond(Keys.CTRL_R, Keys.SPACE), 1e-4);
    }

    @Test
    void ctrlAloneIsLeftForShortcuts() throws ReflectiveOperationException {
        assertEquals(0, climbedInASecond(Keys.CTRL_L), 1e-4);
        assertEquals(0, climbedInASecond(Keys.CTRL_L, Keys.Z), 1e-4);
    }

    @Test
    void lettersFlyOnlyWithTheRightButton() throws ReflectiveOperationException {
        hold(Keys.W);
        camera.update(1, true);
        camera.update(1, true);
        assertEquals(new Vector3f(0, 0, 5), camera.camera().getPosition());
        assertFalse(camera.isLookingAround());
        rightButton(true);
        camera.update(1, true);
        assertTrue(camera.isLookingAround());
        assertEquals(-1, camera.camera().getPosition().z, 1e-4);
        camera.update(1, false);
        assertFalse(camera.isLookingAround(), "without the focus the button is not the camera's");
        assertEquals(-1, camera.camera().getPosition().z, 1e-4);
    }

    @Test
    void theWheelNarrowsTheViewWithinItsLimits() {
        float before = camera.camera().getProjection().m11();
        camera.wheel(1, 0, 0);
        assertTrue(camera.camera().getProjection().m11() > before);
        for (int i = 0; i < 200; i++) camera.wheel(-1, 0, 0);
        assertEquals(1 / Math.tan(Math.toRadians(60)), camera.camera().getProjection().m11(), 1e-4, "120 degrees at most");
        for (int i = 0; i < 200; i++) camera.wheel(1, 0, 0);
        assertEquals(1 / Math.tan(Math.toRadians(0.5)), camera.camera().getProjection().m11(), 0.1, "1 degree at least");
    }

    @Test
    void theViewKeepsItsPlaceWhenThePanelChangesSize() {
        camera.camera().setPosition(1, 2, 3);
        camera.resize(300, 600);
        assertEquals(new Vector3f(1, 2, 3), camera.camera().getPosition());
        assertEquals(2 * camera.camera().getProjection().m11(), camera.camera().getProjection().m00(), 1e-4);
    }

    @Test
    void inTwoDimensionsItSeesTenUnitsFromTopToBottom() {
        EditorCamera flat = new EditorCamera(true);
        flat.resize(200, 100);
        assertTrue(flat.camera().isOrthographic());
        assertEquals(0.2f, flat.camera().getProjection().m11(), 1e-6);
        assertEquals(0.1f, flat.camera().getProjection().m00(), 1e-6);
        assertEquals(new Vector3f(), flat.camera().getPosition());
    }

    @Test
    void theWheelZoomsTowardsThePointer() {
        inTwoDimensions();
        Vector3f before = under(0.5f, -0.8f);
        float height = camera.camera().getProjection().m11();
        camera.wheel(2, 0.5f, -0.8f);
        assertTrue(camera.camera().getProjection().m11() > height);
        assertEquals(0, before.distance(under(0.5f, -0.8f)), 1e-4);
        for (int i = 0; i < 1000; i++) camera.wheel(-5, 0.5f, 0.5f);
        assertTrue(camera.camera().getViewProjection().isFinite());
        for (int i = 0; i < 1000; i++) camera.wheel(5, 0.5f, 0.5f);
        assertTrue(camera.camera().getViewProjection().isFinite());
    }

    @Test
    void panningKeepsTheSceneUnderThePointerAtAnyZoom() throws ReflectiveOperationException {
        inTwoDimensions();
        for (int zoom = 0; zoom < 2; zoom++) {
            mouse(400, 300);
            camera.update(0, true);
            Vector3f held = under(0, 0);
            rightButton(true);
            cursorHidden(true);
            mouse(480, 240);   // a fifth of the half's width right, and a fifth up
            camera.update(0, true);
            assertEquals(0, held.distance(under(0.2f, 0.2f)), 1e-4);
            rightButton(false);
            cursorHidden(false);
            hold();
            camera.wheel(7, 0, 0);
        }
    }

    @Test
    void whatIsFarInZIsSeenInTheFlatView() {
        inTwoDimensions();
        for (float z : new float[] { -900, 900 }) {
            Vector4f at = camera.camera().getViewProjection().transform(new Vector4f(0, 0, z, 1));
            assertTrue(Math.abs(at.z / at.w) < 1);
        }
    }

    private void inTwoDimensions() {
        camera = new EditorCamera(true);
        camera.resize(800, 600);
    }

    /** The place in the world, at Z 0, that the flat view shows there. */
    private Vector3f under(float ndcX, float ndcY) {
        Vector3f at = camera.camera().getViewProjection().invert(new Matrix4f()).transformProject(new Vector3f(ndcX, ndcY, 0));
        return at.set(at.x, at.y, 0);
    }

    /** As if the cursor were captured already: capturing it needs a window. */
    private void cursorHidden(boolean hidden) throws ReflectiveOperationException {
        Field field = EditorCamera.class.getDeclaredField("isCursorHidden");
        field.setAccessible(true);
        field.set(camera, hidden);
    }

    private static void mouse(double x, double y) throws ReflectiveOperationException {
        for (String name : new String[] { "mouseX", "mouseY" }) {
            Field field = Input.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, name.equals("mouseX") ? x : y);
        }
    }

    private float climbedInASecond(int... held) throws ReflectiveOperationException {
        camera.update(1, true);   // the first frame only learns where the mouse is
        float from = camera.camera().getPosition().y;
        hold(held);
        camera.update(1, true);
        hold();
        return camera.camera().getPosition().y - from;
    }

    /** Holds these keys and no others. A real press needs a window. */
    private static void hold(int... held) throws ReflectiveOperationException {
        boolean[] keys = state("keys");
        Arrays.fill(keys, false);
        for (int key : held) keys[key] = true;
    }

    private static void rightButton(boolean down) throws ReflectiveOperationException { state("mouseButtons")[1] = down; }

    private static boolean[] state(String name) throws ReflectiveOperationException {
        Field field = Input.class.getDeclaredField(name);
        field.setAccessible(true);
        return (boolean[]) field.get(null);
    }
}
