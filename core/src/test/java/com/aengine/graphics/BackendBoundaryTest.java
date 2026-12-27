package com.aengine.graphics;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reads the source to hold the render API's boundary: one class knows which backends there are. */
class BackendBoundaryTest {

    @Test
    void onlyTheRenderContextNamesABackend() throws IOException {
        List<Path> sources = Stream.of("src/main/java", "../ui/src/main/java", "../editor/src/main/java")
            .map(Path::of).flatMap(BackendBoundaryTest::javaFiles).toList();
        assertTrue(sources.size() > 50, "the sources were not found from " + Path.of("").toAbsolutePath());

        List<String> offenders = sources.stream()
            .filter(file -> !isBackend(file) && !file.endsWith("RenderContext.java"))
            .filter(BackendBoundaryTest::namesABackend)
            .map(Path::toString).toList();
        assertEquals(List.of(), offenders);
    }

    private static Stream<Path> javaFiles(Path root) {
        try {
            return Files.walk(root).filter(file -> file.toString().endsWith(".java"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isBackend(Path file) {
        String folder = file.getParent().toString().replace('\\', '/');
        return folder.endsWith("graphics/opengl") || folder.endsWith("graphics/vulkan");
    }

    private static boolean namesABackend(Path file) {
        try (Stream<String> lines = Files.lines(file)) {
            return lines.map(String::strip)
                .filter(line -> !line.startsWith("*") && !line.startsWith("/*") && !line.startsWith("//"))
                .anyMatch(line -> line.contains("graphics.opengl.") || line.contains("graphics.vulkan.")
                    || line.contains("glfwGetCurrentContext"));   // only OpenGL has one: elsewhere the window is asked for
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
