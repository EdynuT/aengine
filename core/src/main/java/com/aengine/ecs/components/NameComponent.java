package com.aengine.ecs.components;

import com.aengine.ecs.Editable;

/**
 * What an entity is called — "Cube #3", "Player" — as the editor's hierarchy shows it.
 * Saved with the scene, so a name survives saving, loading and leaving Play mode.
 */
public final class NameComponent {

    /** The name; never null. */
    @Editable(label = "Name")
    public String name = "";

    /** An empty name. */
    public NameComponent() {}

    /** @param name the name; null is taken as the empty name */
    public NameComponent(String name) {
        this.name = name == null ? "" : name;
    }
}
