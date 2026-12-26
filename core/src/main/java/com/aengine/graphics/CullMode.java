package com.aengine.graphics;

/** Which faces of a triangle are left out when drawing: see {@link PipelineDescription#cull}. */
public enum CullMode {
    /** Both sides are drawn. */
    NONE,
    /** Faces turned away from the camera are left out — the usual for closed meshes. */
    BACK,
    /** Faces turned towards the camera are left out — as an inverted-hull outline needs. */
    FRONT
}
