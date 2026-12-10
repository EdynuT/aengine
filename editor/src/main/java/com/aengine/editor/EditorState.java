package com.aengine.editor;

/**
 * Singleton editor state: tracks which entity is currently selected. An entity's name is
 * its {@link com.aengine.ecs.components.NameComponent}, saved with the scene.
 *
 * <p>All methods are main-thread only — never call from the physics thread.</p>
 */
public final class EditorState {

    /** -1 means "nothing selected". */
    private static int selectedEntity = -1;

    private EditorState() {}

    // =========================================================================
    // Selection
    // =========================================================================

    /**
     * Returns the entity the inspector is showing.
     *
     * @return its ID, or -1 when nothing is selected
     */
    public static int  getSelectedEntity() { return selectedEntity; }

    /**
     * Tells whether any entity is selected.
     *
     * @return {@code true} when an entity is selected
     */
    public static boolean hasSelection()   { return selectedEntity != -1; }

    /**
     * Selects an entity, replacing any previous selection. The ID is not checked.
     *
     * @param entityId the entity to select
     */
    public static void select(int entityId) { selectedEntity = entityId; }

    /** Clears the selection. */
    public static void deselect()           { selectedEntity = -1; }
}
