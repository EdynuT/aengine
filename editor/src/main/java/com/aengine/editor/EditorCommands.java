package com.aengine.editor;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.graphics.Camera;
import com.aengine.utils.Logger;
import org.joml.Vector3f;

import java.util.function.Consumer;

/** What the editor's actions do, whichever menu, button or shortcut asks: see {@link EditorActions}. */
public final class EditorCommands implements EditorActions.Commands {

    /** What the commands need of the editor's window and interface. */
    public interface Host {
        /** @return the camera the scene is seen through; null if there is none */
        Camera camera();

        /** @return whether the scene is seen flat, as a 2D game is */
        boolean isFlat();

        /** Shows the scene flat, or in 3D. */
        void setFlat(boolean flat);
        /** Closes the editor. */
        void stop();
        /** Asks whether to save before closing. */
        void askToQuit();
        /** Lets the user write an entity's name in the Hierarchy. */
        void renameEntity(int entity);
    }

    /** How high the grid is, in 3D: what is created stands on it. */
    public static final float GROUND_Y = Registry.GROUND_Y;

    private final Registry registry;
    private final Object lock;
    private final UndoHistory history;
    private final Consumer<UndoableEdit> recorder;
    private final PlayMode playMode;
    private final ViewportPicking picking;
    private final SceneFile scene;
    private final Host host;

    /**
     * @param registry where the scene's entities are
     * @param lock     held while they are changed: the physics writes to them too
     * @param history  what Undo and Redo go through
     * @param recorder takes each edit made here, to be undone
     * @param playMode what plays the scene
     * @param picking  what holds an entity by the pointer: let go before the selection changes
     * @param scene    the scene's file
     * @param host     the editor's window and interface
     */
    public EditorCommands(Registry registry, Object lock, UndoHistory history, Consumer<UndoableEdit> recorder,
                          PlayMode playMode, ViewportPicking picking, SceneFile scene, Host host) {
        this.registry = registry;
        this.lock = lock;
        this.history = history;
        this.recorder = recorder;
        this.playMode = playMode;
        this.picking = picking;
        this.scene = scene;
        this.host = host;
    }

    /** @return whether the editor closed to open again */
    public boolean isReopening() { return reopen; }

    @Override
    public void play() {
        picking.release();
        playMode.play();
    }

    @Override public void stopPlaying() { playMode.stop(); }

    @Override public void rename() { host.renameEntity(EditorState.getSelectedEntity()); }

    /** Whether the editor opens again once it has closed. */
    private boolean reopen;

    /** How far ahead of the camera, along the grid, Create puts a new entity. */
    private static final float CREATE_DISTANCE = 5.0f;

    /**
     * Closes the editor, to be opened again. A scene that was to be saved and
     * could not keeps it open: closing would lose the work.
     */
    @Override
    public void restart() {
        if (isPlaying()) stopPlaying();   // the scene as edited, not as it plays
        if (!scene.save()) return;
        reopen = true;
        host.stop();
    }

    @Override public void save()            { scene.save(); }
    @Override
    public void saveAndQuit() {
        if (isPlaying()) stopPlaying();   // the scene as edited, not as it plays
        if (scene.save()) host.stop();                        // could not be saved: the editor stays open
    }
    @Override
    public void quit() {
        if (scene.isSaved()) host.stop();   // nothing to lose
        else host.askToQuit();
    }
    @Override public void quitNow()         { host.stop(); }
    @Override public void undo()            { history.undo(); }
    @Override public void redo()            { history.redo(); }
    @Override public boolean canUndo()      { return history.canUndo(); }
    @Override public boolean canRedo()      { return history.canRedo(); }
    @Override public boolean hasSelection() { return EditorState.hasSelection(); }
    @Override public void clearSelection()  { picking.release(); EditorState.deselect(); }
    @Override public void createCube()      { create(Kind.CUBE); }
    @Override public void createQuad()      { create(Kind.QUAD); }
    @Override public void createEmpty()     { create(Kind.EMPTY); }
    @Override public boolean isFlat()       { return host.isFlat(); }
    @Override public boolean isGridShown()  { return gridShown; }
    @Override public void toggleGrid()      { gridShown = !gridShown; }
    @Override public boolean areCollidersShown() { return collidersShown; }
    @Override public void toggleColliders()      { collidersShown = !collidersShown; }
    @Override public boolean isPlaying()    { return playMode.isPlaying(); }
    @Override public boolean isPaused()     { return playMode.isPaused(); }

    @Override public void togglePause()     { playMode.togglePause(); }

    @Override public boolean isGroundSolid() { return registry.isGroundSolid(); }

    @Override
    public void toggleSolidGround() {
        boolean solid = !registry.isGroundSolid();
        synchronized (lock) { registry.setGroundSolid(solid); }
        recorder.accept(new UndoableEdit() {
            @Override public String name() { return solid ? "Make the ground solid" : "Take the ground away"; }
            @Override public void undo()   { registry.setGroundSolid(!solid); }
            @Override public void redo()   { registry.setGroundSolid(solid); }
        });
    }

    /** Whether the editor draws its grid. */
    private boolean gridShown = true;
    /** Whether every collider is drawn, and not only the selected entity's. */
    private boolean collidersShown;

    @Override
    public void toggleFlat() {
        picking.release();   // what it is held by is not in the other view
        host.setFlat(!host.isFlat());
    }

    /** What {@link #create} makes. */
    private enum Kind { CUBE, QUAD, EMPTY }

    /**
     * Creates an entity and selects it. In 3D it is put on the
     * grid, {@link #CREATE_DISTANCE} ahead of where the camera looks, snapped to whole units
     * so that entities line up; in the flat view, in its middle.
     */
    private void create(Kind kind) {
        Camera camera = host.camera();
        if (camera == null) return;
        Vector3f eye = camera.getPosition();
        float x = eye.x, y = eye.y, z = 0;
        if (!camera.isOrthographic()) {
            double yaw = Math.toRadians(camera.getYaw());
            x = Math.round(eye.x + (float) Math.cos(yaw) * CREATE_DISTANCE);
            z = Math.round(eye.z + (float) Math.sin(yaw) * CREATE_DISTANCE);
            // A 1-unit entity's centre sits half a unit above the grid.
            y = GROUND_Y + 0.5f;
        }
        int created;
        synchronized (lock) {
            created = switch (kind) {
                case CUBE  -> EntityFactory.createCube(registry, x, y, z);
                case QUAD  -> EntityFactory.createQuad(registry, x, y);
                case EMPTY -> EntityFactory.createEmpty(registry, x, y, z);
            };
            registry.getComponent(created, TransformComponent.class).position.z = z;
        }
        selectNew(created);
    }

    private void selectNew(int created) {
        picking.release();
        EditorState.select(created);
        EntityLifeEdit edit = EntityLifeEdit.created(registry, created);
        recorder.accept(edit);
        Logger.info(Logger.System.CORE, "%s", edit.name());
    }

    /** Creates a camera of the game that sees what the editor's view sees, and selects it. */
    @Override
    public void createCamera() {
        Camera camera = host.camera();
        if (camera == null) return;
        int created;
        synchronized (lock) { created = EntityFactory.createCamera(registry, camera); }
        selectNew(created);
    }

    /** Creates an empty entity inside the selected one, where that one is, and selects it. */
    @Override
    public void createChild() {
        int parent = EditorState.getSelectedEntity(), created;
        synchronized (lock) {
            created = EntityFactory.createEmpty(registry, 0, 0, 0);
            if (!EntityTree.put(registry, created, parent)) {
                registry.destroyEntity(created);
                Logger.warn(Logger.System.CORE, "Entities nest %d deep at most", EntityTree.DEEPEST);
                return;
            }
            TransformComponent t = registry.getComponent(created, TransformComponent.class);
            t.position.zero();
            t.rotation.zero();
            t.scale.set(1);
        }
        selectNew(created);
    }

    /** Copies the selected entity and what is inside it, and selects the copy. */
    @Override
    public void duplicate() {
        int copy;
        synchronized (lock) {
            copy = EntityFactory.duplicate(registry, EditorState.getSelectedEntity());
        }
        selectNew(copy);
    }

    /** Takes the selected entity out of the one it is in, to beside it; it stays where it stands. */
    @Override
    public void takeOut() {
        picking.release();
        int selected = EditorState.getSelectedEntity();
        ParentEdit edit;
        synchronized (lock) {
            edit = ParentEdit.put(registry, selected, EntityTree.parentOf(registry, EntityTree.parentOf(registry, selected)));
        }
        recorder.accept(edit);
    }

    @Override public boolean isSelectionInside() {
        return EditorState.hasSelection() && EntityTree.parentOf(registry, EditorState.getSelectedEntity()) != EntityTree.NONE;
    }

    /** Deletes the selected entity; undo puts it back. */
    @Override
    public void delete() {
        int selected = EditorState.getSelectedEntity();
        picking.drop();   // what was held is gone
        EntityLifeEdit edit;
        synchronized (lock) {
            edit = EntityLifeEdit.delete(registry, selected);
        }
        recorder.accept(edit);
        Logger.info(Logger.System.CORE, "%s", edit.name());
    }
}
