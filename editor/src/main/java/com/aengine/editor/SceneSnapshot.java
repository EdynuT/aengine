package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.utils.Logger;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The scene as it was when Play was pressed, to put back when it stops. Each entity comes back
 * under the number it had, so the undo history, which names entities by number, still holds.
 *
 * <p>Taking and restoring both need the scene's lock held: physics must not run through them.</p>
 */
public final class SceneSnapshot {

    /** An entity: what the component registry writes of it, and the components it does not know, as they are. */
    private record Taken(int entity, JsonObject components, List<Object> others) {}

    private final Object lock;
    private final List<Taken> entities = new ArrayList<>();
    /** The editor's own: alive when it was taken, and not part of the scene. */
    private final Set<Integer> leftAlone = new HashSet<>();

    private SceneSnapshot(Object lock) { this.lock = lock; }

    /**
     * Takes every entity but the editor's camera.
     *
     * @param lock the scene's lock, held by the caller
     */
    public static SceneSnapshot take(Registry registry, Object lock) {
        SceneSnapshot snapshot = new SceneSnapshot(lock);
        snapshot.requireLock();
        ComponentRegistry known = ComponentRegistry.engine();
        Registry.FastEntityView all = new Registry.FastEntityView();
        registry.entities(all);
        for (int i = 0; i < all.size(); i++) {
            int entity = all.get(i);
            if (registry.hasComponent(entity, CameraComponent.class)) {
                snapshot.leftAlone.add(entity);
                continue;
            }
            List<Object> others = new ArrayList<>();
            registry.componentsOf(entity, others);
            others.removeIf(component -> known.isRegistered(component.getClass()));
            snapshot.entities.add(new Taken(entity, known.write(registry, entity), others));
        }
        return snapshot;
    }

    /**
     * Puts the scene back: what was made since is destroyed, and what was taken is as it was,
     * inside what it was inside. The snapshot can be restored again.
     */
    public void restore(Registry registry) {
        requireLock();
        Registry.FastEntityView all = new Registry.FastEntityView();
        registry.entities(all);
        for (int i = 0; i < all.size(); i++) {
            if (!leftAlone.contains(all.get(i))) registry.destroyEntity(all.get(i));
        }
        for (Taken taken : entities) {
            if (!registry.restoreEntity(taken.entity)) {
                throw new IllegalStateException("Entity " + taken.entity + " cannot be brought back: its ID is in use");
            }
            ComponentRegistry.engine().read(registry, taken.entity, taken.components,
                problem -> Logger.warn(Logger.System.CORE, "Entity %d, put back: %s", taken.entity, problem));
            for (Object component : taken.others) registry.addComponent(taken.entity, component);
        }
    }

    private void requireLock() {
        if (!Thread.holdsLock(lock)) throw new IllegalStateException("The scene's lock is not held");
    }
}
