package com.aengine.ecs.systems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.openal.AL10.AL_NO_ERROR;
import static org.lwjgl.openal.AL10.alGetError;
import static org.lwjgl.openal.AL10.alIsBuffer;

import com.aengine.audio.AudioDevice;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.graphics.AssetManager;
import com.aengine.utils.FileSystem;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The memory a sound takes, on OpenAL's device that plays nothing (ALSOFT_DRIVERS, in build.gradle). */
class AudioBufferTest {

    @TempDir Path project;
    private final Registry registry = new Registry();
    private final AudioSystem audio = new AudioSystem();
    private final AudioSourceComponent sound = new AudioSourceComponent();
    private int radio;

    @BeforeEach
    void aSoundThatPlays() throws Exception {
        AudioDevice.init();
        assertTrue(AudioDevice.isOpen(), "OpenAL's own device needs no hardware");
        FileSystem.mountProject(project.toString());
        int samples = 4410;
        ByteBuffer file = ByteBuffer.allocate(20 + samples * 2).order(ByteOrder.nativeOrder());
        file.putInt(0x41415544).putInt(0).putInt(1).putInt(44100).putInt(samples * 2);
        Files.write(project.resolve("a.aaud"), file.array());
        Files.write(project.resolve("b.aaud"), file.array());

        radio = registry.createEntity();
        registry.addComponent(radio, new TransformComponent());
        sound.audioPath = "a.aaud";
        sound.loop = true;
        registry.addComponent(radio, sound);
        audio.update(registry, 0.016f);
        assertTrue(sound.isPlaying);
        assertTrue(alIsBuffer(sound.bufferId));
    }

    @AfterEach
    void silence() {
        AudioDevice.cleanup();
    }

    private void isFreed(int buffer) {
        assertFalse(alIsBuffer(buffer));
        assertEquals(AL_NO_ERROR, alGetError());
    }

    @Test
    void stopFreesTheSoundAndItPlaysAgain() {
        int buffer = sound.bufferId;
        audio.releaseAll();
        isFreed(buffer);
        assertEquals(-1, sound.bufferId);
        assertEquals(-1, sound.sourceId);
        assertFalse(sound.isPlaying);

        audio.update(registry, 0.016f);
        assertTrue(alIsBuffer(sound.bufferId));
        assertTrue(sound.isPlaying);
    }

    @Test
    void anotherFileFreesTheFirst() {
        int buffer = sound.bufferId;
        sound.audioPath = "b.aaud";
        sound.requiresHardwareInit = true;
        audio.update(registry, 0.016f);
        int second = sound.bufferId;
        assertNotEquals(-1, second);
        assertTrue(alIsBuffer(second));
        assertTrue(buffer == second || !alIsBuffer(buffer), "the first is freed, or its number is the second's");
        sound.audioPath = null;
        sound.requiresHardwareInit = true;
        audio.update(registry, 0.016f);
        isFreed(second);
        isFreed(buffer);
    }

    @Test
    void anEntityDestroyedFreesItsSoundThoughItsNumberIsUsedAgain() {
        int buffer = sound.bufferId;
        registry.destroyEntity(radio);
        assertEquals(radio, registry.createEntity());
        registry.addComponent(radio, new TransformComponent());
        registry.addComponent(radio, new AudioSourceComponent());   // with no file, it takes no buffer
        audio.update(registry, 0.016f);
        isFreed(buffer);
    }

    @Test
    void aPathOutOfTheProjectOnlyPlaysNothing() {
        for (String path : new String[] {"/home/someone/music.ogg", "../music.aaud", "not a path\0"}) {
            sound.audioPath = path;
            sound.requiresHardwareInit = true;
            audio.update(registry, 0.016f);
            assertEquals(-1, sound.bufferId, path);
            assertFalse(sound.isPlaying, path);
            assertFalse(sound.requiresHardwareInit, "it is not tried again every frame");
        }
        sound.audioPath = "a.aaud";
        sound.requiresHardwareInit = true;
        audio.update(registry, 0.016f);
        assertTrue(sound.isPlaying, "the right path plays afterwards");
    }

    @Test
    void aFileOpenALRefusesIsNotASound() throws Exception {
        int[][] refused = {{1, 0, 100}, {1, -1, 100}, {1, 44100, 101}, {2, 44100, 102}};   // channels, rate, bytes
        for (int[] of : refused) {
            ByteBuffer file = ByteBuffer.allocate(20 + of[2]).order(ByteOrder.nativeOrder());
            file.putInt(0x41415544).putInt(0).putInt(of[0]).putInt(of[1]).putInt(of[2]);
            Files.write(project.resolve("bad.aaud"), file.array());
            assertEquals(-1, AssetManager.loadAudioBuffer("bad.aaud"), Arrays.toString(of));
            assertEquals(AL_NO_ERROR, alGetError());
        }
    }

    @Test
    void moreSoundsThanTheDeviceHasOnlyLeavesSomeOut() {
        List<AudioSourceComponent> all = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            AudioSourceComponent one = new AudioSourceComponent();
            one.audioPath = "a.aaud";
            int entity = registry.createEntity();
            registry.addComponent(entity, new TransformComponent());
            registry.addComponent(entity, one);
            all.add(one);
        }
        audio.update(registry, 0.016f);
        assertTrue(all.stream().anyMatch(a -> a.sourceId == -1), "the device has fewer than 400");
        for (AudioSourceComponent a : all) {
            assertNotEquals(0, a.sourceId, "0 is no source");
            assertEquals(a.sourceId == -1, a.bufferId == -1, "what does not play keeps no memory");
        }
        alGetError();   // the source there was not
        audio.releaseAll();
        assertEquals(AL_NO_ERROR, alGetError());
    }
}
