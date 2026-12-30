package com.aengine.editor;

import com.aengine.utils.AssetBaker;
import com.aengine.utils.AssetWatcher;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.aengine.utils.ProjectWizard;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The folder of the project being edited: which one it is, and making it ready to use. */
public final class Workspace {

    /** The project opened when none is given, in the user's home. */
    private static final String DEFAULT_PROJECT = "DefaultProject";

    private final String path;
    private final Boolean asked;
    private boolean flat;

    /**
     * Chooses the folder; {@link #open} makes it ready.
     *
     * @param path the project's folder, or null for the default one
     * @param flat whether it is to be 2D, or not, if it does not exist yet or does not say; null for 3D
     */
    public Workspace(String path, Boolean flat) {
        this.asked = flat;
        if (path == null) {
            path = System.getProperty("user.home") + File.separator + DEFAULT_PROJECT;
            Logger.warn(Logger.System.CORE, "No host initialization parameters detected. Binding fallback workspace: %s", path);
        }
        this.path = path;
    }

    /** @return whether it is a 2D project, and not a 3D one, once it is open: it does not change */
    public boolean isFlat() { return flat; }

    /**
     * What the project says it is. One made before projects said so is what its scene is; with a
     * scene of each, or none, it is what was asked for.
     */
    private boolean readType() {
        Boolean said = null;
        try {
            JsonElement type = JsonParser.parseString(Files.readString(Path.of(path, ProjectWizard.MANIFEST))).getAsJsonObject().get(ProjectWizard.TYPE);
            if (type != null) {
                String text = type.getAsString();
                if (text.equals(ProjectWizard.TYPE_2D) || text.equals(ProjectWizard.TYPE_3D)) said = text.equals(ProjectWizard.TYPE_2D);
                else Logger.warn(Logger.System.CORE, "%s: \"%s\" is not a type of project; 2D and 3D are.", ProjectWizard.MANIFEST, text);
            }
        } catch (IOException | RuntimeException e) {   // Gson has several for a file of the wrong shape
            Logger.warn(Logger.System.CORE, "%s cannot be read (%s).", ProjectWizard.MANIFEST, e.getMessage());
        }
        if (said == null) {
            boolean has2D = SceneFile.exists(true), has3D = SceneFile.exists(false);
            if (has2D != has3D) said = has2D;
        }
        if (said == null) return asked != null && asked;
        if (asked != null && !asked.equals(said)) {
            Logger.warn(Logger.System.CORE, "This is a %s project, and opens as one.", said ? "2D" : "3D");
        }
        return said;
    }

    /** @return the project's folder */
    public String path() { return path; }

    /**
     * Makes the project if it does not exist, mounts it, bakes its assets and watches them.
     *
     * @throws RuntimeException if any of it fails: the editor has nothing to edit
     */
    public void open() {
        try {
            File projectDir = new File(path);
            if (!projectDir.exists() || !projectDir.isDirectory()) {
                Logger.warn(Logger.System.CORE, "Target workspace not found. Deploying Project Wizard Bootstrap at: %s", path);
                ProjectWizard.createProject(projectDir.getAbsoluteFile().getParent(), projectDir.getName(), asked != null && asked);
            }
            
            FileSystem.mountProject(path);
            flat = readType();
            String rawAssetsDir = path + File.separator + "assets" + File.separator + "src";
            String vfsAssetsDir = path + File.separator + "assets" + File.separator + "baked";
            AssetBaker.bakeDirectory(rawAssetsDir, vfsAssetsDir);
            AssetWatcher.start(path); 
        } catch (Exception e) {
            Logger.error(Logger.System.CORE, "VFS Handshake critical failure. Halting engine initialization pipeline.");
            throw new RuntimeException("Critical core infrastructure failure during VFS mount", e);
        }
    }
}
