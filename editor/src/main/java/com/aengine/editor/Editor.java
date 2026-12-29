package com.aengine.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.aengine.aegis.Aegis;
import com.aengine.audio.AudioDevice;
import com.aengine.core.Engine;
import com.aengine.core.Input;
import com.aengine.core.Keys;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.serialization.ComponentField;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.ecs.systems.AudioSystem;
import com.aengine.ecs.systems.PhysicsSystem;
import com.aengine.ecs.systems.ScriptSystem;
import com.aengine.editor.gui.EditorShell;
import com.aengine.editor.gui.GamePanel;
import com.aengine.editor.gui.HierarchyPanel;
import com.aengine.editor.gui.ShellFiles;
import com.aengine.editor.handles.ColliderMarks;
import com.aengine.editor.handles.Handles;
import com.aengine.editor.handles.SceneMarks;
import com.aengine.editor.handles.Snapping;
import com.aengine.editor.handles.Tool;
import com.aengine.graphics.Camera;
import com.aengine.graphics.FrameBufferAPI;
import com.aengine.graphics.RenderContext;
import com.aengine.graphics.Renderer2D;
import com.aengine.graphics.Renderer3D;
import com.aengine.graphics.SceneRenderer;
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

    /** Behind the scene and the game. */
    private static final Vector4f BACKGROUND = new Vector4f(0.30f, 0.30f, 0.30f, 1.0f);

    /** What the Game tab shows, made once it is first seen, and the camera it is drawn through. */
    private FrameBufferAPI gameImage;
    private final Camera gameCamera = Camera.perspective(60.0f, 1.0f, 0.1f, 1000.0f);

    private ViewportPicking picking;
    private Handles handles;
    private final Snapping snapping = new Snapping();
    private final SceneMarks marks = new SceneMarks(registry);
    private SceneRenderer sceneRenderer;
    private final Grid grid = new Grid();
    private final ColliderMarks colliders = new ColliderMarks(registry);
    /** Where the selected entity is in the world. */
    private final Matrix4f place = new Matrix4f();
    private UndoHistory history;
    private SceneFile scene;
    private ViewFile viewFile;
    private EditorCommands commands;

    private final Workspace workspace;

    /**
     * Creates the editor. The window, and the interface with it, open in {@link #run()}.
     *
     * @param workspace the project
     */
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
        setClearColor(BACKGROUND.x, BACKGROUND.y, BACKGROUND.z, BACKGROUND.w);
        
        audioSystem = new AudioSystem();
        view = new EditorCamera(workspace.isFlat());
        sceneRenderer = new SceneRenderer();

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
        picking = new ViewportPicking(registry, physicsThread.getSyncLock(), recorder, snapping, marks);
        handles = new Handles(registry, physicsThread.getSyncLock(), recorder, snapping);
        ShellFiles.readSnapping(snapping);
        marks.setBeamsShown(ShellFiles.readBeams());
        scene = new SceneFile(registry, history, workspace.isFlat());
        viewFile = new ViewFile(workspace.path(), scene.name());
        viewFile.restore(view);
        commands = new EditorCommands(registry, physicsThread.getSyncLock(), history, recorder, playMode, picking, handles, snapping, marks, scene, this);
        shell = new EditorShell(getWindow(), commands);
        shell.showScene(scene.name(), workspace.path());
        shell.setSceneOverlay((aegis, x, y, width, height) -> {
            synchronized (physicsThread.getSyncLock()) {
                colliders.draw(commands.areCollidersShown(), view.camera(), aegis, x, y, width, height);
                marks.setAspect(shell.game().width() / shell.game().height());
                marks.draw(view.camera(), aegis, x, y, width, height);
                handles.draw(view.camera(), aegis, x, y, width, height);
            }
            if (playMode.isPlaying()) framePlaying(aegis, x, y, width, height);
        });
        shell.game().setOverlay((aegis, x, y, width, height) -> {
            if (playMode.isPlaying()) framePlaying(aegis, x, y, width, height);
        });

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
        view.resize((int) shell.viewportWidth() / shell.unitsPerMouse(), (int) shell.viewportHeight() / shell.unitsPerMouse());

        // The wheel over the viewport zooms — or, while an entity is held in 3D, changes how far
        // from the camera it is held.
        float scroll = shell.viewportWheel();
        if (picking.isDragging() && !view.isFlat()) picking.wheel(scroll);
        else                                        view.wheel(scroll, shell.pointerNdcX(), shell.pointerNdcY());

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

    /** The game, as its own camera sees it, while its tab is in sight. */
    @Override
    protected void onRenderImages() {
        GamePanel game = shell.game();
        synchronized (physicsThread.getSyncLock()) {
            int entity = CameraComponent.inUse(registry);
            game.showCamera(entity != EntityTree.NONE);
            int width  = Math.round(game.width()  * shell.pixelScale());
            int height = Math.round(game.height() * shell.pixelScale());
            if (entity == EntityTree.NONE || !game.isShown() || width < 1 || height < 1) return;

            if (gameImage == null) gameImage = RenderContext.createFrameBuffer(width, height);
            else if (gameImage.getWidth() != width || gameImage.getHeight() != height) gameImage.resize(width, height);
            registry.getComponent(entity, CameraComponent.class).aim(gameCamera, EntityTree.world(registry, entity, place), (float) width / height);

            RenderContext.device().beginPass(gameImage, BACKGROUND);
            sceneRenderer.begin(gameCamera);
            sceneRenderer.entities(registry);
            sceneRenderer.end();
            RenderContext.device().endPass();
        }
        game.setImage(gameImage.getTextureID());
    }

    @Override
    protected void onRender() {
        if (!shell.viewportShown()) return;   // behind another tab
        // Acquire the physics sync lock for the duration of this render pass.
        synchronized (physicsThread.getSyncLock()) {

            Camera camera = view.camera();
            sceneRenderer.begin(camera);
            if (camera.isOrthographic()) drawGrid(camera);
            outlineSelection();   // before the entities: flat, sprites go over it as over its mesh
            sceneRenderer.entities(registry);
            if (!camera.isOrthographic()) drawGrid(camera);
            sceneRenderer.end();

        } // release physicsThread.getSyncLock()
    }

    /** A frame around the scene while it plays, when what is edited would not last. */
    private static void framePlaying(Aegis aegis, float x, float y, float width, float height) {
        float w = 3.0f, in = w / 2, right = x + width, bottom = y + height;
        Vector4f c = SELECTION_COLOR;
        aegis.addLine(x, y + in, right, y + in, w, c.x, c.y, c.z, c.w);
        aegis.addLine(x, bottom - in, right, bottom - in, w, c.x, c.y, c.z, c.w);
        aegis.addLine(x + in, y, x + in, bottom, w, c.x, c.y, c.z, c.w);
        aegis.addLine(right - in, y, right - in, bottom, w, c.x, c.y, c.z, c.w);
    }

    private void drawGrid(Camera camera) {
        if (commands.isGridShown()) grid.draw(camera, Math.round(shell.viewportHeight() * shell.pixelScale()));
    }

    @Override
    protected void onCleanup() {
        Logger.info(Logger.System.CORE, "Terminating active workspace runtime contexts. Executing hardware cleanup...");
        if (viewFile != null) viewFile.save(view);
        // Stop the physics thread first to prevent it from accessing the registry
        // after the renderers and VFS have been torn down.
        if (physicsThread != null) physicsThread.cleanup();
        if (gameImage != null) gameImage.cleanup();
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

        pointAtScene();
    }

    /**
     * A press on the scene takes the handle under it, or else selects what is there, and holds it
     * until the button is let go. A window that loses the focus lets go of its buttons too.
     */
    private void pointAtScene() {
        Camera camera = camera();
        snapping.reverse(Input.isKeyPressed(Keys.CTRL_L) || Input.isKeyPressed(Keys.CTRL_R));
        if (shell.viewportPressed() && !handles.press(camera, shell.pressNdcX(), shell.pressNdcY())) {
            picking.press(camera, shell.pressNdcX(), shell.pressNdcY(), handles.tool() == Tool.MOVE);
        }
        if (!Input.isMouseButtonPressed(0) || !shell.viewportShown()) commands.letGo();
        picking.drag(camera, shell.pointerNdcX(), shell.pointerNdcY());
        handles.drag(camera, shell.pointerNdcX(), shell.pointerNdcY());
        boolean over = shell.viewportHovered() && !picking.isDragging() && !view.isLookingAround();
        synchronized (physicsThread.getSyncLock()) {
            handles.hover(camera, over ? shell.pointerNdcX() : Float.NaN, shell.pointerNdcY());
        }
    }

    // =========================================================================
    // Hierarchy — what the user did in the dock
    // =========================================================================

    private void applyHierarchy() {
        HierarchyPanel hierarchy = shell.hierarchy();
        if (hierarchy.chosen() != HierarchyPanel.NONE) {
            commands.letGo();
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
            if (EditorState.hasSelection()) colliders.fit(EditorState.getSelectedEntity());   // the size it shows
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

    /** Outlines the selected entity's mesh. The mesh covers all of it but its edge. */
    private void outlineSelection() {
        int selected = EditorState.getSelectedEntity();
        MeshComponent mesh = selected == -1 ? null : registry.getComponent(selected, MeshComponent.class);
        if (mesh == null || !registry.hasComponent(selected, TransformComponent.class)) return;
        Renderer3D.drawOutline(mesh.mesh, EntityTree.world(registry, selected, place), SELECTION_COLOR, SELECTION_WIDTH);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    @Override public Camera camera() { return view.camera(); }
    @Override public void frame(Vector3f centre, float radius) { view.frame(centre, radius); }
    @Override public void keepBeams(boolean shown) { ShellFiles.saveBeams(shown); }
    @Override public void keepSnapping(boolean on) { ShellFiles.saveSnapping(on); }
    @Override public boolean isLookingAround() { return view.isLookingAround(); }
    @Override public void askToQuit() { shell.askToQuit(); }
    @Override public void renameEntity(int entity) { shell.renameEntity(entity); }

    /** @return whether the editor closed to open again */
    public boolean isReopening() { return commands.isReopening(); }
}
