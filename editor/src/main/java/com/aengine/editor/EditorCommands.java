package com.aengine.editor;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.handles.Handles;
import com.aengine.editor.handles.SceneMarks;
import com.aengine.editor.handles.Snapping;
import com.aengine.editor.handles.Tool;
import com.aengine.graphics.Camera;
import com.aengine.utils.Logger;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.function.Consumer;

/** What the editor's actions do, whichever menu, button or shortcut asks: see {@link EditorActions}. */
public final class EditorCommands implements EditorActions.Commands {

    /** What the commands need of the editor's window and interface. */
    public interface Host {
        /** @return the camera the scene is seen through; null if there is none */
        Camera camera();
        /** Closes the editor. */
        void stop();
        /** Asks whether to save before closing. */
        void askToQuit();
        /** @return whether the right button is held to look around */
        boolean isLookingAround();
        /** Goes to where something is seen whole. */
        void frame(Vector3f centre, float radius);
        /** Keeps, for the next start, whether drags go by steps. */
        void keepSnapping(boolean on);
        /** Keeps, for the next start, whether what the cameras see is drawn. */
        void keepBeams(boolean shown);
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
    private final Handles handles;
    private final Snapping snapping;
    private final SceneMarks marks;
    private final SceneFile scene;
    private final Host host;

    /**
     * @param registry where the scene's entities are
     * @param lock     held while they are changed: the physics writes to them too
     * @param history  what Undo and Redo go through
     * @param recorder takes each edit made here, to be undone
     * @param playMode what plays the scene
     * @param picking  what holds an entity by the pointer: let go before the selection changes
     * @param handles  the same, by a handle
     * @param snapping the steps both go by
     * @param marks    the icons and beams over the scene
     * @param scene    the scene's file
     * @param host     the editor's window and interface
     */
    public EditorCommands(Registry registry, Object lock, UndoHistory history, Consumer<UndoableEdit> recorder,
                          PlayMode playMode, ViewportPicking picking, Handles handles, Snapping snapping, SceneMarks marks, SceneFile scene, Host host) {
        this.registry = registry;
        this.lock = lock;
        this.history = history;
        this.recorder = recorder;
        this.playMode = playMode;
        this.picking = picking;
        this.handles = handles;
        this.snapping = snapping;
        this.marks = marks;
        this.scene = scene;
        this.host = host;
    }

    /** @return whether the editor closed to open again */
    public boolean isReopening() { return reopen; }

    /** Lets go of what the pointer holds, before the scene or the selection changes under it. */
    public void letGo() {
        picking.release();
        handles.release();
    }

    private void drop() {
        picking.drop();
        handles.drop();
    }

    @Override public boolean isHolding() { return picking.isDragging() || handles.isDragging(); }

    @Override
    public void giveUpHolding() {
        picking.cancel();
        handles.cancel();
    }

    @Override public Tool tool() { return handles.tool(); }

    @Override
    public void useTool(Tool tool) {
        letGo();
        handles.setTool(tool);
    }

    @Override public boolean areBeamsShown() { return marks.areBeamsShown(); }

    @Override
    public void toggleBeams() {
        marks.setBeamsShown(!marks.areBeamsShown());
        host.keepBeams(marks.areBeamsShown());
    }

    @Override public boolean isSnapping() { return snapping.isOn(); }

    @Override
    public void toggleSnapping() {
        snapping.setOn(!snapping.isOn());
        host.keepSnapping(snapping.isOn());
    }

    @Override public boolean areAxesLocal()    { return handles.areAxesLocal(); }
    @Override public void toggleLocalAxes()    { handles.setLocalAxes(!handles.areAxesLocal()); }

    /** What has no shape counts as this far across, and nothing as less than the other. */
    private static final float NO_SHAPE = 1.0f, SMALLEST = 0.1f;

    /** The selected entity, with what is inside it. */
    @Override
    public void focusSelection() {
        int selected = EditorState.getSelectedEntity();
        Vector3f least = new Vector3f(Float.POSITIVE_INFINITY), most = new Vector3f(Float.NEGATIVE_INFINITY), centre = new Vector3f();
        synchronized (lock) {
            reach(selected, least, most);
            if (least.x > most.x) {
                EntityTree.world(registry, selected, new Matrix4f()).getTranslation(centre);
                least.set(centre).sub(NO_SHAPE / 2, NO_SHAPE / 2, NO_SHAPE / 2);
                most.set(centre).add(NO_SHAPE / 2, NO_SHAPE / 2, NO_SHAPE / 2);
            }
        }
        least.add(most, centre).mul(0.5f);
        most.sub(centre);
        if (host.camera().isOrthographic()) most.z = 0;   // it is not seen
        if (centre.isFinite() && most.isFinite()) host.frame(centre, Math.max(most.length(), SMALLEST / 2));
    }

    /** Widens a box of the world to hold what an entity, and what is inside it, look like. */
    private void reach(int entity, Vector3f least, Vector3f most) {
        boolean mesh = registry.hasComponent(entity, MeshComponent.class);
        if ((mesh || registry.hasComponent(entity, SpriteComponent.class)) && registry.hasComponent(entity, TransformComponent.class)) {
            Matrix4f world = EntityTree.world(registry, entity, new Matrix4f());
            for (int i = 0; i < 8; i++) {
                Vector3f corner = new Vector3f((i & 1) - 0.5f, (i >> 1 & 1) - 0.5f, mesh ? (i >> 2) - 0.5f : 0);
                world.transformPosition(corner);
                least.min(corner);
                most.max(corner);
            }
        }
        Registry.FastEntityView inside = new Registry.FastEntityView();
        EntityTree.childrenOf(registry, entity, inside);
        for (int i = 0; i < inside.size(); i++) reach(inside.get(i), least, most);
    }

    @Override public boolean isLookingAround() { return host.isLookingAround(); }

    @Override
    public void play() {
        letGo();
        playMode.play();
    }

    @Override
    public void stopPlaying() {
        drop();   // the scene is put back as it was
        playMode.stop();
    }

    @Override
    public boolean hasCamera() {
        synchronized (lock) { return CameraComponent.inUse(registry) != EntityTree.NONE; }
    }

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

    @Override public void save()            { letGo(); scene.save(); }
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
    @Override public void undo()            { letGo(); history.undo(); }
    @Override public void redo()            { letGo(); history.redo(); }
    @Override public boolean canUndo()      { return history.canUndo(); }
    @Override public boolean canRedo()      { return history.canRedo(); }
    @Override public boolean hasSelection() { return EditorState.hasSelection(); }
    @Override public void clearSelection()  { letGo(); EditorState.deselect(); }
    @Override public void createCube()      { create(Kind.CUBE); }
    @Override public void createQuad()      { create(Kind.QUAD); }
    @Override public void createEmpty()     { create(Kind.EMPTY); }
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
        letGo();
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
        letGo();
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
        drop();   // what was held is gone
        EntityLifeEdit edit;
        synchronized (lock) {
            edit = EntityLifeEdit.delete(registry, selected);
        }
        recorder.accept(edit);
        Logger.info(Logger.System.CORE, "%s", edit.name());
    }
}
