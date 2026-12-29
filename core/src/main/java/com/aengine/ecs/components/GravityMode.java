package com.aengine.ecs.components;

/** How gravity moves a {@link RigidbodyComponent}. */
public enum GravityMode {
    /** As in the world: it falls faster and faster, as far as the air lets it. */
    VARIABLE,
    /** It falls at one speed from the start, through no air. It does not bounce. */
    CONSTANT
}
