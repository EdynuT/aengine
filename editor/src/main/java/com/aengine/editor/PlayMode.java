package com.aengine.editor;

import com.aengine.ecs.Registry;
import com.aengine.ecs.systems.AudioSystem;
import com.aengine.physics.PhysicsThread;
import com.aengine.utils.Logger;

/** Playing the scene in the editor: starting it, freezing it, and putting it back as it was. */
public final class PlayMode {

    private final Registry registry;
    private final PhysicsThread physics;
    private final AudioSystem audio;
    /** The scene as it was when it started; null while it is being edited. */
    private SceneSnapshot before;
    private boolean paused;

    /**
     * @param registry where the scene's entities are
     * @param physics  what moves them, paused while the scene is edited
     * @param audio    what plays their sounds
     */
    public PlayMode(Registry registry, PhysicsThread physics, AudioSystem audio) {
        this.registry = registry;
        this.physics = physics;
        this.audio = audio;
    }

    /** @return whether the scene plays, paused or not */
    public boolean isPlaying() { return before != null; }

    /** @return whether it plays and is paused: physics, scripts and audio frozen */
    public boolean isPaused() { return isPlaying() && paused; }

    /** Starts the scene: a snapshot of it is kept in memory, to be restored by {@link #stop}. */
    public void play() {
        Logger.info(Logger.System.CORE, "Entering PLAY Mode. Snapshotting ECS to RAM...");
        paused = false;
        synchronized (physics.getSyncLock()) {
            before = SceneSnapshot.take(registry, physics.getSyncLock());
        }
        physics.setPaused(false);
    }

    /** Stops the scene and puts it back as it was when it started. */
    public void stop() {
        Logger.info(Logger.System.CORE, "Entering EDITOR Mode. Restoring ECS from RAM...");
        paused = false;
        physics.setPaused(true);
        synchronized (physics.getSyncLock()) {
            audio.releaseAll();   // first: once their entities are gone, nothing else knows of the sounds
            before.restore(registry);
            before = null;
        }
        if (EditorState.hasSelection() && !registry.isAlive(EditorState.getSelectedEntity())) EditorState.deselect();
    }

    /** Freezes the scene where it is, or lets it go on. */
    public void togglePause() {
        paused = !paused;
        physics.setPaused(paused);
        Logger.info(Logger.System.CORE, paused ? "PLAY Mode paused." : "PLAY Mode resumed.");
    }
}
