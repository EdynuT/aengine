package com.aengine.editor;

import org.joml.Vector3f;

import com.aengine.core.Input;
import com.aengine.core.Keys;
import com.aengine.core.RenderMode;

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

    private final RenderMode before = RenderMode.active();
    private EditorCamera camera;

    @BeforeEach
    void in3D() {
        RenderMode.setActive(RenderMode.MODE_3D);
        camera = new EditorCamera();
        camera.resize(800, 600);
    }

    @AfterEach
    void letGo() throws ReflectiveOperationException {
        hold();
        rightButton(false);
        RenderMode.setActive(before);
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
        camera.wheel(1);
        assertTrue(camera.camera().getProjection().m11() > before);
        for (int i = 0; i < 200; i++) camera.wheel(-1);
        assertEquals(1 / Math.tan(Math.toRadians(60)), camera.camera().getProjection().m11(), 1e-4, "120 degrees at most");
        for (int i = 0; i < 200; i++) camera.wheel(1);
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
        RenderMode.setActive(RenderMode.MODE_2D);
        EditorCamera flat = new EditorCamera();
        flat.resize(200, 100);
        assertTrue(flat.camera().isOrthographic());
        assertEquals(0.2f, flat.camera().getProjection().m11(), 1e-6);
        assertEquals(0.1f, flat.camera().getProjection().m00(), 1e-6);
        assertEquals(new Vector3f(), flat.camera().getPosition());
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
