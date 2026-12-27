package com.aengine.editor;

import com.aengine.utils.Logger;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * Opens the editor again, as it was opened, once this one has closed its window: for a setting
 * that counts from the next start, such as the graphics API.
 *
 * <p>The options that name an API are left out, as they would come before the one just chosen.</p>
 */
public final class Restart {

    private Restart() {}

    /**
     * Starts the new editor. Call last, with the window closed and everything released. From a
     * package this returns at once and the new editor goes on alone. From Gradle it waits for the
     * new one to close, as the terminal belongs to the task that started this one.
     *
     * @param mainClass the class to run when there is no package
     * @param args      what this editor was started with
     */
    public static void start(Class<?> mainClass, String[] args) {
        String app = System.getProperty("jpackage.app-path");   // set by the package's launcher
        List<String> command = app != null
            ? packaged(app, System.getenv("APPIMAGE"), System.getenv("APPDIR"), args)
            : java(ProcessHandle.current().info().command().orElse("java"), ManagementFactory.getRuntimeMXBean().getInputArguments(),
                   System.getProperty("java.class.path"), mainClass.getName(), args);
        Logger.info(Logger.System.CORE, "Opening the editor again.");
        try {
            ProcessBuilder builder = new ProcessBuilder(command).inheritIO();
            // The package's launcher leaves this for the Java it starts; a second launcher that finds
            // it takes itself for that Java, and runs the first argument as a class.
            builder.environment().remove("_JPACKAGE_LAUNCHER");
            Process editor = builder.start();
            if (app != null) return;
            Runtime.getRuntime().addShutdownHook(new Thread(editor::destroy));   // Ctrl+C in the terminal closes it too
            editor.waitFor();
        } catch (IOException e) {
            Logger.error(Logger.System.CORE, e, "The editor could not be opened again (%s); open it by hand.", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * The command for a package.
     *
     * @param app      the launcher's path
     * @param appImage the AppImage's file, or {@code null}; its folder is gone once this editor closes
     * @param appDir   that folder, or {@code null}. Both also reach what an AppImage starts, so they
     *                 count only when the launcher is inside
     */
    static List<String> packaged(String app, String appImage, String appDir, String[] args) {
        boolean inside = appImage != null && appDir != null && app.startsWith(appDir + "/");
        List<String> command = new ArrayList<>();
        command.add(inside ? appImage : app);
        addArguments(command, args);
        return command;
    }

    /** The command for an editor that is not a package: the same Java, with the same options. */
    static List<String> java(String java, List<String> options, String classPath, String mainClass, String[] args) {
        List<String> command = new ArrayList<>();
        command.add(java);
        for (String option : options) if (!option.startsWith("-Daengine.api=")) command.add(option);
        command.addAll(List.of("-cp", classPath, mainClass));
        addArguments(command, args);
        return command;
    }

    private static void addArguments(List<String> command, String[] args) {
        for (String arg : args) {
            if (!arg.equalsIgnoreCase("--opengl") && !arg.equalsIgnoreCase("--vulkan")) command.add(arg);
        }
    }
}
