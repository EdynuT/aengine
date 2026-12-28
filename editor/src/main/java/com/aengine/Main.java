package com.aengine;

import com.aengine.core.RenderMode;
import com.aengine.editor.Editor;
import com.aengine.editor.Restart;
import com.aengine.editor.Workspace;
import com.aengine.editor.gui.ShellFiles;
import com.aengine.graphics.GraphicsAPI;
import com.aengine.graphics.RenderContext;

/**
 * Starts the editor: reads the command line and opens an {@link Editor}.
 *
 * <p>Command line: an optional project path, plus {@code --2d} or {@code --3d} for the render
 * mode (3D by default). Without a path it uses {@code ~/DefaultProject}, creating it if
 * needed.</p>
 */
public final class Main {

    private Main() {}

    /**
     * Starts the editor.
     *
     * <p>The graphics API is the option's, or else {@code -Daengine.api}'s, or else the one kept
     * in {@code editor.json}, or else OpenGL. The options are the way out when the editor does not
     * open well with the one kept: they count for this start only.</p>
     *
     * @param args an optional project path, {@code --2d} or {@code --3d}, and {@code --opengl} or
     *             {@code --vulkan}
     */
    public static void main(String[] args) {
        String project = null;
        GraphicsAPI api = null;
        for (String arg : args) {
            if (arg.equalsIgnoreCase("--2d")) {
                RenderMode.setActive(RenderMode.MODE_2D);
            } else if (arg.equalsIgnoreCase("--3d")) {
                RenderMode.setActive(RenderMode.MODE_3D);
            } else if (arg.equalsIgnoreCase("--opengl")) {
                api = GraphicsAPI.OPENGL;
            } else if (arg.equalsIgnoreCase("--vulkan")) {
                api = GraphicsAPI.VULKAN;
            } else if (arg != null && !arg.trim().isEmpty() && !arg.startsWith("-")) {
                project = arg;
            }
        }

        if (api == null && System.getProperty("aengine.api") == null) api = ShellFiles.readGraphicsApi();
        if (api != null) RenderContext.setAPI(api);

        Editor editor = new Editor(new Workspace(project));
        editor.run();
        if (editor.isReopening()) Restart.start(Main.class, args);
    }
}
