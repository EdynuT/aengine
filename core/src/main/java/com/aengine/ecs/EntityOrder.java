package com.aengine.ecs;

import com.aengine.ecs.components.CameraComponent;
import java.util.Arrays;

/**
 * The scene's entities in one order: by number, and after each one those inside it. It is the
 * order the Hierarchy lists them in and a scene file holds them in, so what is drawn in it is
 * drawn the same after the file is read again.
 *
 * <p>The editor's camera is not one of them. Asking again allocates nothing, unless there are
 * more entities than there ever were.</p>
 */
public final class EntityOrder {

    private final Registry.FastEntityView all = new Registry.FastEntityView();
    /** By entity number: the first inside it, the next beside it, and the one it is inside. */
    private int[] first = new int[128], next = new int[128], up = new int[128];
    /** By place in the order. */
    private int[] entities = new int[128], depths = new int[128];
    private int size;

    /** Works the order out again, for the registry as it is now. */
    public void update(Registry registry) {
        registry.entities(all);
        size = 0;
        if (all.size() == 0) return;
        int highest = all.get(all.size() - 1);
        if (highest >= first.length) {
            int room = Math.max(highest + 1, first.length * 2);
            first = new int[room];
            next = new int[room];
            up = new int[room];
        }
        if (all.size() > entities.length) {
            entities = new int[all.size() * 2];
            depths = new int[all.size() * 2];
        }
        Arrays.fill(first, 0, highest + 1, EntityTree.NONE);

        // From the last to the first, each put before those already there.
        int top = EntityTree.NONE;
        for (int i = all.size() - 1; i >= 0; i--) {
            int e = all.get(i);
            if (registry.hasComponent(e, CameraComponent.class)) continue;
            int parent = EntityTree.parentOf(registry, e);
            if (parent != EntityTree.NONE && registry.hasComponent(parent, CameraComponent.class)) parent = EntityTree.NONE;
            up[e] = parent;
            if (parent == EntityTree.NONE) {
                next[e] = top;
                top = e;
            } else {
                next[e] = first[parent];
                first[parent] = e;
            }
        }

        int depth = 0;
        for (int e = top; e != EntityTree.NONE; ) {
            entities[size] = e;
            depths[size++] = depth;
            if (first[e] != EntityTree.NONE) {
                e = first[e];
                depth++;
                continue;
            }
            while (e != EntityTree.NONE && next[e] == EntityTree.NONE) {
                e = up[e];
                depth--;
            }
            if (e != EntityTree.NONE) e = next[e];
        }
    }

    /** @return how many entities there are */
    public int size() { return size; }

    /** @return the entity at a place, from 0 */
    public int get(int place) { return entities[place]; }

    /** @return how many entities the one at a place is inside of */
    public int depth(int place) { return depths[place]; }
}
