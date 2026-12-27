package com.aengine.ecs.systems;

import com.aengine.core.Input;
import com.aengine.core.Keys;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.TransformComponent;
import java.lang.reflect.Field;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the editor's camera does with the keys that raise and lower it. */
class CameraSystemTest {

    @AfterEach
    void letGo() throws ReflectiveOperationException { hold(); }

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

    private static float climbedInASecond(int... held) throws ReflectiveOperationException {
        Registry registry = new Registry();
        int entity = registry.createEntity();
        TransformComponent transform = new TransformComponent();
        CameraComponent camera = new CameraComponent(60, 1, 1, 0.1f, 100, true);
        registry.addComponent(entity, transform);
        registry.addComponent(entity, camera);
        CameraSystem system = new CameraSystem();
        system.update(registry, 1);   // the first frame only learns where the mouse is
        hold(held);
        system.update(registry, 1);
        return transform.position.y;
    }

    /** Holds these keys and no others. A real press needs a window. */
    private static void hold(int... held) throws ReflectiveOperationException {
        Field field = Input.class.getDeclaredField("keys");
        field.setAccessible(true);
        boolean[] keys = (boolean[]) field.get(null);
        Arrays.fill(keys, false);
        for (int key : held) keys[key] = true;
    }
}
