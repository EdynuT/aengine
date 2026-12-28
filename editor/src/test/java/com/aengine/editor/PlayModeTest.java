package com.aengine.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.ecs.systems.AudioSystem;
import com.aengine.ecs.systems.PhysicsSystem;
import com.aengine.physics.PhysicsThread;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PlayModeTest {

    private final Registry registry = new Registry();
    private final PlayMode play = new PlayMode(registry, new PhysicsThread(registry, new PhysicsSystem()), new AudioSystem());

    @AfterEach
    void nothingSelected() { EditorState.deselect(); }

    @Test
    void stopPutsTheSceneBackAndLeavesOutWhatWasMadeWhilePlaying() {
        int crate = registry.createEntity();
        registry.addComponent(crate, new TransformComponent());
        play.play();
        assertTrue(play.isPlaying());
        registry.getComponent(crate, TransformComponent.class).position.y = -9.0f;
        int bullet = registry.createEntity();
        EditorState.select(bullet);
        play.stop();
        assertFalse(play.isPlaying());
        assertEquals(0.0f, registry.getComponent(crate, TransformComponent.class).position.y);
        assertFalse(registry.isAlive(bullet));
        assertFalse(EditorState.hasSelection(), "what is gone is not selected");
    }

    @Test
    void aSceneStartedAgainIsNotPaused() {
        assertFalse(play.isPaused());
        play.play();
        play.togglePause();
        assertTrue(play.isPaused());
        play.stop();
        assertFalse(play.isPaused());
        play.play();
        assertFalse(play.isPaused());
    }
}
