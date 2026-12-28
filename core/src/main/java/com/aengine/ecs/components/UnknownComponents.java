package com.aengine.ecs.components;

import com.google.gson.JsonObject;

/**
 * What a scene or prefab file says of an entity and the engine does not know: a component of a
 * plugin that is not installed, a field of a later version, a name misspelt. It is kept as it was
 * read, so that saving the scene writes it back and does not lose it.
 *
 * <p>Only what reads and writes scenes uses it.</p>
 */
public final class UnknownComponents {

    /** By component name: the component whole, or, of one the engine knows, the fields it does not. */
    public final JsonObject data = new JsonObject();

    /**
     * What the file says beside the components: anything but those, the transform and the
     * entities inside, and {@code "prefab"} too when that file could not be read.
     */
    public final JsonObject entry = new JsonObject();
}
