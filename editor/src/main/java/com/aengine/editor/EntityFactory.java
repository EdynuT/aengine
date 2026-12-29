package com.aengine.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.Projection;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.components.UnknownComponents;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.graphics.Camera;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convenience factory for runtime entity creation inside the editor.
 *
 * <p>Every entity gets a {@link TransformComponent} (1×1×1 default scale) and something to
 * draw it — a {@link SpriteComponent} for a quad, a {@link MeshComponent} for a cube — with a
 * distinguishable solid colour so it is immediately visible without a texture. The caller is responsible for holding the physics
 * sync-lock before invoking these methods if the physics thread is running.</p>
 */
public final class EntityFactory {

    /** Default colour for Quad entities — warm red. */
    private static final Vector4f COLOR_QUAD = new Vector4f(0.85f, 0.30f, 0.25f, 1.0f);

    /** Default colour for Cube entities — sky blue. */
    private static final Vector4f COLOR_CUBE = new Vector4f(0.25f, 0.50f, 0.90f, 1.0f);

    private EntityFactory() {}

    // =========================================================================
    // 2D — flat quad at (x, y)
    // =========================================================================

    /**
     * Creates a coloured 1×1 quad at {@code (x, y, 0)} — intended for 2D mode.
     * It gets a transform, a sprite and the name ({@link NameComponent}) {@code "Quad #<id + 1>"}.
     *
     * @param registry the world to create it in
     * @param x        world X
     * @param y        world Y
     * @return the new entity ID
     */
    public static int createQuad(Registry registry, float x, float y) {
        int id = registry.createEntity();

        TransformComponent t = new TransformComponent(new Vector3f(x, y, 0.0f));
        t.scale.set(1.0f, 1.0f, 1.0f);
        registry.addComponent(id, t);

        SpriteComponent s = new SpriteComponent(new Vector4f(COLOR_QUAD));
        registry.addComponent(id, s);

        registry.addComponent(id, new NameComponent(numbered("Quad", id)));
        return id;
    }

    // =========================================================================
    // 3D — cube at (x, y, z)
    // =========================================================================

    /**
     * Creates a coloured, lit 1×1×1 cube at {@code (x, y, z)}: a transform and a
     * {@link MeshComponent} naming the built-in cube, and the name ({@link NameComponent})
     * {@code "Cube #<id + 1>"}. Only the 3D renderer draws meshes, so in 2D it is not seen.
     *
     * @param registry the world to create it in
     * @param x        world X
     * @param y        world Y
     * @param z        world Z
     * @return the new entity ID
     */
    public static int createCube(Registry registry, float x, float y, float z) {
        int id = registry.createEntity();

        TransformComponent t = new TransformComponent(new Vector3f(x, y, z));
        t.scale.set(1.0f, 1.0f, 1.0f);
        registry.addComponent(id, t);

        registry.addComponent(id, new MeshComponent(MeshComponent.CUBE, COLOR_CUBE));

        registry.addComponent(id, new NameComponent(numbered("Cube", id)));
        return id;
    }

    /** What a new scene has: solid ground, and a camera of the game that sees it. */
    public static void createNewScene(Registry registry, boolean flat) {
        registry.setGroundSolid(true);
        Camera view = Camera.perspective(60, 1, 0.1f, 100);
        if (flat) view.setOrthographic(10, 1, -1, 1);
        else      view.setPosition(0, 1, 8);
        createCamera(registry, view);
    }

    /** Names count from 1, and entities from 0. */
    private static String numbered(String what, int entity) { return what + " #" + (entity + 1); }

    /**
     * A camera of the game where a view is, looking where it looks. An orthographic view gives an
     * orthographic camera, at Z 0 as the sprites are.
     */
    public static int createCamera(Registry registry, Camera view) {
        Vector3f eye = view.getPosition();
        boolean flat = view.isOrthographic();
        int id = registry.createEntity();
        TransformComponent t = new TransformComponent(new Vector3f(eye.x, eye.y, flat ? 0 : eye.z));
        CameraComponent camera = new CameraComponent();
        if (flat) camera.projection = Projection.ORTHOGRAPHIC;
        else EntityTree.takeApart(new Matrix4f(view.getView()).invert().setTranslation(t.position), t);
        t.scale.set(1);
        registry.addComponent(id, t);
        registry.addComponent(id, camera);
        registry.addComponent(id, new NameComponent(numbered("Camera", id)));
        return id;
    }

    // =========================================================================
    // Empty, and copied
    // =========================================================================

    /** An entity with a transform and a name and nothing else: to hold others, or to add to. */
    public static int createEmpty(Registry registry, float x, float y, float z) {
        int id = registry.createEntity();
        registry.addComponent(id, new TransformComponent(new Vector3f(x, y, z)));
        registry.addComponent(id, new NameComponent(numbered("Entity", id)));
        return id;
    }

    /**
     * Copies an entity and all that is inside it, in the same place, beside it. The copy is
     * written and read as a scene file is, so the two share no texture handle, sound or script
     * state; a component the registry does not know is not copied.
     *
     * @return the copy
     */
    public static int duplicate(Registry registry, int entity) {
        int parent = EntityTree.parentOf(registry, entity);
        NameComponent original = registry.getComponent(entity, NameComponent.class);
        String name = original == null ? null : nextName(registry, original.name, parent);
        int copy = copy(registry, entity, parent);
        if (name != null) registry.getComponent(copy, NameComponent.class).name = name;
        return copy;
    }

    private static int copy(Registry registry, int entity, int parent) {
        Registry.FastEntityView inside = new Registry.FastEntityView();
        EntityTree.childrenOf(registry, entity, inside);
        int copy = registry.createEntity();
        EntityTree.put(registry, copy, parent);   // before it has a transform, so that is copied as it is
        ComponentRegistry.engine().read(registry, copy, ComponentRegistry.engine().write(registry, entity),
            problem -> { });   // told when the scene was read
        UnknownComponents unknown = registry.getComponent(entity, UnknownComponents.class);
        if (unknown != null && unknown.entry.size() > 0) {
            UnknownComponents copied = registry.getComponent(copy, UnknownComponents.class);
            if (copied == null) registry.addComponent(copy, copied = new UnknownComponents());
            for (var e : unknown.entry.entrySet()) copied.entry.add(e.getKey(), e.getValue().deepCopy());
        }
        for (int i = 0; i < inside.size(); i++) copy(registry, inside.get(i), copy);
        return copy;
    }

    private static final Pattern NUMBERED = Pattern.compile("(.*) \\((\\d{1,8})\\)");

    /** "Wheel" gives "Wheel (2)", and that "Wheel (3)": the first that nothing beside it is called. */
    private static String nextName(Registry registry, String name, int parent) {
        Matcher numbered = NUMBERED.matcher(name);
        String base = numbered.matches() ? numbered.group(1) : name;
        int number = numbered.matches() ? Integer.parseInt(numbered.group(2)) : 1;
        Set<String> taken = new HashSet<>();
        Registry.FastEntityView all = new Registry.FastEntityView();
        registry.entities(all);
        for (int i = 0; i < all.size(); i++) {
            NameComponent n = registry.getComponent(all.get(i), NameComponent.class);
            if (n != null && EntityTree.parentOf(registry, all.get(i)) == parent) taken.add(n.name);
        }
        String next;
        do next = base + " (" + ++number + ")"; while (taken.contains(next));
        return next;
    }
}
