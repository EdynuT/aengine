package com.aengine.editor;

import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.graphics.Camera;
import com.aengine.graphics.Renderer2D;
import com.aengine.graphics.Renderer3D;

/**
 * What the editor draws under the scene, to judge places and sizes by: in 3D a ground with a grid,
 * and in the flat view a grid behind everything. The game shows neither.
 */
final class Ground {

    private static final Vector3f POSITION = new Vector3f(0.0f, EditorCommands.GROUND_Y, 0.0f);
    private static final Vector3f TURN = new Vector3f();
    private static final Vector3f SIZE = new Vector3f(1024.0f, 1.0f, 1024.0f);
    private static final Vector4f COLOR = new Vector4f(0.50f, 0.50f, 0.50f, 1.0f);

    /** The flat grid's lines: one each unit, one each ten, and the two through the middle of the world. */
    private static final Vector4f UNIT = new Vector4f(0.0f, 0.0f, 0.0f, 0.13f);
    private static final Vector4f TEN  = new Vector4f(0.0f, 0.0f, 0.0f, 0.25f);
    private static final Vector4f AXIS = new Vector4f(0.0f, 0.0f, 0.0f, 0.55f);
    /** Lines closer than this, in pixels, are not drawn: they would be a stain. */
    private static final float CLOSEST = 8.0f;

    private final Vector3f at = new Vector3f(), size = new Vector3f();

    /**
     * Draws it, in an image that has begun and holds nothing yet.
     *
     * @param camera what it is seen through
     * @param pixels how many pixels high the image is
     */
    void draw(Camera camera, int pixels) {
        if (!camera.isOrthographic()) Renderer3D.drawPlane(POSITION, TURN, SIZE, COLOR);
        else if (pixels > 0)          flat(camera, pixels);
    }

    private void flat(Camera camera, int pixels) {
        float halfHeight = 1.0f / camera.getProjection().m11(), halfWidth = 1.0f / camera.getProjection().m00();
        float pixel = 2.0f * halfHeight / pixels;
        Vector3f middle = camera.getPosition();
        for (int step = 1; step <= 10; step *= 10) {
            if (step / pixel < CLOSEST) continue;
            lines(middle.x, halfWidth, middle.y, halfHeight, pixel, step, true);
            lines(middle.y, halfHeight, middle.x, halfWidth, pixel, step, false);
        }
        line(0, middle.x, halfWidth, middle.y, halfHeight, pixel, AXIS, true);
        line(0, middle.y, halfHeight, middle.x, halfWidth, pixel, AXIS, false);
    }

    /** The lines at the multiples of a step, but for those a stronger one is over. */
    private void lines(float across, float half, float along, float reach, float pixel, int step, boolean upright) {
        int last = (int) Math.floor((across + half) / step);
        for (int i = (int) Math.ceil((across - half) / step); i <= last; i++) {
            if (i == 0 || step == 1 && i % 10 == 0) continue;
            line(i * step, across, half, along, reach, pixel, step == 1 ? UNIT : TEN, upright);
        }
    }

    /** One line, a pixel wide, moved to the middle of the pixel it is in so that it is on that one alone. */
    private void line(float place, float across, float half, float along, float reach, float pixel, Vector4f color, boolean upright) {
        float edge = across - half;
        if (place < edge || place > across + half) return;
        float on = edge + ((float) Math.floor((place - edge) / pixel) + 0.5f) * pixel;
        if (upright) Renderer2D.drawQuad(at.set(on, along, 0), size.set(pixel, 2.0f * reach, 1), color);
        else         Renderer2D.drawQuad(at.set(along, on, 0), size.set(2.0f * reach, pixel, 1), color);
    }
}
