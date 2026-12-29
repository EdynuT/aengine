package com.aengine.editor;

import java.util.List;

/** Several edits the user made as one, and takes back as one. */
public final class EditGroup implements UndoableEdit {

    private final String name;
    private final List<UndoableEdit> edits;

    /**
     * @param name  what the user did, as {@link UndoableEdit#name} says it
     * @param edits the edits, already done, in the order they were
     */
    public EditGroup(String name, List<UndoableEdit> edits) {
        this.name = name;
        this.edits = List.copyOf(edits);
    }

    @Override public String name() { return name; }

    @Override
    public void undo() {
        for (int i = edits.size() - 1; i >= 0; i--) edits.get(i).undo();
    }

    @Override
    public void redo() {
        for (UndoableEdit edit : edits) edit.redo();
    }
}
