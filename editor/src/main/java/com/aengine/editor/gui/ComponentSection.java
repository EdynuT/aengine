package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisTree;
import com.aengine.aegis.AegisWidgets;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.serialization.ComponentField;
import com.aengine.editor.ComponentEdit;
import com.aengine.editor.EditGroup;
import com.aengine.editor.UndoableEdit;
import com.aengine.utils.FileSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * One component's section of the Inspector: a foldout with a widget for each of its fields, made
 * from what {@link com.aengine.ecs.Editable} says of them, and a button for its menu.
 *
 * <p>Each widget remembers the component's value it shows and what it showed it as. When the
 * component's changes, the widget follows; when the widget's does, the user changed it. So a value
 * physics moves is never taken for an edit, and one the widget rounds or clamps is left alone
 * until the user changes that very number.</p>
 */
final class ComponentSection {

    /** What a spinner goes to where a field sets no limit. */
    private static final float FAR = 1_000_000.0f;
    private static final String[] AXES = { "X", "Y", "Z" }, CHANNELS = { "R", "G", "B", "A" };

    private final AegisWidgets ae;
    private final AegisLayout layout;
    private final AegisTree tree;

    final Class<?> type;
    /** The component's name without the "Component": what widgets' names are made of. */
    final String name;
    /** What the user reads: "Audio source". */
    final String title;
    /** The button that opens the component's menu. */
    final int more;

    private final int column;
    private final Row[] rows;
    /** The component as it is when just made, for its values. */
    private final Object fresh;

    /** @param fresh a component just made */
    ComponentSection(AegisWidgets ae, AegisLayout layout, AegisTree tree, int parent, String name,
                     Object fresh, List<ComponentField> fields, int menu) {
        this.ae = ae;
        this.layout = layout;
        this.tree = tree;
        this.type = fresh.getClass();
        this.name = name;
        this.title = sentence(name);
        this.fresh = fresh;

        int foldout = ae.foldout(parent, "section" + name, title);
        column = ae.foldoutColumn(foldout);
        layout.setAlignX(column, AegisLayout.Align.STRETCH);
        layout.setGap(column, 6.0f);
        layout.setAlignY(ae.foldoutHeader(foldout), AegisLayout.Align.CENTER);
        more = ae.menuButton(ae.foldoutHeader(foldout), "button" + name + "More", "");
        ae.setIcon(more, "more");
        ae.setButtonMenu(more, menu);

        int content = ae.foldoutContent(foldout);
        layout.setAlignX(content, AegisLayout.Align.STRETCH);
        layout.setGap(content, 6.0f);
        rows = new Row[fields.size()];
        for (int i = 0; i < rows.length; i++) {
            ComponentField field = fields.get(i);
            int setter = indexOf(fields, field.setBy());
            if (setter != -1) {
                VectorRow row = new VectorRow(content, named(field), field, fields.get(setter));
                rows[i] = row;
                rows[setter] = row.setter;
            } else if (!isSetter(fields, field)) {   // or it is with the one it sets
                rows[i] = row(content, field);
            }
        }
    }

    private static int indexOf(List<ComponentField> fields, String key) {
        for (int i = 0; i < fields.size(); i++) if (fields.get(i).key().equals(key)) return i;
        return -1;
    }

    private static boolean isSetter(List<ComponentField> fields, ComponentField field) {
        for (ComponentField other : fields) if (other.setBy().equals(field.key())) return true;
        return false;
    }

    /** What the names of a field's widgets are made of: "ColliderIsTrigger". */
    private String named(ComponentField field) {
        String key = field.key().replaceAll("[^A-Za-z0-9]", "");
        return name + Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }

    private Row row(int parent, ComponentField field) {
        String of = named(field);
        return switch (field.kind()) {
            case NUMBER, WHOLE_NUMBER -> new NumberRow(parent, of, field);
            case CHECK   -> new CheckRow(parent, of, field);
            case TEXT    -> new TextRow(parent, of, field);
            case CHOICE  -> new ChoiceRow(parent, of, field);
            case VECTOR3 -> new VectorRow(parent, of, field, null);
            case COLOUR  -> new ColourRow(parent, of, field);
        };
    }

    /** "AudioSource" as "Audio source". */
    static String sentence(String name) {
        String words = name.replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ");
        return words.charAt(0) + words.substring(1).toLowerCase(Locale.ROOT);
    }

    /**
     * Shows a component, or hides the section.
     *
     * @param component the component, or null if the entity has none
     * @param other     whether it is another than the one shown before
     */
    void show(Object component, boolean other) {
        layout.setHidden(column, component == null);
        if (component == null) {
            for (int n = tree.focused(); n != AegisLayout.NONE; n = layout.parent(n)) {
                if (n != column) continue;
                tree.focus(AegisLayout.NONE);   // or the keys would go to a field nobody sees
                break;
            }
            return;
        }
        for (Row row : rows) row.show(component, other);
    }

    boolean isShown() { return !layout.isHidden(column); }

    /** Whether one of its fields has focus and may hold something typed and not applied yet. */
    boolean isTyping() {
        for (Row row : rows) if (row.isTyping()) return true;
        return false;
    }

    /** Applies what the user changed since {@link #show}. */
    void apply(Registry registry, int entity, Consumer<UndoableEdit> record) {
        if (!isShown()) return;
        Object component = registry.getComponent(entity, type);
        if (component == null) return;
        for (Row row : rows) {
            Object value = row.changed(component);
            if (value == null) continue;
            boolean bare = component instanceof SpriteComponent s && !hasImage(s);
            ComponentEdit edit = ComponentEdit.set(registry, entity, type, row.field, value == NOTHING ? null : value);
            if (edit == null) continue;
            if (row instanceof CheckRow check && check.sets != null) record.accept(keeping(check.sets, component, edit, registry, entity));
            else record.accept(bare && hasImage((SpriteComponent) component) ? untinted((SpriteComponent) component, edit, registry, entity) : edit);
        }
    }

    private static boolean hasImage(SpriteComponent sprite) { return sprite.texturePath != null && !sprite.texturePath.isEmpty(); }

    /** The edit that gave a quad its image, with white too if it is still in the grey of those without one, which would darken it. */
    private UndoableEdit untinted(SpriteComponent sprite, ComponentEdit edit, Registry registry, int entity) {
        if (!sprite.color.equals(SpriteComponent.UNTEXTURED)) return edit;
        for (Row row : rows) {
            if (row.field.kind() != ComponentField.Kind.COLOUR) continue;
            return new EditGroup(edit.name(), List.of(edit, ComponentEdit.set(registry, entity, type, row.field, new Vector4f(1))));
        }
        return edit;
    }

    /** The edit of a field that sets another, which Undo then puts back too as the user had it. */
    private UndoableEdit keeping(ComponentField set, Object component, ComponentEdit edit, Registry registry, int entity) {
        Object value = set.get(component);
        return new EditGroup(edit.name(), List.of(new ComponentEdit(registry, entity, type, set, value, value), edit));
    }

    /** Gives every field the value it has in a component just made. */
    void reset(Registry registry, int entity, Consumer<UndoableEdit> record) {
        List<UndoableEdit> edits = new ArrayList<>();
        for (Row row : rows) {
            ComponentEdit edit = ComponentEdit.set(registry, entity, type, row.field, row.field.get(fresh));
            if (edit != null) edits.add(edit);
        }
        if (!edits.isEmpty()) record.accept(new EditGroup("Reset " + title.toLowerCase(Locale.ROOT), edits));
    }

    /** A text the user emptied, of a field that starts with none. */
    private static final Object NOTHING = new Object();

    // =========================================================================
    // The fields
    // =========================================================================

    private abstract static class Row {
        final ComponentField field;
        Row(ComponentField field) { this.field = field; }
        abstract void show(Object component, boolean other);
        /** The new value, or null if the user did not change it. */
        abstract Object changed(Object component);
        boolean isTyping() { return false; }
    }

    /** A number in a spinner: the component's, and what the spinner made of it. */
    private final class Number {
        final int spinner;
        private float value, shown;

        Number(int parent, String name, float min, float max, float start, float step, int decimals) {
            spinner = ae.spinner(parent, name, min, max, start, step);
            ae.setSpinnerDecimals(spinner, decimals);
            ae.setSpinnerDraggable(spinner, true);
            value = start;
            shown = ae.spinnerValue(spinner);
        }

        void show(float value, boolean other) {
            if (Float.compare(value, this.value) == 0 || !other && isTyping()) return;
            this.value = value;
            ae.setSpinnerValue(spinner, value);
            shown = ae.spinnerValue(spinner);
        }

        boolean changed() {
            if (ae.spinnerValue(spinner) == shown) return false;
            value = shown = ae.spinnerValue(spinner);
            return true;
        }

        boolean isTyping() { return tree.focused() == spinner; }
    }

    private Number number(int parent, String name, ComponentField field) {
        boolean whole = field.kind() == ComponentField.Kind.WHOLE_NUMBER;
        float min = field.isAngle() ? -180.0f : Math.max(field.min(), -FAR);
        float max = field.isAngle() ?  180.0f : Math.min(field.max(),  FAR);
        float step = whole || field.isAngle() ? 1.0f : max - min <= 1.0f ? 0.01f : 0.1f;
        Number number = new Number(parent, name, min, max, Math.clamp(0.0f, min, max), step, whole ? 0 : 3);
        if (field.isAngle()) ae.setSpinnerWraps(number.spinner, true);
        return number;
    }

    /** A row with the field's name at its left. */
    private int labelled(int parent, String of, ComponentField field) {
        int row = layout.row(parent);
        layout.setGap(row, 8.0f);
        layout.setAlignY(row, AegisLayout.Align.CENTER);
        layout.setGrow(ae.label(row, "label" + of, field.label()), 1.0f);
        return row;
    }

    private final class NumberRow extends Row {
        private final Number number;

        NumberRow(int parent, String of, ComponentField field) {
            super(field);
            number = number(labelled(parent, of, field), "spinner" + of, field);
            layout.setWidth(number.spinner, 120.0f);
        }

        @Override void show(Object component, boolean other) { number.show(field.number(component), other); }

        @Override
        Object changed(Object component) {
            if (!number.changed()) return null;
            return field.kind() == ComponentField.Kind.WHOLE_NUMBER ? (Object) Math.round(number.shown) : (Object) number.shown;
        }

        @Override boolean isTyping() { return number.isTyping(); }
    }

    private final class CheckRow extends Row {
        private final int checkbox;
        /** The field the engine sets while this is on, or null. */
        private ComponentField sets;
        private boolean shown;

        CheckRow(int parent, String of, ComponentField field) {
            super(field);
            checkbox = ae.checkbox(parent, "checkbox" + of, field.label());
        }

        @Override
        void show(Object component, boolean other) {
            shown = field.check(component);
            ae.setChecked(checkbox, shown);
        }

        @Override Object changed(Object component) { return ae.isChecked(checkbox) == shown ? null : (Object) !shown; }
    }

    private final class ChoiceRow extends Row {
        private final int combo;
        private final Object[] choices;
        private int shown;

        ChoiceRow(int parent, String of, ComponentField field) {
            super(field);
            choices = field.choices();
            combo = ae.comboBox(labelled(parent, of, field), "combo" + of);
            for (int i = 0; i < choices.length; i++) {
                String name = ComponentField.nameOf(choices[i]);
                ae.addComboItem(combo, "choice" + name.replaceAll("[^A-Za-z0-9]", ""), readable(name));
            }
            layout.setWidth(combo, 120.0f);
        }

        /** "SPHERE" as "Sphere"; "AABB", short enough to be initials, as it is. */
        private static String readable(String name) {
            String words = name.replace('_', ' ');
            if (words.length() > 4 && words.equals(words.toUpperCase(Locale.ROOT))) words = words.toLowerCase(Locale.ROOT);
            return Character.toUpperCase(words.charAt(0)) + words.substring(1);
        }

        @Override
        void show(Object component, boolean other) {
            Object value = field.get(component);
            for (int i = 0; i < choices.length; i++) {
                if (!choices[i].equals(value)) continue;
                shown = i;
                ae.setComboChosen(combo, i);
                return;
            }
            shown = ae.comboChosen(combo);   // none of them: left until the user chooses
        }

        @Override
        Object changed(Object component) {
            int chosen = ae.comboChosen(combo);
            return chosen == shown ? null : choices[chosen];
        }
    }

    private final class TextRow extends Row {
        private final int text, missing;
        /** The component's text as the field shows it: what differs from it was typed. */
        private String shown = "";

        TextRow(int parent, String of, ComponentField field) {
            super(field);
            ae.label(parent, "label" + of, field.label());
            text = ae.textField(parent, "field" + of);
            missing = ae.label(parent, "label" + of + "Missing", "There is no such file in the project");
            ae.setDim(missing, true);
            layout.setHidden(missing, true);
        }

        @Override
        void show(Object component, boolean other) {
            String value = (String) field.get(component);
            if (value == null) value = "";
            if (!other && isTyping() || value.equals(shown)) return;
            shown = value;
            ae.setText(text, value);
            boolean gone = isMissing(value);
            ae.setInvalid(text, gone);
            layout.setHidden(missing, !gone);
        }

        /** Whether the text is a path, and of no file. A text without a slash is not taken for one. */
        private static boolean isMissing(String text) {
            if (text.indexOf('/') < 0) return false;
            try {
                return !FileSystem.resolve(text).isFile();
            } catch (RuntimeException notAPath) {
                return true;
            }
        }

        @Override
        Object changed(Object component) {
            if (shown.contentEquals(ae.text(text)) || tree.focused() == text && !ae.wasActivated(text)) return null;
            String typed = ae.text(text).toString().strip();
            ae.setText(text, shown);   // show() puts the new one there, once it is the component's
            return typed.isEmpty() && field.get(fresh) == null ? NOTHING : typed;
        }

        @Override boolean isTyping() { return !shown.contentEquals(ae.text(text)); }
    }

    private final class VectorRow extends Row {
        private final Number[] axes = new Number[3];
        /** The checkbox that has the engine set the numbers, or null. */
        private final CheckRow setter;

        /** @param setBy the field of that checkbox, or null */
        VectorRow(int parent, String of, ComponentField field, ComponentField setBy) {
            super(field);
            ae.label(parent, "label" + of, field.label());
            setter = setBy == null ? null : new CheckRow(parent, named(setBy), setBy);
            if (setter != null) setter.sets = field;
            int row = layout.row(parent);
            layout.setGap(row, 4.0f);
            // Angles show Y before X: a view is turned to a side first, and then up or down.
            for (int at = 0; at < 3; at++) {
                int i = field.isAngle() && at < 2 ? 1 - at : at;
                axes[i] = number(row, "spinner" + of + AXES[i], field);
                ae.setTooltip(axes[i].spinner, AXES[i]);
                layout.setWidth(axes[i].spinner, 40.0f);   // the least; growing shares out the rest
                layout.setGrow(axes[i].spinner, 1.0f);
            }
        }

        @Override
        void show(Object component, boolean other) {
            Vector3f value = (Vector3f) field.get(component);
            boolean free = setter == null || !setter.field.check(component);
            for (int i = 0; i < 3; i++) {
                ae.setEnabled(axes[i].spinner, free);
                axes[i].show(value.get(i), other || !free);
            }
        }

        @Override
        Object changed(Object component) {
            Vector3f value = null;
            for (int i = 0; i < 3; i++) {
                if (!axes[i].changed()) continue;
                if (value == null) value = new Vector3f((Vector3f) field.get(component));   // the other axes exactly as they are
                value.setComponent(i, axes[i].shown);
            }
            return value;
        }

        @Override boolean isTyping() { return axes[0].isTyping() || axes[1].isTyping() || axes[2].isTyping(); }
    }

    /** Each channel from 0 to 255: a slider and, beside it, a spinner to type or drag the number. */
    private final class ColourRow extends Row {
        private final int[] sliders = new int[4];
        private final Number[] numbers = new Number[4];
        private final float[] slid = new float[4];

        ColourRow(int parent, String of, ComponentField field) {
            super(field);
            ae.label(parent, "label" + of, field.label());
            for (int i = 0; i < 4; i++) {
                int row = layout.row(parent);
                layout.setGap(row, 6.0f);
                layout.setAlignY(row, AegisLayout.Align.CENTER);
                layout.setWidth(ae.label(row, "label" + of + CHANNELS[i], CHANNELS[i]), 12.0f);   // the sliders start in line
                sliders[i] = ae.slider(row, "slider" + of + CHANNELS[i], 0.0f, 255.0f, 255.0f);
                ae.setSliderShowsValue(sliders[i], false);   // the spinner beside it shows the number
                layout.setGrow(sliders[i], 1.0f);
                slid[i] = ae.sliderValue(sliders[i]);
                numbers[i] = new Number(row, "spinner" + of + CHANNELS[i], 0.0f, 255.0f, 255.0f, 1.0f, 0);
                layout.setWidth(numbers[i].spinner, 64.0f);
            }
        }

        @Override
        void show(Object component, boolean other) {
            Vector4f value = (Vector4f) field.get(component);
            for (int i = 0; i < 4; i++) {
                float channel = value.get(i) * 255.0f;
                if (Float.compare(channel, numbers[i].value) == 0) continue;
                numbers[i].show(channel, other);
                slide(i, channel);
            }
        }

        private void slide(int i, float channel) {
            ae.setSliderValue(sliders[i], Math.round(channel));
            slid[i] = ae.sliderValue(sliders[i]);
        }

        @Override
        Object changed(Object component) {
            Vector4f value = null;
            for (int i = 0; i < 4; i++) {
                boolean typed = numbers[i].changed();
                if (typed) {
                    slide(i, numbers[i].shown);
                } else if (ae.sliderValue(sliders[i]) != slid[i]) {
                    slid[i] = ae.sliderValue(sliders[i]);
                    ae.setSpinnerValue(numbers[i].spinner, slid[i]);
                    if (!numbers[i].changed()) continue;   // less than a whole step
                } else {
                    continue;
                }
                if (value == null) value = new Vector4f((Vector4f) field.get(component));
                value.setComponent(i, numbers[i].shown / 255.0f);
            }
            return value;
        }

        @Override
        boolean isTyping() {
            for (Number n : numbers) if (n.isTyping()) return true;
            return false;
        }
    }
}
