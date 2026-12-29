package com.aengine.ecs.components;

/** How a {@link CameraComponent} turns the scene into an image. */
public enum Projection {
    /** What is farther is smaller, as an eye sees: for 3D. */
    PERSPECTIVE,
    /** Everything keeps its size whatever the distance: for 2D, and for plans. */
    ORTHOGRAPHIC
}
