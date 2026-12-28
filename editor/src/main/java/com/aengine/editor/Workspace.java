package com.aengine.editor;

import com.aengine.utils.AssetBaker;
import com.aengine.utils.AssetWatcher;
import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import com.aengine.utils.ProjectWizard;
import java.io.File;

/** The folder of the project being edited: which one it is, and making it ready to use. */
public final class Workspace {

    /** The project opened when none is given, in the user's home. */
    private static final String DEFAULT_PROJECT = "DefaultProject";

    private final String path;

    /**
     * Chooses the folder; {@link #open} makes it ready.
     *
     * @param path the project's folder, or null for the default one
     */
    public Workspace(String path) {
        if (path == null) {
            path = System.getProperty("user.home") + File.separator + DEFAULT_PROJECT;
            Logger.warn(Logger.System.CORE, "No host initialization parameters detected. Binding fallback workspace: " + path);
        }
        this.path = path;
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
                Logger.warn(Logger.System.CORE, "Target workspace not found. Deploying Project Wizard Bootstrap at: " + path);
                ProjectWizard.createProject(projectDir.getAbsoluteFile().getParent(), projectDir.getName());
            }
            
            FileSystem.mountProject(path);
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
