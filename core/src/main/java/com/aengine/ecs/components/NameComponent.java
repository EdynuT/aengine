package com.aengine.ecs.components;

/**
 * What an entity is called — "Cube #3", "Player" — as the editor's hierarchy shows it.
 * Saved with the scene, so a name survives saving, loading and leaving Play mode.
 */
public final class NameComponent {

    /** The name; never null. */
    public String name;

    /** @param name the name; null is taken as the empty name */
    public NameComponent(String name) {
        this.name = name == null ? "" : name;
    }
}
