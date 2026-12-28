package com.aengine.ecs;

import com.aengine.ecs.components.TransformComponent;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Entities inside entities. The transform of one that is inside another is measured from that
 * other: it moves, turns and grows with it.
 *
 * <p>Where an entity is in the world is worked out each time it is asked, from its transform and
 * those above it. Nothing is remembered, so a transform a script writes counts at once.</p>
 */
public final class EntityTree {

    /** The parent of an entity that is inside no other. */
    public static final int NONE = -1;

    /**
     * How many entities may be one inside the other. A scene file nests as they do, and the JSON
     * reader refuses a file of more than 255 levels, of which each entity takes two.
     */
    public static final int DEEPEST = 64;

    /** An axis scaled to less than this has no length to divide by. */
    private static final float NO_LENGTH = 1e-6f;

    private EntityTree() {}

    /** @return the entity this one is inside, or {@link #NONE} */
    public static int parentOf(Registry registry, int entity) {
        ParentComponent inside = registry.getComponent(entity, ParentComponent.class);
        return inside == null ? NONE : inside.parent;
    }

    /** @return whether the entity is inside the ancestor, at any depth; none is inside itself */
    public static boolean isInside(Registry registry, int entity, int ancestor) {
        for (int p = parentOf(registry, entity); p != NONE; p = parentOf(registry, p)) {
            if (p == ancestor) return true;
        }
        return false;
    }

    /**
     * The entities directly inside another, by number, lowest first.
     *
     * @param out emptied, then filled
     */
    public static void childrenOf(Registry registry, int entity, Registry.FastEntityView out) {
        out.clear();
        ComponentPool<ParentComponent> pool = registry.getPool(ParentComponent.class);
        if (pool == null) return;
        int[] owners = pool.getRawDenseToEntity();
        for (int i = 0; i < pool.size(); i++) {
            if (pool.get(owners[i]).parent == entity) out.add(owners[i]);
        }
        java.util.Arrays.sort(out.data, 0, out.size);
    }

    /**
     * Puts an entity inside another, or takes it out. It stays where it is in the world: its
     * transform is rewritten to say the same place from the new parent. If the new parent is
     * scaled unevenly and the entity is turned in it, no position, rotation and scale can say it
     * exactly, and the nearest is taken.
     *
     * @param parent the entity to put it inside, or {@link #NONE}
     * @return {@code false}, with nothing changed, if either does not exist, if the parent is the
     *         entity itself or something inside it, or if they would nest past {@link #DEEPEST}
     */
    public static boolean put(Registry registry, int entity, int parent) {
        if (!registry.isAlive(entity)) return false;
        if (parent == parentOf(registry, entity)) return true;
        if (parent != NONE) {
            if (!registry.isAlive(parent) || parent == entity || isInside(registry, parent, entity)) return false;
            if (levelsAbove(registry, parent) + 1 + levelsIn(registry, entity) > DEEPEST) return false;
        }

        // An entity with no transform is nowhere itself, but what is inside it is somewhere.
        List<TransformComponent> moved = new ArrayList<>();
        List<Matrix4f> places = new ArrayList<>();
        placesIn(registry, entity, moved, places);

        registry.removeComponent(entity, ParentComponent.class);
        if (parent != NONE) registry.addComponent(entity, new ParentComponent(parent));

        for (int i = 0; i < moved.size(); i++) {
            Matrix4f place = places.get(i);
            measureFrom(registry, parent, place);
            takeApart(place, moved.get(i));
        }
        return true;
    }

    /**
     * Where an entity is in the world: the matrix from its own space to the world's. One with no
     * transform is where its parent is.
     *
     * @return dest
     */
    public static Matrix4f world(Registry registry, int entity, Matrix4f dest) {
        TransformComponent own = registry.getComponent(entity, TransformComponent.class);
        if (own == null) dest.identity();
        else own.modelMatrix(dest);
        for (int p = parentOf(registry, entity); p != NONE; p = parentOf(registry, p)) {
            TransformComponent t = registry.getComponent(p, TransformComponent.class);
            if (t == null) continue;
            dest.scaleLocal(t.scale.x, t.scale.y, t.scale.z)
                .rotateLocalZ((float) Math.toRadians(t.rotation.z))
                .rotateLocalY((float) Math.toRadians(t.rotation.y))
                .rotateLocalX((float) Math.toRadians(t.rotation.x))
                .translateLocal(t.position.x, t.position.y, t.position.z);
        }
        return dest;
    }

    /**
     * Turns a point of the world into what the entity's position must be for it to be there.
     *
     * @param worldPoint read, then written
     */
    public static void toParentSpace(Registry registry, int entity, Vector3f worldPoint) {
        int parent = parentOf(registry, entity);
        if (parent == NONE) return;
        Matrix4f place = new Matrix4f().translation(worldPoint);
        measureFrom(registry, parent, place);
        place.getTranslation(worldPoint);
    }

    /** How many entities this one is inside of, itself counted. */
    private static int levelsAbove(Registry registry, int entity) {
        int levels = 0;
        for (int p = entity; p != NONE; p = parentOf(registry, p)) levels++;
        return levels;
    }

    /** How many levels there are inside an entity, itself not counted. */
    private static int levelsIn(Registry registry, int entity) {
        Registry.FastEntityView children = new Registry.FastEntityView();
        childrenOf(registry, entity, children);
        int levels = 0;
        for (int i = 0; i < children.size(); i++) levels = Math.max(levels, 1 + levelsIn(registry, children.get(i)));
        return levels;
    }

    /** The first transforms found going in from an entity, and where each is in the world. */
    private static void placesIn(Registry registry, int entity, List<TransformComponent> moved, List<Matrix4f> places) {
        TransformComponent own = registry.getComponent(entity, TransformComponent.class);
        if (own != null) {
            moved.add(own);
            places.add(world(registry, entity, new Matrix4f()));
            return;
        }
        Registry.FastEntityView children = new Registry.FastEntityView();
        childrenOf(registry, entity, children);
        for (int i = 0; i < children.size(); i++) placesIn(registry, children.get(i), moved, places);
    }

    /** Undoes, on a matrix of the world, the transform of an entity and of those it is inside. */
    private static void measureFrom(Registry registry, int entity, Matrix4f place) {
        if (entity == NONE) return;
        measureFrom(registry, parentOf(registry, entity), place);
        TransformComponent t = registry.getComponent(entity, TransformComponent.class);
        if (t == null) return;
        place.translateLocal(-t.position.x, -t.position.y, -t.position.z)
            .rotateLocalX((float) Math.toRadians(-t.rotation.x))
            .rotateLocalY((float) Math.toRadians(-t.rotation.y))
            .rotateLocalZ((float) Math.toRadians(-t.rotation.z))
            .scaleLocal(1 / length(t.scale.x), 1 / length(t.scale.y), 1 / length(t.scale.z));
    }

    /** A scale to divide by: an axis flattened to nothing counts as not scaled. */
    private static float length(float scale) {
        return Math.abs(scale) < NO_LENGTH ? 1 : scale;
    }

    /** Writes a matrix as a position, a rotation (X, then Y, then Z) and a scale. */
    private static void takeApart(Matrix4f m, TransformComponent t) {
        m.getTranslation(t.position);
        m.getScale(t.scale);
        Vector3f x = m.getColumn(0, new Vector3f()), y = m.getColumn(1, new Vector3f()), z = m.getColumn(2, new Vector3f());
        boolean noX = t.scale.x < NO_LENGTH, noY = t.scale.y < NO_LENGTH, noZ = t.scale.z < NO_LENGTH;
        if ((noX ? 1 : 0) + (noY ? 1 : 0) + (noZ ? 1 : 0) > 1) return;   // it has no sides to tell its rotation by

        // An entity flat on one axis, as a sprite may be: the other two say where it points.
        if (noX) y.cross(z, x);
        else if (noY) z.cross(x, y);
        else if (noZ) x.cross(y, z);
        else if (m.determinant3x3() < 0) {
            t.scale.x = -t.scale.x;   // mirrored; which axis, no matrix says
            x.negate();
        }
        x.normalize();
        y.normalize();
        z.normalize();

        float cosY = (float) Math.sqrt(x.x * x.x + y.x * y.x);
        double turnX, turnZ;
        if (cosY > NO_LENGTH) {
            turnX = Math.atan2(-z.y, z.z);
            turnZ = Math.atan2(-y.x, x.x);
        } else {
            turnX = Math.atan2(y.z, y.y);   // at 90 degrees of Y, X and Z turn about the same line
            turnZ = 0;
        }
        t.rotation.set((float) Math.toDegrees(turnX) + 0f, (float) Math.toDegrees(Math.atan2(z.x, cosY)) + 0f,
            (float) Math.toDegrees(turnZ) + 0f);   // + 0: no "-0.0" for the file and the Inspector
    }
}
