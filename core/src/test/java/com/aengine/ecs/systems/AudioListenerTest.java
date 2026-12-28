package com.aengine.ecs.systems;

import org.joml.Vector3f;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.TransformComponent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** From where the scene is heard. */
class AudioListenerTest {

    @Test
    void soundIsHeardFromTheCameraInUseAndWithoutOneFromThePlaceGiven() {
        Registry registry = new Registry();
        AudioSystem audio = new AudioSystem();
        audio.setListener(new Vector3f(7, 8, 9));
        assertEquals(new Vector3f(7, 8, 9), audio.listener(registry));
        int car = registry.createEntity(), camera = registry.createEntity();
        registry.addComponent(car, new TransformComponent(new Vector3f(10, 0, 0)));
        registry.addComponent(camera, new TransformComponent(new Vector3f(0, 2, 0)));
        registry.addComponent(camera, new CameraComponent());
        EntityTree.put(registry, camera, car);
        registry.getComponent(camera, TransformComponent.class).position.set(0, 2, 0);
        assertEquals(new Vector3f(10, 2, 0), audio.listener(registry));
        registry.destroyEntity(camera);
        assertEquals(new Vector3f(7, 8, 9), audio.listener(registry));
    }
}
