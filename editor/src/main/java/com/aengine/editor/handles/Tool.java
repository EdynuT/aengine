package com.aengine.editor.handles;

/** What the pointer does to the selected entity in the scene. */
public enum Tool {
    /** Only selects. */
    SELECT,
    /** Moves it, by a handle or by its body. */
    MOVE,
    /** Turns it. */
    ROTATE,
    /** Makes it larger or smaller. */
    SCALE
}
