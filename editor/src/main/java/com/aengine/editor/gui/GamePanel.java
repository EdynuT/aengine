package com.aengine.editor.gui;

import com.aengine.aegis.AegisActions;
import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisTree;
import com.aengine.aegis.AegisWidgets;

/**
 * The Game tab: the scene as the game's own camera sees it, whether it plays or not. Without a
 * camera in the scene it says so, and offers to create one.
 */
public final class GamePanel {

    /** The panel's name, in the layouts and the themes. */
    static final String NAME = "game";

    private final AegisScreens screens;
    private final AegisWidgets ae;
    private final AegisLayout layout;
    private final AegisTree tree;
    private final AegisActions.Action createCamera;

    private final int surface, boxNoCamera, buttonAddCamera;

    GamePanel(AegisScreens screens, AegisWidgets ae, AegisLayout layout, AegisTree tree, AegisActions.Action createCamera) {
        this.screens = screens;
        this.ae      = ae;
        this.layout  = layout;
        this.tree    = tree;
        this.createCamera = createCamera;

        int panel = screens.columnPanel(NAME);
        layout.setPadding(panel, 1.0f);   // as the scene's, for the edge that shows it has the focus
        layout.setAlignX(panel, AegisLayout.Align.STRETCH);
        screens.setPanelTitle(NAME, "Game");
        surface = ae.surface(panel, "surfaceGame");
        layout.setGrow(surface, 1.0f);

        boxNoCamera = layout.column(panel);
        layout.setGrow(boxNoCamera, 1.0f);
        layout.setGap(boxNoCamera, 8.0f);
        layout.setAlignX(boxNoCamera, AegisLayout.Align.CENTER);
        layout.setGrow(layout.box(boxNoCamera), 1.0f);
        ae.setDim(ae.label(boxNoCamera, "labelNoCamera", "The scene has no camera to show the game through."), true);
        buttonAddCamera = ae.button(boxNoCamera, "buttonAddCamera", "Create a camera");
        layout.setGrow(layout.box(boxNoCamera), 1.0f);
        showCamera(false);
    }

    /** Shows the game's image, or, without a camera to draw it through, what to do about it. */
    public void showCamera(boolean there) {
        layout.setHidden(surface, !there);
        layout.setHidden(boxNoCamera, there);
    }

    /** Shows an image drawn at {@link #width} by {@link #height}. */
    public void setImage(int texture) { ae.setSurfaceTexture(surface, texture, true); }

    /** Has something drawn over the game each frame, under menus and dialogs. */
    public void setOverlay(AegisWidgets.SurfaceOverlay overlay) { ae.setSurfaceOverlay(surface, overlay); }

    /** Call each frame, once the input is read. @return whether the button to create a camera was clicked */
    boolean update() {
        ae.setEnabled(buttonAddCamera, createCamera.isEnabled());
        return ae.wasActivated(buttonAddCamera);
    }

    /** @return whether it can be seen: open, and not behind another tab */
    public boolean isShown() { return screens.isPanelShown(NAME); }

    /** @return the image's width in interface units, as last solved */
    public float width() { return layout.width(surface); }

    /** @return the image's height in interface units, as last solved */
    public float height() { return layout.height(surface); }

    /** Gives it the focus, if it can be seen. */
    void focus() { if (isShown() && !layout.isHidden(surface)) tree.focus(surface); }

    /** @return whether it has the focus */
    public boolean isFocused() { return tree.focused() == surface; }
}
