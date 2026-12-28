package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisText;
import com.aengine.aegis.AegisTree;
import com.aengine.aegis.AegisWidgets;
import com.aengine.editor.InspectorEdit.Field;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The Inspector dock: the selected entity's name, position, rotation, scale and colour, each
 * shown and edited in place.
 *
 * <p>Every frame the editor hands it what the entity holds ({@link #show}); a field shows the
 * entity's value unless it has focus, so a value being typed is not overwritten, while one
 * changed elsewhere — by a drag in the viewport, by Undo — is shown at once. After the
 * interface's update, {@link #changed()} says which field the user changed, if any, and the
 * editor reads the new value and applies it, as an edit Undo can take back.</p>
 */
public final class InspectorPanel {

    /** Within this of the entity's value, a spinner is left as it shows: no rewrite every frame. */
    private static final float SAME = 0.0005f;

    private final AegisWidgets ae;
    private final AegisLayout layout;
    private final AegisTree tree;

    private final int labelNothing, content, colorSection;
    private final int fieldName;
    private final int[] position = new int[3], rotation = new int[3], scale = new int[3];
    /** Each channel, 0 to 255: a slider and, beside it, a spinner to type or drag the number. */
    private final int[] color = new int[3], colorNumber = new int[3];

    /** The entity shown, or -1; and the field the user changed this frame, or null. */
    private int entity = -1;
    private Field changed;

    InspectorPanel(AegisScreens screens, AegisWidgets ae, AegisLayout layout, AegisTree tree) {
        this.ae = ae;
        this.layout = layout;
        this.tree = tree;

        int panel = screens.columnPanel("inspector");
        layout.setPadding(panel, 8.0f);
        layout.setGap(panel, 6.0f);
        layout.setAlignX(panel, AegisLayout.Align.STRETCH);
        layout.setScrollable(panel, true);
        screens.setPanelTitle("inspector", "Inspector");

        labelNothing = ae.label(panel, "labelNothingSelected", "Nothing selected");
        ae.setDim(labelNothing, true);

        content = layout.column(panel);
        layout.setNodeName(content, "boxInspectorContent");
        layout.setGap(content, 6.0f);
        layout.setAlignX(content, AegisLayout.Align.STRETCH);

        title(ae.label(content, "labelName", "Name"));
        fieldName = ae.textField(content, "fieldName", 64);

        ae.separator(content, "separatorTransform");
        title(ae.label(content, "labelPosition", "Position"));
        vectorRow(content, "Position", position, -100_000.0f, 100_000.0f, 0.1f);
        title(ae.label(content, "labelRotation", "Rotation"));
        vectorRow(content, "Rotation", rotation, -180.0f, 180.0f, 1.0f);
        // An angle goes round: 179, 180, -179 — never stopping at an end.
        for (int spinner : rotation) ae.setSpinnerWraps(spinner, true);
        title(ae.label(content, "labelScale", "Scale"));
        vectorRow(content, "Scale", scale, 0.0f, 100_000.0f, 0.1f);

        colorSection = layout.column(content);
        layout.setNodeName(colorSection, "boxColor");
        layout.setGap(colorSection, 6.0f);
        layout.setAlignX(colorSection, AegisLayout.Align.STRETCH);
        ae.separator(colorSection, "separatorColor");
        title(ae.label(colorSection, "labelColor", "Colour"));
        String[] channels = { "R", "G", "B" };
        for (int i = 0; i < 3; i++) {
            int row = layout.row(colorSection);
            layout.setNodeName(row, "boxColor" + channels[i]);
            layout.setGap(row, 6.0f);
            layout.setAlignY(row, AegisLayout.Align.CENTER);
            ae.label(row, "labelColor" + channels[i], channels[i]);
            color[i] = ae.slider(row, "sliderColor" + channels[i], 0.0f, 255.0f, 255.0f);
            ae.setSliderShowsValue(color[i], false);   // the spinner beside it shows the number
            layout.setGrow(color[i], 1.0f);
            colorNumber[i] = ae.spinner(row, "spinnerColor" + channels[i], 0.0f, 255.0f, 255.0f, 1.0f);
            ae.setSpinnerDraggable(colorNumber[i], true);
            layout.setWidth(colorNumber[i], 64.0f);
        }

        show(-1, null, null, null, null);
    }

    private void title(int label) { ae.setTextUse(label, AegisText.TITLE); }

    /** A row of three spinners, X, Y and Z, sharing the width between them. */
    private void vectorRow(int parent, String what, int[] into, float min, float max, float step) {
        int row = layout.row(parent);
        layout.setNodeName(row, "box" + what);
        layout.setGap(row, 4.0f);
        String[] axes = { "X", "Y", "Z" };
        for (int i = 0; i < 3; i++) {
            into[i] = ae.spinner(row, "spinner" + what + axes[i], min, max, 0.0f, step);
            ae.setSpinnerDecimals(into[i], 3);
            ae.setSpinnerDraggable(into[i], true);
            ae.setTooltip(into[i], axes[i]);
            layout.setWidth(into[i], 40.0f);   // the least; growing shares out the rest
            layout.setGrow(into[i], 1.0f);
        }
    }

    /**
     * Shows an entity, or that nothing is selected. Call every frame, before the interface's
     * update.
     *
     * @param entity   the selected entity, or -1
     * @param name     its name, or null
     * @param position its position, or null for none
     * @param rotation its rotation in degrees
     * @param scale    its scale
     */
    void show(int entity, String name, Vector3f position, Vector3f rotation, Vector3f scale) {
        boolean shown = entity != -1 && position != null;
        layout.setHidden(labelNothing, shown);
        layout.setHidden(content, !shown);
        boolean other = entity != this.entity;
        this.entity = shown ? entity : -1;
        if (!shown) return;

        if (name != null && (other || !hasFocus(fieldName)) && !name.contentEquals(ae.text(fieldName))) {
            ae.setText(fieldName, name);
        }
        showVector(this.position, position, other);
        showVector(this.rotation, wrapAngles(rotation), other);
        showVector(this.scale,    scale,    other);
    }

    /**
     * Shows the entity's colour, or hides the colour section for an entity that has none.
     * Call after {@link #show}, every frame.
     *
     * @param rgba the colour, or null
     */
    void showColor(Vector4f rgba) {
        layout.setHidden(colorSection, rgba == null);
        if (rgba == null) return;
        for (int i = 0; i < 3; i++) {
            float channel = Math.round(rgba.get(i) * 255.0f);
            if (Math.abs(ae.sliderValue(color[i]) - channel) > SAME && !hasFocus(color[i])) {
                ae.setSliderValue(color[i], channel);
            }
            if (Math.abs(ae.spinnerValue(colorNumber[i]) - channel) > SAME && !hasFocus(colorNumber[i])) {
                ae.setSpinnerValue(colorNumber[i], channel);
            }
        }
    }

    private void showVector(int[] spinners, Vector3f value, boolean other) {
        for (int i = 0; i < 3; i++) {
            float v = value.get(i);
            if ((other || !hasFocus(spinners[i])) && Math.abs(ae.spinnerValue(spinners[i]) - v) > SAME) {
                ae.setSpinnerValue(spinners[i], v);
            }
        }
    }

    private boolean hasFocus(int node) { return tree.focused() == node; }

    /** Scratch for {@link #wrapAngles}. */
    private final Vector3f angles = new Vector3f();

    /**
     * Angles taken round into (-180, 180], as the rotation spinners show them — so an entity
     * turned 270 degrees, the same as -90, is not rewritten into its spinner every frame.
     */
    private Vector3f wrapAngles(Vector3f degrees) {
        for (int i = 0; i < 3; i++) {
            float back = (180.0f - degrees.get(i)) % 360.0f;
            if (back < 0.0f) back += 360.0f;
            angles.setComponent(i, 180.0f - back);
        }
        return angles;
    }

    /** Finds which field the user changed this frame. Called by the shell after the update. */
    void readChanges() {
        changed = null;
        if (entity == -1) return;
        if (ae.wasChanged(fieldName)) changed = Field.NAME;
        for (int i = 0; i < 3; i++) {
            if (ae.wasChanged(position[i])) changed = Field.POSITION;
            if (ae.wasChanged(rotation[i])) changed = Field.ROTATION;
            if (ae.wasChanged(scale[i]))    changed = Field.SCALE;
            // A channel's slider and spinner move together: the one the user changed sets the other.
            if (ae.wasChanged(color[i])) {
                ae.setSpinnerValue(colorNumber[i], Math.round(ae.sliderValue(color[i])));
                changed = Field.COLOR;
            }
            if (ae.wasChanged(colorNumber[i])) {
                ae.setSliderValue(color[i], ae.spinnerValue(colorNumber[i]));
                changed = Field.COLOR;
            }
        }
    }

    /** @return the field the user changed this frame, or null */
    public Field changed() { return changed; }

    /** @return the entity the change was made to: the one shown when it was made */
    public int entity() { return entity; }

    /** @return the name as it reads now */
    public String name() { return ae.text(fieldName).toString(); }

    /**
     * The position, rotation or scale as its spinners read now.
     *
     * @param field {@link Field#POSITION}, {@link Field#ROTATION} or {@link Field#SCALE}
     * @param dest  set to the value
     * @return {@code dest}
     */
    public Vector3f vector(Field field, Vector3f dest) {
        int[] spinners = field == Field.POSITION ? position : field == Field.ROTATION ? rotation : scale;
        return dest.set(ae.spinnerValue(spinners[0]), ae.spinnerValue(spinners[1]), ae.spinnerValue(spinners[2]));
    }

    /**
     * The colour as the sliders read now, from 0–255 back to 0–1; the alpha, which they do not
     * show, is left as it is.
     *
     * @param dest set to the colour
     * @return {@code dest}
     */
    public Vector4f color(Vector4f dest) {
        // Whole steps of 255, as the spinners show: what is typed is what is kept.
        return dest.set(Math.round(ae.sliderValue(color[0])) / 255.0f,
                        Math.round(ae.sliderValue(color[1])) / 255.0f,
                        Math.round(ae.sliderValue(color[2])) / 255.0f, dest.w);
    }
}
