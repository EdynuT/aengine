package com.aengine.audio;

import com.aengine.utils.Logger;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.openal.ALC10.*;
import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * HARDWARE CONTEXT: OpenAL Subsystem
 * Manages the lifecycle of the native audio device and the spatial audio context.
 *
 * <p>One device and one context exist for the whole process. Call {@link #init()} once at
 * startup, before any {@link com.aengine.ecs.systems.AudioSystem} update, and
 * {@link #cleanup()} once at shutdown. The context is made current on the thread that
 * calls {@code init()}, so the audio system must run on that same thread.</p>
 *
 * <p>Distances fall off with OpenAL's "inverse distance clamped" model: full volume up to a
 * source's reference distance, then quieter with distance until its maximum distance.</p>
 */
public final class AudioDevice {

    private static long device;
    private static long context;

    private AudioDevice() {}

    /**
     * Opens the operating system's default audio output, creates the OpenAL context and
     * makes it current on the calling thread.
     *
     * <p>A call while the device is already open does nothing, and a call after
     * {@link #cleanup()} opens it again. If there is no audio device, or it cannot be used, the
     * problem is logged, nothing stays open and everything goes on in silence: see
     * {@link #isOpen()}.</p>
     */
    public static void init() {
        if (device != NULL) return;
        Logger.info(Logger.System.CORE, "Initializing OpenAL Hardware Context...");

        // Solicita o dispositivo de áudio padrão do Sistema Operativo
        device = alcOpenDevice((ByteBuffer) null);
        if (device == NULL) {
            Logger.warn(Logger.System.CORE, "No audio device could be opened: there will be no sound.");
            return;
        }

        // Cria as capacidades do dispositivo
        ALCCapabilities deviceCaps = ALC.createCapabilities(device);

        // Cria e ativa o contexto de áudio
        context = alcCreateContext(device, (IntBuffer) null);
        if (context == NULL) {
            alcCloseDevice(device);
            device = NULL;
            Logger.warn(Logger.System.CORE, "The audio device could not be used: there will be no sound.");
            return;
        }

        alcMakeContextCurrent(context);
        ALCapabilities alCaps = AL.createCapabilities(deviceCaps);

        if (!alCaps.OpenAL10) {
            Logger.error(Logger.System.CORE, "Hardware does not support OpenAL 1.0");
        }

        // Configura o modelo de atenuação de distância padrão (Inverse Distance Clamped)
        org.lwjgl.openal.AL10.alDistanceModel(org.lwjgl.openal.AL11.AL_INVERSE_DISTANCE_CLAMPED);
        
        Logger.info(Logger.System.CORE, "OpenAL Context bound successfully.");
    }

    /** @return whether there is an audio device to play sounds on */
    public static boolean isOpen() { return context != NULL; }

    /**
     * Releases the OpenAL context and closes the audio device. Sources and buffers created
     * by the audio system are not deleted one by one; they go with the context.
     *
     * <p>The handles are reset, so a second call does nothing.</p>
     */
    public static void cleanup() {
        if (context != NULL) {
            alcMakeContextCurrent(NULL);
            alcDestroyContext(context);
            context = NULL;
        }
        if (device != NULL) {
            alcCloseDevice(device);
            device = NULL;
        }
    }
}
