package com.aengine.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.audio.AudioDevice;
import com.aengine.core.Engine;
import com.aengine.core.Input;
import com.aengine.core.RenderMode;
import com.aengine.ecs.EntityOrder;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentField;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.ecs.systems.AudioSystem;
import com.aengine.ecs.systems.PhysicsSystem;
import com.aengine.ecs.systems.ScriptSystem;
import com.aengine.editor.gui.EditorShell;
import com.aengine.editor.gui.HierarchyPanel;
import com.aengine.graphics.Camera;
import com.aengine.graphics.Renderer2D;
import com.aengine.graphics.Renderer3D;
import com.aengine.physics.PhysicsThread;
import com.aengine.utils.FPSTracker;
import com.aengine.utils.Logger;

import java.util.function.Consumer;

/**
 * The editor: an engine with the editor's interface, which mounts a game project, shows its
 * scene, and lets it be edited and played. This class makes the pieces and orders what each
 * frame does; what they do is in each of them.
 */
public final class Editor extends Engine implements EditorCommands.Host {

    private PlayMode playMode;

    /** What the scene is seen through while it is edited. */
    private EditorCamera view;

    // The editor's interface, drawn by Aegis (Phase 4): panels, menus, the viewport.
    private EditorShell shell;

    // Dedicated physics thread — 120 Hz fixed-timestep loop, fully decoupled from the render rate.
    // All ECS Transform writes from the physics side are guarded by physicsThread.getSyncLock().
    private PhysicsThread physicsThread;
    private ScriptSystem scriptSystem;

    // Audio System — 60 Hz update loop, fully decoupled from the render rate.
    private AudioSystem audioSystem;

    private ViewportPicking picking;
    /** The order sprites are drawn in. */
    private final EntityOrder drawOrder = new EntityOrder();
    /** Where the entity being drawn is in the world. */
    private final Matrix4f place = new Matrix4f();
    private UndoHistory history;
    private SceneFile scene;
    private EditorCommands commands;

    // Allocation-free temporary structural containers for 3D physical environment alignment
    private static final Vector3f GROUND_POSITION = new Vector3f(0.0f, EditorCommands.GROUND_Y, 0.0f); 
    private static final Vector3f GROUND_SIZE = new Vector3f(1024.0f, 1.0f, 1024.0f);
    private static final Vector4f GROUND_COLOR = new Vector4f(0.50f, 0.50f, 0.50f, 1.0f); // Light Gray Floor

    private final Workspace workspace;

    /** Creates the editor. The window, and the interface with it, open in {@link #run()}. */
    public Editor(Workspace workspace) {
        super("AEngine - ECS Fly-Camera Runtime");
        this.workspace = workspace;
    }

    @Override
    protected void onInit() {
        Logger.info(Logger.System.CORE, "Initializing core pipeline execution context...");

        workspace.open();

        AudioDevice.init();
        Renderer2D.init();
        Renderer3D.init();

        // Atmospheric sky blue background clear color registration (0.45f, 0.65f, 0.85f, 1.0f) 
        // Gray background for neutral visual (0.30f, 0.30f, 0.30f, 1.0f)
        setClearColor(0.30f, 0.30f, 0.30f, 1.0f);
        
        audioSystem = new AudioSystem();
        view = new EditorCamera();

        // Construct PhysicsSystem, wrap it in a dedicated background thread, and start it.
        PhysicsSystem physicsSystem = new PhysicsSystem();
        physicsThread = new PhysicsThread(registry, physicsSystem);
        physicsThread.init();
        physicsThread.setPaused(true); // <--- Editor starts frozen
        playMode = new PlayMode(registry, physicsThread, audioSystem);

        // The scene's undo history, applied under the physics thread's lock; then the
        // interface: panels registered, the screen built from the layouts in line, the theme
        // and the language applied. See EditorShell.
        history = new UndoHistory(physicsThread.getSyncLock());
        picking = new ViewportPicking(registry, physicsThread.getSyncLock(), recorder);
        scene = new SceneFile(registry, history);
        commands = new EditorCommands(registry, physicsThread.getSyncLock(), history, recorder, playMode, picking, scene, this);
        shell = new EditorShell(getWindow(), commands);
        shell.showScene(scene.name(), workspace.path());

        scriptSystem = new ScriptSystem();
        
        scene.open();
    }

    /** Records an edit to undo, if there is one, unless the scene is playing: Stop puts back what was before it. */
    private void record(UndoableEdit edit) {
        if (edit != null && !playMode.isPlaying()) history.record(edit);
    }

    private String nameOf(int entity) {
        NameComponent n = registry.getComponent(entity, NameComponent.class);
        return n == null ? "" : n.name;
    }

    @Override
    protected void onUpdate(float deltaTime) {
        FPSTracker.update(deltaTime);    // Optional: Enable FPS tracking for the editor stats panel. Comment it but DO NOT REMOVE
        // The viewport's size, as the interface last solved it: the scene renders at it.
        view.resize((int) shell.viewportWidth(), (int) shell.viewportHeight());

        // The wheel over the viewport changes the field of view — or, while an entity is held,
        // how far from the camera it is held.
        float scroll = shell.viewportWheel();
        if (scroll != 0.0f && picking.isDragging()) picking.wheel(scroll);
        else                                        view.wheel(scroll);

        // Cap deltaTime before any system update to prevent spiral-of-death if the main
        // thread falls behind (e.g., during asset loading or OS scheduling spikes).
        if (deltaTime > 0.25f) deltaTime = 0.25f;

        // Guard all registry access with the physics syncLock.
        synchronized (physicsThread.getSyncLock()) {
            
            if (playMode.isPlaying() && !playMode.isPaused()) {
                audioSystem.setListener(view.camera().getPosition());
                audioSystem.update(registry, deltaTime);
                scriptSystem.update(registry, deltaTime);
            }
        }

        // The camera moves in Play too, taking the keys only while the viewport has focus:
        // Space typed into a field must not also raise it.
        view.update(deltaTime, shell.viewportFocused());

        Input.update();
    }

    @Override
    protected void onRender() {
        // Acquire the physics sync lock for the duration of this render pass.
        synchronized (physicsThread.getSyncLock()) {

            Camera activeCamera = view.camera();

            // In 2D the last sprite drawn is on top; in 3D the nearest is.
            if (RenderMode.active() == RenderMode.MODE_3D) Renderer3D.beginScene(activeCamera);
            else                                           Renderer2D.beginScene(activeCamera);

            // --- RENDER PHYSICAL ENVIRONMENT (THE GROUND) ---
            if (RenderMode.active() == RenderMode.MODE_3D) {
                // Rotates the structural quad -90 degrees on the X-axis to lay it flat perpendicular to Y
                Renderer3D.drawPlane(GROUND_POSITION, new Vector3f(0.0f, 0.0f, 0.0f), GROUND_SIZE, GROUND_COLOR);
            }

            // --- RENDER ECS DYNAMIC ENTITIES SET ---
            // Meshes, in 3D: lit, with the entity's real position, rotation and scale.
            if (RenderMode.active() == RenderMode.MODE_3D) {
                var meshEntities = registry.getEntitiesWith(TransformComponent.class, MeshComponent.class);
                for (int i = 0; i < meshEntities.size(); i++) {
                    int entityID = meshEntities.get(i);
                    var mesh = registry.getComponent(entityID, MeshComponent.class);
                    Renderer3D.drawMesh(mesh.mesh, EntityTree.world(registry, entityID, place), mesh.color);
                }

                // The selected entity, outlined.
                int selected = EditorState.getSelectedEntity();
                MeshComponent selectedMesh = selected == -1 ? null : registry.getComponent(selected, MeshComponent.class);
                if (selectedMesh != null && registry.hasComponent(selected, TransformComponent.class)) {
                    Renderer3D.drawOutline(selectedMesh.mesh, EntityTree.world(registry, selected, place), SELECTION_COLOR, SELECTION_WIDTH);
                }
            }

            // Sprites, in both modes: flat quads, in the Hierarchy's order, which the file keeps: of
            // two at one depth, the later is over the other.
            drawOrder.update(registry);
            for (int i = 0; i < drawOrder.size(); i++) {
                int entityID = drawOrder.get(i);
                var sprite = registry.getComponent(entityID, SpriteComponent.class);
                if (sprite == null || !registry.hasComponent(entityID, TransformComponent.class)) continue;
                Renderer2D.drawEntityQuad(EntityTree.world(registry, entityID, place), sprite);
            }

            Renderer2D.endScene();   // ends either kind of scene

        } // release physicsThread.getSyncLock()
    }

    @Override
    protected void onCleanup() {
        Logger.info(Logger.System.CORE, "Terminating active workspace runtime contexts. Executing hardware cleanup...");
        // Stop the physics thread first to prevent it from accessing the registry
        // after the renderers and VFS have been torn down.
        if (physicsThread != null) physicsThread.cleanup();
        Renderer3D.cleanup();
        Renderer2D.cleanup();
        AudioDevice.cleanup();

        if (shell != null) shell.cleanup();
    }

    @Override
    protected void onCloseRequested() { commands.quit(); }

    @Override
    protected void onDrawInterface(int sceneTexture) {
        // The interface, drawn by Aegis, with the scene in its viewport; the scene renders at
        // the viewport's size from the next frame, in pixels: the viewport is measured in
        // interface units, which on a screen scaled above 100 % are larger than a pixel.
        synchronized (physicsThread.getSyncLock()) {
            shell.hierarchy().show(registry, EditorState.getSelectedEntity());
        }
        int selected = EditorState.getSelectedEntity();
        shell.showStatus(FPSTracker.getCurrentFPS(), shell.hierarchy().count(), selected == -1 ? null : nameOf(selected));
        showInspector();
        shell.frame(getWindow().getWidth(), getWindow().getHeight(), sceneTexture);
        applyInspector();
        applyHierarchy();
        setSceneSize(Math.round(shell.viewportWidth()  * shell.pixelScale()),
                     Math.round(shell.viewportHeight() * shell.pixelScale()));

        shell.runActions();

        // A press on the scene selects what is under it, and holds it until the button is let go.
        if (shell.viewportPressed()) picking.press(camera(), shell.pressNdcX(), shell.pressNdcY());
        if (picking.isDragging()) {
            if (Input.isMouseButtonPressed(0)) picking.drag(camera(), shell.pointerNdcX(), shell.pointerNdcY());
            else                               picking.release();   // the button was let go
        }
    }

    // =========================================================================
    // Hierarchy — what the user did in the dock
    // =========================================================================

    private void applyHierarchy() {
        HierarchyPanel hierarchy = shell.hierarchy();
        if (hierarchy.chosen() != HierarchyPanel.NONE) {
            picking.release();
            EditorState.select(hierarchy.chosen());
        }
        synchronized (physicsThread.getSyncLock()) {
            if (hierarchy.renamed() != HierarchyPanel.NONE) {
                record(ComponentEdit.set(registry, hierarchy.renamed(), NameComponent.class, NAME, hierarchy.newName()));
            }
            if (hierarchy.moved() != HierarchyPanel.NONE) {
                record(ParentEdit.put(registry, hierarchy.moved(), hierarchy.movedInto()));
            }
        }
    }

    /** The field an entity's name is. */
    private static final ComponentField NAME = ComponentRegistry.engine().fields(NameComponent.class).getFirst();

    // =========================================================================
    // Inspector — the selected entity's fields, shown and edited
    // =========================================================================

    /** Hands the inspector the selected entity, if any. */
    private void showInspector() {
        synchronized (physicsThread.getSyncLock()) {
            shell.inspector().show(registry, EditorState.getSelectedEntity(), playMode.isPlaying());
        }
    }

    /** Applies what the user changed in the inspector this frame, as edits Undo takes back. */
    private void applyInspector() {
        synchronized (physicsThread.getSyncLock()) {
            shell.inspector().apply(registry, recorder);
        }
    }

    private final Consumer<UndoableEdit> recorder = this::record;

    // =========================================================================
    // Drawing the selection
    // =========================================================================

    /** The selection outline's colour and how far it reaches past the mesh, in world units. */
    private static final Vector4f SELECTION_COLOR = new Vector4f(1.0f, 0.6f, 0.1f, 1.0f);
    private static final float SELECTION_WIDTH = 0.04f;

    // =========================================================================
    // Helpers
    // =========================================================================

    @Override public Camera camera() { return view.camera(); }
    @Override public void askToQuit() { shell.askToQuit(); }
    @Override public void renameEntity(int entity) { shell.renameEntity(entity); }

    /** @return whether the editor closed to open again */
    public boolean isReopening() { return commands.isReopening(); }
}
