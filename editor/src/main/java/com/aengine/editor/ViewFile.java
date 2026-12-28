package com.aengine.editor;

import com.aengine.utils.Logger;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Where each scene of a project was last looked at from: {@code .aengine/view.json}, in the
 * project's folder. It is the user's and not the scene's, so looking around changes no scene, and
 * a file that cannot be read costs nothing but the place.
 */
public final class ViewFile {

    private final Path file;
    private final String scene;

    /**
     * Chooses the file; nothing is read yet.
     *
     * @param project the project's folder
     * @param scene   the name of the scene's file
     */
    public ViewFile(String project, String scene) {
        this.file = Path.of(project, ".aengine", "view.json");
        this.scene = scene;
    }

    /**
     * Puts the view where it was left in this scene. Without a place for it, it stays where it is.
     *
     * @param view the editor's view
     */
    public void restore(EditorCamera view) {
        try {
            EditorCamera.Place place = new GsonBuilder().create().fromJson(read().get(scene), EditorCamera.Place.class);
            if (place != null && !view.stand(place)) Logger.warn(Logger.System.CORE, "%s: the view of %s is not one; it is left out.", file, scene);
        } catch (IOException | RuntimeException e) {   // Gson has several for a value of the wrong kind
            Logger.warn(Logger.System.CORE, e, "%s cannot be read (%s); the scene is seen from its middle.", file, e.getMessage());
        }
    }

    /**
     * Writes where the view is, and leaves the project's other scenes as they are.
     *
     * @param view the editor's view
     */
    public void save(EditorCamera view) {
        JsonObject scenes;
        try {
            scenes = read();
        } catch (IOException | RuntimeException e) {
            scenes = new JsonObject();   // restore said why
        }
        var gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        scenes.add(scene, gson.toJsonTree(view.place()));
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, gson.toJson(scenes) + "\n");
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Logger.warn(Logger.System.CORE, e, "%s cannot be written (%s); the view will not be where it was left.", file, e.getMessage());
        }
    }

    private JsonObject read() throws IOException {
        if (!Files.exists(file)) return new JsonObject();
        var read = JsonParser.parseString(Files.readString(file));
        if (!read.isJsonObject()) throw new JsonParseException("it is not an object");
        return read.getAsJsonObject();
    }
}
