package com.aengine.editor.handles;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisIcons;
import com.aengine.aegis.AegisStyle;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.Projection;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorState;
import com.aengine.graphics.Camera;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * What shows the entities of the scene that have no shape: an icon over each camera and each sound,
 * the same size at any distance, and what each camera sees. An icon is pressed as a mesh is.
 */
public final class SceneMarks {

    /** Takes each edge of what a camera sees. */
    interface Lines { void line(Vector3f from, Vector3f to); }

    /** How near an icon's middle the pointer has to be, in the interface's units. */
    static final float REACH = 15.0f;
    /** From the middle of a camera's icon to the end of its lens, which is where the camera is. */
    static final float LENS = 15.0f;

    /** How far what a camera sees is drawn, when it sees further. */
    private static final float FARTHEST = 20.0f;
    private static final float DASH = 6.0f, GAP = 5.0f, WIDTH = 1.5f;
    /** The interface has room for so many shapes: past this, the rest of the beams are not drawn. */
    private static final int MOST_DASHES = 2000;
    private static final float FILL = 0.05f;
    private static final float[] OTHERS = { 0.80f, 0.81f, 0.83f, 1.0f };
    private static final float[] BEHIND = { 0.08f, 0.085f, 0.09f, 1.0f };

    // Kept, as asking with the types written out makes an array at each call.
    private static final Class<?>[] CAMERAS = { TransformComponent.class, CameraComponent.class };
    private static final Class<?>[] SOUNDS  = { TransformComponent.class, AudioSourceComponent.class };

    private final Registry registry;
    private float width = 1.0f, height = 1.0f;
    private boolean beams = true;
    private float aspect = 16.0f / 9.0f;

    // The icon last placed: where the entity is seen and how far away, the middle of its icon, and
    // which way the lens points and is up, all in the interface's units from the view's top left.
    private float atX, atY, away;
    float middleX, middleY, aheadX, aheadY, upX, upY;

    private final Matrix4f world = new Matrix4f();
    private final Vector3f place = new Vector3f(), x = new Vector3f(), y = new Vector3f(), z = new Vector3f();
    private final Vector4f seen = new Vector4f();
    /** The corners of what a camera sees: four at one end, and four at the other. */
    private final Vector3f[] corners = new Vector3f[8], side = new Vector3f[4];
    private final float[] face = new float[HandleMath.MOST_CORNERS * 2];

    // What is drawn with, during a draw.
    private Aegis aegis;
    private Matrix4f viewProjection;
    private float left, top;
    private float[] colour;
    private int dashes;
    private final Lines screen = this::dashed;
    private AegisIcons icons;
    private int sound;

    /** @param registry where the entities are */
    public SceneMarks(Registry registry) {
        this.registry = registry;
        for (int i = 0; i < 8; i++) corners[i] = new Vector3f();
    }

    /** Says how large the view is, in the interface's units. */
    public void resize(float width, float height) {
        this.width = width;
        this.height = height;
    }

    /** Says the shape of the game's image, its width over its height: what a camera sees has it. */
    public void setAspect(float aspect) { if (aspect > 0.0f && Float.isFinite(aspect)) this.aspect = aspect; }

    /** @return whether what the cameras see is drawn */
    public boolean areBeamsShown() { return beams; }

    /** Draws it, or no longer does; the icons stay. */
    public void setBeamsShown(boolean shown) { beams = shown; }

    // =========================================================================
    // The icons
    // =========================================================================

    private boolean isCamera(int entity) { return registry.hasComponent(entity, CameraComponent.class); }

    /** Whether an entity has an icon: a camera or a sound, with a place, and nothing else to be seen by. */
    private boolean hasIcon(int entity) {
        return registry.hasComponent(entity, TransformComponent.class)
            && !registry.hasComponent(entity, MeshComponent.class) && !registry.hasComponent(entity, SpriteComponent.class);
    }

    /** Works out where an entity's icon is. @return whether it is in front of the view */
    boolean placeIcon(Camera camera, int entity) {
        Matrix4f m = camera.getViewProjection();
        EntityTree.world(registry, entity, world).getTranslation(place);
        float w = m.m03() * place.x + m.m13() * place.y + m.m23() * place.z + m.m33();
        float depth = m.m02() * place.x + m.m12() * place.y + m.m22() * place.z + m.m32();
        if (!(w > 0.01f) || depth < -w || depth > w) return false;
        atX = screenX((m.m00() * place.x + m.m10() * place.y + m.m20() * place.z + m.m30()) / w);
        atY = screenY((m.m01() * place.x + m.m11() * place.y + m.m21() * place.z + m.m31()) / w);
        away = depth / w;   // more is farther, in both projections
        middleX = atX;
        middleY = atY;
        aheadX = 1.0f;
        aheadY = 0.0f;
        if (isCamera(entity)) turnLens(m, w);
        // Up is whichever side of it is up on the screen: pointing left it is mirrored, not turned over.
        upX = aheadX >= 0.0f ? aheadY : -aheadY;
        upY = aheadX >= 0.0f ? -aheadX : aheadX;
        return true;
    }

    /** Points the lens where the camera looks, as that is seen. Looked at from right behind or in front, it stays. */
    private void turnLens(Matrix4f m, float w) {
        axes();
        // How the place on the screen changes going ahead, in units for each unit of length there.
        float up = (float) Math.sqrt(m.m01() * m.m01() + m.m11() * m.m11() + m.m21() * m.m21());
        float unit = 2.0f * w / (up * height);
        float dw = -(m.m03() * z.x + m.m13() * z.y + m.m23() * z.z);
        float dx = -(m.m00() * z.x + m.m10() * z.y + m.m20() * z.z), dy = -(m.m01() * z.x + m.m11() * z.y + m.m21() * z.z);
        float ndcX = atX / width * 2.0f - 1.0f, ndcY = 1.0f - atY / height * 2.0f;
        float goX = (dx - ndcX * dw) / w * 0.5f * width * unit, goY = -(dy - ndcY * dw) / w * 0.5f * height * unit;
        float aside = (float) Math.hypot(goX, goY);
        if (!(aside > 0.05f)) return;
        aheadX = goX / aside;
        aheadY = goY / aside;
        float back = LENS * Math.min(aside, 1.0f);   // the end of the lens is where the camera is
        middleX = atX - aheadX * back;
        middleY = atY - aheadY * back;
    }

    /** The camera's own axes in the world, from {@link #world}, square and one long, as {@link Camera#setWorld} takes them. */
    private void axes() {
        world.getColumn(2, z);
        if (z.lengthSquared() < 1e-12f) z.set(0, 0, 1);
        world.getColumn(1, y);
        if (y.lengthSquared() < 1e-12f) y.set(0, 1, 0);
        z.normalize();
        y.cross(z, x);
        if (x.lengthSquared() < 1e-12f) x.set(1, 0, 0);
        x.normalize();
        z.cross(x, y);
    }

    private float screenX(float ndc) { return (ndc + 1.0f) * 0.5f * width; }
    private float screenY(float ndc) { return (1.0f - ndc) * 0.5f * height; }

    /** @return the entity whose icon is at a place in the view, the nearest of several, or -1 */
    public int under(Camera camera, float ndcX, float ndcY) {
        float px = screenX(ndcX), py = screenY(ndcY), nearest = Float.POSITIVE_INFINITY;
        int found = EntityTree.NONE;
        for (int kind = 0; kind < 2; kind++) {
            var entities = kind == 0 ? registry.getEntitiesWith(CAMERAS)
                                     : registry.getEntitiesWith(SOUNDS);
            for (int i = 0; i < entities.size(); i++) {
                int entity = entities.get(i);
                if (!hasIcon(entity) || !placeIcon(camera, entity)) continue;
                if (Math.hypot(px - middleX, py - middleY) > REACH || away >= nearest) continue;
                nearest = away;
                found = entity;
            }
        }
        return found;
    }

    // =========================================================================
    // What a camera sees
    // =========================================================================

    /** Works out the {@link #corners} of what a camera sees, from its fields. */
    private void see(int entity) {
        CameraComponent c = registry.getComponent(entity, CameraComponent.class);
        EntityTree.world(registry, entity, world).getTranslation(place);
        axes();
        float end = Math.clamp(c.far, 0.001f, FARTHEST);
        boolean box = c.projection == Projection.ORTHOGRAPHIC;
        float up = box ? Math.max(c.height, 0.001f) * 0.5f : end * (float) Math.tan(Math.toRadians(Math.clamp(c.fov, 1.0f, 170.0f) * 0.5));
        for (int i = 0; i < 8; i++) {
            boolean there = i >= 4;
            float much = there || box ? up : 0.0f;   // in perspective it begins in one point
            float ahead = there ? end : box ? -end : 0.0f;
            float right = (i & 3) == 1 || (i & 3) == 2 ? 1 : -1, over = (i & 3) >= 2 ? 1 : -1;
            corners[i].set(place).fma(right * much * aspect, x).fma(over * much, y).fma(-ahead, z);
        }
    }

    /** The edges of what a camera sees: a pyramid from where it is, or a box. */
    void edges(int entity, Lines out) {
        see(entity);
        boolean box = registry.getComponent(entity, CameraComponent.class).projection == Projection.ORTHOGRAPHIC;
        for (int i = 0; i < 4; i++) {
            out.line(corners[i], corners[4 + i]);
            out.line(corners[4 + i], corners[4 + (i + 1) % 4]);
            if (box) out.line(corners[i], corners[(i + 1) % 4]);
        }
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    /**
     * Draws them over the scene. The registry must not change meanwhile.
     *
     * @param camera what the scene is seen through
     * @param x      the view's left edge, in the interface's units
     * @param y      its top edge
     */
    public void draw(Camera camera, Aegis aegis, float x, float y, float width, float height) {
        resize(width, height);
        this.aegis = aegis;
        viewProjection = camera.getViewProjection();
        left = x;
        top = y;
        dashes = 0;
        if (icons != aegis.icons()) {
            icons = aegis.icons();
            sound = icons.find("sound");
        }
        AegisStyle style = aegis.widgets().style();
        int selected = EditorState.getSelectedEntity();
        var cameras = registry.getEntitiesWith(CAMERAS);
        if (beams) {
            if (selected != EntityTree.NONE && isCamera(selected) && registry.hasComponent(selected, TransformComponent.class)) {
                beam(selected, style.axisHover);
            }
            for (int i = 0; i < cameras.size(); i++) if (cameras.get(i) != selected) beam(cameras.get(i), OTHERS);
        }
        for (int i = 0; i < cameras.size(); i++) {
            int entity = cameras.get(i);
            if (hasIcon(entity) && placeIcon(camera, entity)) film(entity == selected ? style.axisHover : OTHERS);
        }
        var sounds = registry.getEntitiesWith(SOUNDS);
        for (int i = 0; i < sounds.size(); i++) {
            int entity = sounds.get(i);
            if (isCamera(entity) || !hasIcon(entity) || !placeIcon(camera, entity)) continue;
            float r = REACH - 1.0f, half = icons == null ? 0.0f : icons.size() * 0.5f;
            aegis.addRoundedRect(left + middleX - r, top + middleY - r, r * 2, r * 2, r, BEHIND[0], BEHIND[1], BEHIND[2], 0.75f);
            aegis.addIcon(sound, left + middleX - half, top + middleY - half, entity == selected ? style.axisHover : OTHERS);
        }
    }

    private void beam(int entity, float[] colour) {
        if (dashes >= MOST_DASHES) return;
        this.colour = colour;
        see(entity);
        for (int i = 0; i < 4; i++) {
            side[0] = corners[i];
            side[1] = corners[(i + 1) % 4];
            side[2] = corners[4 + (i + 1) % 4];
            side[3] = corners[4 + i];
            fill(HandleMath.face(viewProjection, side, 4, face));
        }
        if (registry.getComponent(entity, CameraComponent.class).projection == Projection.ORTHOGRAPHIC) {
            System.arraycopy(corners, 4, side, 0, 4);   // seen along it, a box has no sides to fill
            fill(HandleMath.face(viewProjection, side, 4, face));
        }
        edges(entity, screen);
    }

    /** Fills the face, a fan of shapes of four corners around its first. */
    private void fill(int count) {
        for (int i = 1; i + 1 < count; i += 2) {
            int last = Math.min(i + 2, count - 1);
            aegis.addQuad(faceX(0), faceY(0), faceX(i), faceY(i), faceX(i + 1), faceY(i + 1), faceX(last), faceY(last),
                          colour[0], colour[1], colour[2], FILL);
        }
    }

    private float faceX(int i) { return left + screenX(face[i * 2]); }
    private float faceY(int i) { return top + screenY(face[i * 2 + 1]); }

    private void dashed(Vector3f from, Vector3f to) {
        if (!HandleMath.segment(viewProjection, from, to, seen)) return;
        float x0 = left + screenX(seen.x), y0 = top + screenY(seen.y);
        float dx = left + screenX(seen.z) - x0, dy = top + screenY(seen.w) - y0, length = (float) Math.hypot(dx, dy);
        if (length < 1.0f) return;   // looked at from its end
        dx /= length;
        dy /= length;
        float longer = Math.max(1.0f, length / 500.0f);   // no more than so many in a line
        for (float at = 0.0f; at < length && dashes < MOST_DASHES; at += (DASH + GAP) * longer, dashes++) {
            float end = Math.min(at + DASH * longer, length);
            aegis.addLine(x0 + dx * at, y0 + dy * at, x0 + dx * end, y0 + dy * end, WIDTH, colour[0], colour[1], colour[2], 0.75f);
        }
    }

    /** A film camera from its side: a body, a lens that widens, and two reels; dark behind, to be seen on anything. */
    private void film(float[] c) {
        line(-9, -2, 1, -2, 15, BEHIND);
        line(4, -2, 12, -2, 13, BEHIND);
        reel(-8, 8, 5.5f + 2, BEHIND);
        reel(2, 7, 4.5f + 2, BEHIND);

        shape(-13, -7, 4, -7, 4, 3, -13, 3, c);
        shape(6, -3, 13, -7, 13, 3, 6, -1, c);
        reel(-8, 8, 5.0f, c);
        reel(2, 7, 4.0f, c);
        reel(-8, 8, 1.5f, BEHIND);
        reel(2, 7, 1.2f, BEHIND);
    }

    private float iconX(float ahead, float up) { return left + middleX + aheadX * ahead + upX * up; }
    private float iconY(float ahead, float up) { return top + middleY + aheadY * ahead + upY * up; }

    private void line(float a0, float u0, float a1, float u1, float width, float[] c) {
        aegis.addLine(iconX(a0, u0), iconY(a0, u0), iconX(a1, u1), iconY(a1, u1), width, c[0], c[1], c[2], c[3]);
    }

    private void reel(float ahead, float up, float radius, float[] c) {
        aegis.addRoundedRect(iconX(ahead, up) - radius, iconY(ahead, up) - radius, radius * 2, radius * 2, radius, c[0], c[1], c[2], c[3]);
    }

    /** Four corners filled, with lines around, which soften its edges. */
    private void shape(float a0, float u0, float a1, float u1, float a2, float u2, float a3, float u3, float[] c) {
        aegis.addQuad(iconX(a0, u0), iconY(a0, u0), iconX(a1, u1), iconY(a1, u1), iconX(a2, u2), iconY(a2, u2), iconX(a3, u3), iconY(a3, u3),
                      c[0], c[1], c[2], c[3]);
        line(a0, u0, a1, u1, 1.5f, c);
        line(a1, u1, a2, u2, 1.5f, c);
        line(a2, u2, a3, u3, 1.5f, c);
        line(a3, u3, a0, u0, 1.5f, c);
    }
}
