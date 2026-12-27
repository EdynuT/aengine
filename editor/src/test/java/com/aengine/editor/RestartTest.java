package com.aengine.editor;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The command that opens the editor again, for each way it was opened. */
class RestartTest {

    private static final String[] ARGS = { "/home/ana/meu jogo", "--3d", "--opengl", "--VULKAN" };

    @Test
    void aPackageOpensItselfWithoutTheApiAskedForThatStart() {
        assertEquals(List.of("/opt/AEngine/bin/AEngine", "/home/ana/meu jogo", "--3d"),
            Restart.packaged("/opt/AEngine/bin/AEngine", null, null, ARGS));
    }

    @Test
    void anAppImageOpensItsFileAsItsFolderGoesAwayWithIt() {
        assertEquals(List.of("/home/ana/AEngine.AppImage", "--2d"),
            Restart.packaged("/tmp/.mount_x/bin/AEngine", "/home/ana/AEngine.AppImage", "/tmp/.mount_x", new String[] { "--2d" }));
    }

    @Test
    void aPackageOpenedByAnotherProgramsAppImageOpensItself() {
        assertEquals(List.of("/opt/AEngine/bin/AEngine"),
            Restart.packaged("/opt/AEngine/bin/AEngine", "/home/ana/Code.AppImage", "/tmp/.mount_y", new String[0]));
    }

    @Test
    void fromGradleItIsJavaAgainWithoutTheApiAskedFor() {
        assertEquals(List.of("/jdk/bin/java", "-Daengine.home=/a b", "-cp", "x.jar:y.jar", "com.aengine.Main", "/home/ana/meu jogo", "--3d"),
            Restart.java("/jdk/bin/java", List.of("-Daengine.home=/a b", "-Daengine.api=opengl"), "x.jar:y.jar", "com.aengine.Main", ARGS));
    }
}
