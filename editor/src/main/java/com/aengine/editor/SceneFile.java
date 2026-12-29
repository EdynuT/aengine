package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.serialization.SceneLoader;
import com.aengine.utils.FileSystem;

/** The file of the scene being edited: opening it, saving it, and whether it is up to date. */
public final class SceneFile {

    /** The scene file of each mode: loaded at startup if it exists, written by Save scene. */
    private static final String SCENE_2D = "assets://data/scenes/level_01.scene";
    private static final String SCENE_3D = "assets://data/scenes/scene_3d.scene";

    private final Registry registry;
    private final UndoHistory history;
    private final boolean flat;
    private final String path;
    /** What {@link UndoHistory#changes} was when the scene was last saved, or opened. */
    private int savedAt;

    /**
     * Chooses the file; {@link #open} reads it.
     *
     * @param registry where the scene's entities are
     * @param history  the scene's changes
     * @param flat     whether the project is 2D, and not 3D
     */
    public SceneFile(Registry registry, UndoHistory history, boolean flat) {
        this.registry = registry;
        this.history = history;
        this.flat = flat;
        this.path = pathOf(flat);
    }

    private static String pathOf(boolean flat) { return flat ? SCENE_2D : SCENE_3D; }

    /** @return whether the project that is open has the scene of a 2D project, or of a 3D one */
    static boolean exists(boolean flat) { return FileSystem.resolve(pathOf(flat)).exists(); }

    /** @return the file's name, without its folder */
    public String name() { return path.substring(path.lastIndexOf('/') + 1); }

    /** Adds the file's entities to the registry, or what a new scene starts with if it has no file yet. */
    public void open() {
        if (exists(flat)) SceneLoader.load(registry, path);
        else EntityFactory.createNewScene(registry, flat);
    }

    /**
     * Writes the scene to its file.
     *
     * @return whether it was written; if not, the log says why
     */
    public boolean save() {
        boolean saved = SceneSerializer.save(registry, path, "Edited Scene");
        if (saved) savedAt = history.changes();
        return saved;
    }

    /** @return whether nothing has changed since the scene was last saved, or opened */
    public boolean isSaved() { return history.changes() == savedAt; }
}
