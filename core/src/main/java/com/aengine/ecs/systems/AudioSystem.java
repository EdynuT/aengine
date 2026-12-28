package com.aengine.ecs.systems;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.System;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.graphics.AssetManager;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;

import static org.lwjgl.openal.AL10.*;

/**
 * Drives OpenAL from the ECS once per frame.
 *
 * <ol>
 *   <li>Moves the listener (the "ears") to the position of the first primary camera that
 *       has a {@link TransformComponent}. Orientation is not sent yet, so left and right
 *       do not follow the camera's rotation.</li>
 *   <li>For every entity with a {@link TransformComponent} and an
 *       {@link AudioSourceComponent}: on the first frame, loads the audio buffer, creates
 *       the source and starts it if {@code playOnAwake}; on every frame, moves the source to the
 *       transform's position, sends the acoustic properties as they are now and reads back
 *       whether the source is playing.</li>
 * </ol>
 *
 * <p>Requires {@link com.aengine.audio.AudioDevice#init()} to have run, and must be
 * updated on the thread that owns the OpenAL context.</p>
 */
public final class AudioSystem extends System {

    /** A sound that has a source, and the entity it was found on. */
    private record Sounding(int entity, AudioSourceComponent audio) {}

    private final List<Sounding> sounding = new ArrayList<>();

    /** Where what is being placed is in the world. */
    private final Matrix4f place = new Matrix4f();

    /** Creates the system; it keeps no state between frames. */
    public AudioSystem() {}

    @Override
    public void update(Registry registry, float deltaTime) {
        
        releaseOrphans(registry);

        // 1. Update Listener Position (Primary Camera)
        var cameras = registry.getEntitiesWith(CameraComponent.class, TransformComponent.class);
        for (int i = 0; i < cameras.size(); i++) {
            int camEntity = cameras.get(i);
            CameraComponent cam = registry.getComponent(camEntity, CameraComponent.class);
            if (cam.primary) {
                EntityTree.world(registry, camEntity, place);
                alListener3f(AL_POSITION, place.m30(), place.m31(), place.m32());
                // (For absolute 3D audio realism, we would also inject AL_ORIENTATION here)
                break;
            }
        }

        // 2. Process Sources
        var audioEntities = registry.getEntitiesWith(TransformComponent.class, AudioSourceComponent.class);
        for (int i = 0; i < audioEntities.size(); i++) {
            int entityID = audioEntities.get(i);
            AudioSourceComponent audio = registry.getComponent(entityID, AudioSourceComponent.class);

            // JIT Hardware Initialization Delay
            if (audio.requiresHardwareInit) release(audio);   // another file may have been chosen while one played
            if (audio.requiresHardwareInit && audio.audioPath != null) {
                audio.bufferId = AssetManager.loadAudioBuffer(audio.audioPath);
                if (audio.bufferId != -1) {
                    audio.sourceId = alGenSources();
                    sounding.removeIf(s -> s.audio == audio);
                    sounding.add(new Sounding(entityID, audio));
                    alSourcei(audio.sourceId, AL_BUFFER, audio.bufferId);
                    applyProperties(audio);

                    if (audio.playOnAwake) alSourcePlay(audio.sourceId);
                }
                audio.requiresHardwareInit = false;
            }

            // Every frame: the position, the properties as the component holds them now,
            // and whether the source is still playing.
            if (audio.sourceId != -1) {
                EntityTree.world(registry, entityID, place);
                alSource3f(audio.sourceId, AL_POSITION, place.m30(), place.m31(), place.m32());
                applyProperties(audio);
                audio.isPlaying = alGetSourcei(audio.sourceId, AL_SOURCE_STATE) == AL_PLAYING;
            }
        }
    }

    /** Sends the component's acoustic properties to its source. */
    /** Stops every sound, as when the scene stops playing. */
    public void releaseAll() {
        for (Sounding s : sounding) release(s.audio);
        sounding.clear();
    }

    /** Stops the sounds of entities that are gone, or that hold another sound now. */
    private void releaseOrphans(Registry registry) {
        for (int i = sounding.size() - 1; i >= 0; i--) {
            Sounding s = sounding.get(i);
            if (s.audio.sourceId != -1 && registry.getComponent(s.entity, AudioSourceComponent.class) == s.audio) continue;
            release(s.audio);
            sounding.remove(i);
        }
    }

    /** Stops a sound and gives back its source; it starts over if it is updated again. */
    private static void release(AudioSourceComponent audio) {
        if (audio.sourceId == -1) return;
        alSourceStop(audio.sourceId);
        alDeleteSources(audio.sourceId);
        audio.sourceId = -1;
        audio.isPlaying = false;
        audio.requiresHardwareInit = true;
    }

    private static void applyProperties(AudioSourceComponent audio) {
        alSourcei(audio.sourceId, AL_LOOPING, audio.loop ? AL_TRUE : AL_FALSE);
        alSourcef(audio.sourceId, AL_PITCH, audio.pitch);
        alSourcef(audio.sourceId, AL_GAIN, audio.gain);
        alSourcef(audio.sourceId, AL_REFERENCE_DISTANCE, audio.referenceDistance);
        alSourcef(audio.sourceId, AL_MAX_DISTANCE, audio.maxDistance);
    }
}
