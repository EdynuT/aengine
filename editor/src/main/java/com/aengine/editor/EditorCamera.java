package com.aengine.editor;

import org.joml.Vector3f;

import com.aengine.core.Input;
import com.aengine.core.Keys;
import com.aengine.core.RenderMode;
import com.aengine.graphics.Camera;

/**
 * The view the scene is edited through. It is the editor's, not an entity of the scene: the game is
 * seen through a {@link com.aengine.ecs.components.CameraComponent}.
 *
 * <p>Controls, all while the scene has the focus:</p>
 * <ul>
 *   <li><b>Right mouse button + drag</b> — in 3D, looks around (yaw and pitch, pitch
 *       held between -89.9 and 89.9 degrees); in 2D, pans the view.</li>
 *   <li><b>Shift + right mouse button + drag</b> — in 3D, slides sideways and forward
 *       instead of turning.</li>
 *   <li><b>Right mouse button held + W A S D</b> — flies at 6 units per second: forward,
 *       left, back and right along where the camera looks; in 2D up, left, down and right.
 *       Held with the button, as in Unity, Unreal and Godot, so the letters stay free to type
 *       and to use as shortcuts otherwise.</li>
 *   <li><b>Space / Ctrl + Space</b> — moves straight up / down at 6 units per second, in 2D and
 *       3D. Ctrl alone does nothing, so shortcuts such as Ctrl+Z leave the camera where it is.</li>
 *   <li><b>Wheel</b> — in 3D, narrows and widens the field of view.</li>
 * </ul>
 *
 * <p>The cursor is hidden and captured while the right button is held and moving, and
 * released when the button is let go.</p>
 */
public final class EditorCamera {

    private static final int BUTTON_RIGHT = 1;
    private static final float SPEED = 6.0f;
    private static final float MOUSE_SENSITIVITY = 0.15f;
    private static final float NARROWEST = 1.0f, WIDEST = 120.0f;
    /** How many units the 2D view shows from top to bottom. */
    private static final float FLAT_HEIGHT = 10.0f;

    private final Camera camera = Camera.perspective(45.0f, 1.0f, 0.1f, 1000.0f);
    private float fov = 45.0f;
    private float aspect = 1.0f;
    private float yaw = -90.0f, pitch = 0.0f;

    private final Vector3f movement = new Vector3f();
    private final Vector3f forward = new Vector3f();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f(0.0f, 1.0f, 0.0f);

    private float lastMouseX, lastMouseY;
    private boolean isFirstFrame = true;
    private boolean isCursorHidden;
    private boolean lookingAround;

    /** Creates the view: in 3D 5 units back from the middle of the scene, in 2D over it. */
    public EditorCamera() {
        project();
        camera.setPosition(0.0f, 0.0f, RenderMode.is2D() ? 0.0f : 5.0f);
    }

    /** @return what the scene is seen through, always the same object */
    public Camera camera() { return camera; }

    /** @return whether the right button is held to look around: letters are then the camera's */
    public boolean isLookingAround() { return lookingAround; }

    /** Fits the view to the panel that shows it. A panel without room changes nothing. */
    public void resize(float width, float height) {
        if (width <= 0.0f || height <= 0.0f || width / height == aspect) return;
        aspect = width / height;
        project();
    }

    /**
     * Narrows the field of view by a tenth per notch up, and widens it per notch down, from 1 to 120
     * degrees. A notch is worth half a degree at least, so that it does not get stuck near 1.
     */
    public void wheel(float notches) {
        if (RenderMode.is2D() || notches == 0.0f) return;
        fov = Math.clamp(fov - notches * Math.max(fov * 0.1f, 0.5f), NARROWEST, WIDEST);
        project();
    }

    private void project() {
        if (RenderMode.is2D()) camera.setOrthographic(FLAT_HEIGHT, aspect, -1.0f, 1.0f);
        else                   camera.setPerspective(fov, aspect, 0.1f, 1000.0f);
    }

    /**
     * Moves the view by what the mouse and the keys did since the last frame.
     *
     * @param deltaTime seconds since then
     * @param input     whether they are the camera's now; without it, it stays where it is and lets
     *                  go of the cursor
     */
    public void update(float deltaTime, boolean input) {
        float mouseX = (float) Input.getMouseX();
        float mouseY = (float) Input.getMouseY();
        float deltaX = isFirstFrame ? 0.0f : mouseX - lastMouseX;
        float deltaY = isFirstFrame ? 0.0f : mouseY - lastMouseY;
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        isFirstFrame = false;

        boolean flat = RenderMode.is2D();
        lookingAround = input && Input.isMouseButtonPressed(BUTTON_RIGHT);
        captureCursor(deltaX != 0.0f || deltaY != 0.0f);

        // Where it looks, before this frame's turn.
        double radYaw = Math.toRadians(yaw);
        double radPitch = Math.toRadians(pitch);
        forward.set((float) (Math.cos(radYaw) * Math.cos(radPitch)), (float) Math.sin(radPitch),
                    (float) (Math.sin(radYaw) * Math.cos(radPitch))).normalize();
        forward.cross(up, right).normalize();

        movement.zero();
        float step = SPEED * deltaTime;

        if (lookingAround) {
            if (flat) {
                // The scene goes with the hand, as paper does. Down the screen is more in GLFW.
                movement.x -= deltaX * MOUSE_SENSITIVITY * 0.05f;
                movement.y += deltaY * MOUSE_SENSITIVITY * 0.05f;
            } else if (Input.isKeyPressed(Keys.SHIFT_L) || Input.isKeyPressed(Keys.SHIFT_R)) {
                movement.fma(deltaX * MOUSE_SENSITIVITY * 0.01f, right);
                movement.fma(-deltaY * MOUSE_SENSITIVITY * 0.01f, forward);
            } else {
                yaw += deltaX * MOUSE_SENSITIVITY;
                pitch = Math.clamp(pitch - deltaY * MOUSE_SENSITIVITY, -89.9f, 89.9f);   // straight up it would flip
            }

            float ahead = 0.0f, aside = 0.0f;
            if (Input.isKeyPressed(Keys.W)) ahead += step;
            if (Input.isKeyPressed(Keys.S)) ahead -= step;
            if (Input.isKeyPressed(Keys.D)) aside += step;
            if (Input.isKeyPressed(Keys.A)) aside -= step;
            if (flat) movement.add(aside, ahead, 0.0f);
            else      movement.fma(ahead, forward).fma(aside, right);
        }

        if (input && Input.isKeyPressed(Keys.SPACE)) {
            boolean down = Input.isKeyPressed(Keys.CTRL_L) || Input.isKeyPressed(Keys.CTRL_R);
            movement.fma(down ? -step : step, up);
        }

        if (movement.lengthSquared() > 0.0f) camera.move(movement);
        if (camera.getYaw() != yaw)     camera.setYaw(yaw);
        if (camera.getPitch() != pitch) camera.setPitch(pitch);
    }

    private void captureCursor(boolean moved) {
        if (lookingAround == isCursorHidden || lookingAround && !moved) return;
        Input.setCursorMode(lookingAround);
        isCursorHidden = lookingAround;
    }
}
