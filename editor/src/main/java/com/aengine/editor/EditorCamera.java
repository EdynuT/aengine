package com.aengine.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.aengine.core.Input;
import com.aengine.core.Keys;
import com.aengine.graphics.Camera;

/**
 * The view the scene is edited through. It is the editor's, not an entity of the scene: the game is
 * seen through a {@link com.aengine.ecs.components.CameraComponent}.
 *
 * <p>It looks at the scene in 3D, or flat: along -Z without perspective, as a 2D game is seen. It
 * changes from one to the other while the scene is edited, and each is as it was left.</p>
 *
 * <p>Controls, all while the scene has the focus:</p>
 * <ul>
 *   <li><b>Right mouse button + drag</b> — in 3D, looks around (yaw and pitch, pitch
 *       held between -89.9 and 89.9 degrees); flat, the scene goes with
 *       the pointer.</li>
 *   <li><b>Shift + right mouse button + drag</b> — in 3D, slides sideways and forward
 *       instead of turning.</li>
 *   <li><b>Right mouse button held + W A S D</b> — flies at 6 units per second: forward,
 *       left, back and right along where the camera looks; flat up, left, down and right,
 *       faster the more is seen.
 *       Held with the button, as in Unity, Unreal and Godot, so the letters stay free to type
 *       and to use as shortcuts otherwise.</li>
 *   <li><b>Space / Ctrl + Space</b> — moves straight up / down at 6 units per second, flat and in
 *       3D. Ctrl alone does nothing, so shortcuts such as Ctrl+Z leave the camera where it is.</li>
 *   <li><b>Wheel</b> — in 3D, narrows and widens the field of view; flat, zooms towards the
 *       pointer.</li>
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
    /** Flat: how many units there are from top to bottom at first, and at least and at most. */
    private static final float FLAT_HEIGHT = 10.0f, LOWEST = 0.05f, HIGHEST = 10_000.0f;
    /** 3D: how far up or down it looks, in degrees. Straight up it would flip. */
    private static final float STEEPEST = 89.9f;
    /** Flat: what a notch of the wheel makes the height smaller by. */
    private static final float FLAT_ZOOM = 1.15f;
    /** How far it sees, and flat, how far behind it too: a mesh at any Z is there. */
    private static final float REACH = 1000.0f;
    /** From 3D, the flat view is of the place looked at, if it is no farther than this, or of what is ahead. */
    private static final float FARTHEST_LOOKED_AT = 200.0f, AHEAD = 10.0f;

    private final Camera camera = Camera.perspective(45.0f, 1.0f, 0.1f, REACH);
    private float width = 1.0f, height = 1.0f;
    private float fov = 45.0f;

    private boolean flat;
    /** The 3D view while it is flat, and the flat one while it is not. */
    private final Vector3f place3D = new Vector3f(0.0f, 0.0f, 5.0f), placeFlat = new Vector3f();
    private float flatHeight = FLAT_HEIGHT;
    /** Whether the other view was ever seen: if not, it starts at what this one shows. */
    private boolean seen3D, seenFlat;
    /** The 3D view the flat one was taken from: until it moves, the flat one is as it was left. */
    private final Matrix4f takenFrom = new Matrix4f();

    private final Vector3f movement = new Vector3f();
    private final Vector3f forward = new Vector3f();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f(0.0f, 1.0f, 0.0f);

    private float lastMouseX, lastMouseY;
    private boolean isFirstFrame = true;
    private boolean isCursorHidden;
    private boolean lookingAround;

    /**
     * Creates the view: in 3D 5 units back from the middle of the scene, flat over it.
     *
     * @param flat how it is at first
     */
    public EditorCamera(boolean flat) {
        this.flat = flat;
        seen3D = !flat;
        seenFlat = flat;
        project();
        standAt(flat ? placeFlat : place3D);
    }

    /** @return what the scene is seen through, always the same object */
    public Camera camera() { return camera; }

    /** @return whether the right button is held to look around: letters are then the camera's */
    public boolean isLookingAround() { return lookingAround; }

    /** @return whether it looks along -Z without perspective */
    public boolean isFlat() { return flat; }

    /**
     * Looks at the scene flat, or in 3D. Going flat, the place in the middle of the view stays there,
     * as large as it was; going back, the 3D view is as it was left.
     */
    public void setFlat(boolean flat) {
        if (flat == this.flat) return;
        if (flat) {
            place3D.set(camera.getPosition());
            // Moved or turned since; or the first time.
            if (!seenFlat || !takenFrom.equals(camera.getView())) lookAtTheSamePlace();
            takenFrom.set(camera.getView());
        } else {
            placeFlat.set(camera.getPosition());
            if (!seen3D) place3D.set(placeFlat).z = flatHeight * 0.5f / halfOpening();
        }
        this.flat = flat;
        seen3D = seenFlat = true;
        project();
        standAt(flat ? placeFlat : place3D);
        if (!flat) takenFrom.set(camera.getView());
    }

    /**
     * Where the view is, in 3D and flat, as {@link ViewFile} keeps it.
     *
     * @param flat       which of the two is seen
     * @param x          where the 3D one stands
     * @param y          its height
     * @param z          its depth
     * @param yaw        how far it is turned, in degrees
     * @param pitch      how far it looks up, in degrees
     * @param fov        its field of view, in degrees
     * @param seen3D     whether it was ever seen
     * @param flatX      the middle of the flat one
     * @param flatY      its middle, up
     * @param flatHeight how much it sees from top to bottom
     * @param seenFlat   whether it was ever seen
     * @param unmoved    whether the 3D one has stayed since the flat one was seen, which is then as it was left
     */
    public record Place(boolean flat, float x, float y, float z, float yaw, float pitch, float fov, boolean seen3D,
                        float flatX, float flatY, float flatHeight, boolean seenFlat, boolean unmoved) {

        /** What a file has been given by hand may be no place at all. */
        private boolean isOne() {
            return Float.isFinite(x + y + z + yaw + flatX + flatY) && Math.abs(pitch) <= STEEPEST
                && fov >= NARROWEST && fov <= WIDEST && flatHeight >= LOWEST && flatHeight <= HIGHEST;
        }
    }

    /** @return where it is now */
    public Place place() {
        Vector3f at3D = flat ? place3D : camera.getPosition(), atFlat = flat ? camera.getPosition() : placeFlat;
        return new Place(flat, at3D.x, at3D.y, at3D.z, camera.getYaw(), camera.getPitch(), fov, seen3D,
                         atFlat.x, atFlat.y, flatHeight, seenFlat, flat || takenFrom.equals(camera.getView()));
    }

    /**
     * Puts it where it was.
     *
     * @param place what {@link #place} gave
     * @return whether it is there; if not, that was no place, and it has not moved
     */
    public boolean stand(Place place) {
        if (!place.isOne()) return false;
        flat = place.flat;
        seen3D = place.seen3D || !flat;
        seenFlat = place.seenFlat || flat;
        fov = place.fov;
        flatHeight = place.flatHeight;
        place3D.set(place.x, place.y, place.z);
        placeFlat.set(place.flatX, place.flatY, 0.0f);
        camera.setYaw(place.yaw);
        camera.setPitch(place.pitch);
        project();
        standAt(flat ? placeFlat : place3D);
        if (!flat && place.unmoved) takenFrom.set(camera.getView());
        return true;
    }

    private void standAt(Vector3f place) { camera.setPosition(place.x, place.y, place.z); }

    /** Puts the flat view over what is in the middle of the 3D one, at Z 0, and at its size there. */
    private void lookAtTheSamePlace() {
        look();
        float distance = -place3D.z / forward.z;
        if (!(distance > 0.0f && distance < FARTHEST_LOOKED_AT)) distance = AHEAD;   // away from Z 0, or along it
        placeFlat.set(forward).mul(distance).add(place3D).z = 0.0f;
        flatHeight = Math.clamp(2.0f * distance * halfOpening(), LOWEST, HIGHEST);
    }

    /** How much of what is one unit ahead is seen above the middle of the 3D view. */
    private float halfOpening() { return (float) Math.tan(Math.toRadians(fov * 0.5f)); }

    /**
     * Fits the view to the panel that shows it. A panel without room changes nothing.
     *
     * @param width  how wide the panel is, in what the mouse is measured in
     * @param height how high
     */
    public void resize(float width, float height) {
        if (width <= 0.0f || height <= 0.0f || width == this.width && height == this.height) return;
        this.width = width;
        this.height = height;
        project();
    }

    /**
     * Shows less per notch up, and more per notch down. In 3D the field of view changes by a tenth,
     * from 1 to 120 degrees, and by half a degree at least, so that it does not get stuck near 1.
     * Flat, what is under the pointer stays there.
     *
     * @param notches how far the wheel turned
     * @param ndcX    where the pointer is, from -1 at the view's left to 1 at its right
     * @param ndcY    where it is, from -1 at the bottom to 1 at the top
     */
    public void wheel(float notches, float ndcX, float ndcY) {
        if (notches == 0.0f) return;
        if (!flat) {
            fov = Math.clamp(fov - notches * Math.max(fov * 0.1f, 0.5f), NARROWEST, WIDEST);
            project();
            return;
        }
        float before = flatHeight;
        flatHeight = Math.clamp(flatHeight * (float) Math.pow(FLAT_ZOOM, -notches), LOWEST, HIGHEST);
        project();
        float closer = (before - flatHeight) * 0.5f;
        camera.move(movement.set(ndcX * closer * width / height, ndcY * closer, 0.0f));
    }

    private void project() {
        if (flat) camera.setOrthographic(flatHeight, width / height, -REACH, REACH);
        else      camera.setPerspective(fov, width / height, 0.1f, REACH);
    }

    /** Works out {@link #forward} and {@link #right} from where it is turned. */
    private void look() {
        double radYaw = Math.toRadians(camera.getYaw()), radPitch = Math.toRadians(camera.getPitch());
        forward.set((float) (Math.cos(radYaw) * Math.cos(radPitch)), (float) Math.sin(radPitch),
                    (float) (Math.sin(radYaw) * Math.cos(radPitch))).normalize();
        forward.cross(up, right).normalize();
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

        lookingAround = input && Input.isMouseButtonPressed(BUTTON_RIGHT);
        captureCursor(deltaX != 0.0f || deltaY != 0.0f);

        look();   // before this frame's turn

        movement.zero();
        float step = SPEED * deltaTime * (flat ? flatHeight / FLAT_HEIGHT : 1.0f);

        if (lookingAround) {
            if (flat) {
                // The scene goes with the hand, as paper does. Down the screen is more in GLFW.
                float unit = flatHeight / height;
                movement.x -= deltaX * unit;
                movement.y += deltaY * unit;
            } else if (Input.isKeyPressed(Keys.SHIFT_L) || Input.isKeyPressed(Keys.SHIFT_R)) {
                movement.fma(deltaX * MOUSE_SENSITIVITY * 0.01f, right);
                movement.fma(-deltaY * MOUSE_SENSITIVITY * 0.01f, forward);
            } else {
                if (deltaX != 0.0f) camera.setYaw(camera.getYaw() + deltaX * MOUSE_SENSITIVITY);
                if (deltaY != 0.0f) {   // straight up it would flip
                    camera.setPitch(Math.clamp(camera.getPitch() - deltaY * MOUSE_SENSITIVITY, -STEEPEST, STEEPEST));
                }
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
    }

    private void captureCursor(boolean moved) {
        if (lookingAround == isCursorHidden || lookingAround && !moved) return;
        Input.setCursorMode(lookingAround);
        isCursorHidden = lookingAround;
    }
}
