package com.aengine.ecs.systems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.aengine.ecs.Registry;
import com.aengine.ecs.components.ScriptComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.utils.FileSystem;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScriptSystemTest {

    @TempDir Path project;

    @Test
    void aPathOutOfTheProjectSwitchesOnlyThatScriptOff() throws Exception {
        FileSystem.mountProject(project.toString());
        Files.writeString(project.resolve("good.lua"), "");
        ScriptSystem scripts = new ScriptSystem();
        scripts.runtimes.put(".lua", new ScriptSystem.ScriptRuntime() {
            @Override public void initialize(ScriptComponent script, TransformComponent transform, File file) { script.internalRuntimeState = 0; }
            @Override public void update(ScriptComponent script, float deltaTime) { script.internalRuntimeState = (int) script.internalRuntimeState + 1; }
        });
        Registry registry = new Registry();
        String[] paths = {"../outside.lua", "/etc/outside.lua", "not a path\0.lua", "good.lua"};
        ScriptComponent[] all = new ScriptComponent[paths.length];
        for (int i = 0; i < paths.length; i++) {
            int entity = registry.createEntity();
            all[i] = new ScriptComponent();
            all[i].scriptPath = paths[i];
            registry.addComponent(entity, new TransformComponent());
            registry.addComponent(entity, all[i]);
        }
        scripts.update(registry, 0.016f);
        scripts.update(registry, 0.016f);
        for (int i = 0; i < 3; i++) assertNull(all[i].scriptPath, paths[i]);
        assertEquals(2, all[3].internalRuntimeState, "the one after them runs");
    }
}
