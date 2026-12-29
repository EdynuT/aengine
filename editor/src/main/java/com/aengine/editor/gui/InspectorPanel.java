package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisText;
import com.aengine.aegis.AegisTree;
import com.aengine.aegis.AegisWidgets;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.UnknownComponents;
import com.aengine.ecs.serialization.ComponentField;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.editor.ComponentEdit;
import com.aengine.editor.ComponentLifeEdit;
import com.aengine.editor.UndoableEdit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Inspector dock: the selected entity's name, and a section for each of its components, whose
 * fields are shown and edited in place. A menu adds the components it has not, and each section's
 * own removes that one or puts its values back.
 *
 * <p>The sections come from the {@link ComponentRegistry}, not from code here: a component someone
 * registers has one. They are all made as the editor starts and then shown or hidden, so a theme
 * and a locale find every widget whatever is selected.</p>
 *
 * <p>Every frame the editor hands it the entity ({@link #show}), and after the interface's update
 * has it apply what the user did ({@link #apply}). A number being typed is not overwritten, while a
 * value changed elsewhere — by a drag in the viewport, by Undo, by physics — is shown at once.</p>
 */
public final class InspectorPanel {

    static final int NONE = -1;

    private final AegisWidgets ae;
    private final AegisLayout layout;
    private final AegisTree tree;

    private final int labelNothing, content, labelName, fieldName;
    private final int labelUnknown;
    private final int[] unknownNames = new int[4];
    private final int buttonAdd, menuComponent, itemReset, itemRemove;
    private final ComponentField name;
    private final ComponentSection[] sections;
    /** For each registered component, its item in the Add menu; the name's comes first. */
    private final Class<?>[] types;
    private final int[] addItems;

    private int entity = NONE;
    private boolean playing;
    private String nameShown = "";
    private UnknownComponents unknown;
    private int unknownCount = -1;
    /** The section whose menu is open, or was last. */
    private ComponentSection menuOf;

    InspectorPanel(AegisScreens screens, AegisWidgets ae, AegisLayout layout, AegisTree tree, ComponentRegistry components) {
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
        layout.setGap(content, 6.0f);
        layout.setAlignX(content, AegisLayout.Align.STRETCH);

        labelName = ae.label(content, "labelName", "Name");
        ae.setTextUse(labelName, AegisText.TITLE);
        fieldName = ae.textField(content, "fieldName");
        name = components.fields(NameComponent.class).getFirst();

        menuComponent = ae.contextMenu("menuComponent");
        itemReset  = ae.menuItem(menuComponent, "menuItemReset", "Reset its values");
        itemRemove = ae.menuItem(menuComponent, "menuItemRemove", "Remove from the entity");
        int menuAdd = ae.contextMenu("menuAddComponent");

        List<Class<?>> registered = components.types();
        types = registered.toArray(new Class<?>[0]);
        addItems = new int[types.length];
        sections = new ComponentSection[types.length];   // the name's stays null: it has the field above
        for (int i = 0; i < types.length; i++) {
            String name = shortName(types, i);
            addItems[i] = ae.menuItem(menuAdd, "menuItem" + name, ComponentSection.sentence(name));
            if (types[i] == NameComponent.class) continue;
            sections[i] = new ComponentSection(ae, layout, tree, content, name,
                components.create(types[i]), components.fields(types[i]), menuComponent);
        }

        labelUnknown = ae.label(content, "labelUnknown", "Not known to the engine, kept as it is:");
        ae.setDim(labelUnknown, true);
        for (int i = 0; i < unknownNames.length; i++) {
            unknownNames[i] = ae.label(content, "labelUnknownName" + (i + 1), "");
            ae.setLabel(unknownNames[i], " ");   // code's text from the start: nothing for a locale to translate
        }

        ae.separator(content, "separatorAdd");
        buttonAdd = ae.menuButton(content, "buttonAddComponent", "Add component");
        ae.setButtonMenu(buttonAdd, menuAdd);

        layout.setHidden(content, true);
    }

    /** "AudioSourceComponent" as "AudioSource", unless another component would have that name too. */
    private static String shortName(Class<?>[] types, int index) {
        String name = types[index].getSimpleName(), cut = name.replaceAll("(?<=.)Component$", "");
        for (int i = 0; i < types.length; i++) {
            if (i != index && types[i].getSimpleName().replaceAll("(?<=.)Component$", "").equals(cut)) return name;
        }
        return cut;
    }

    /**
     * Shows an entity. Call it every frame before the interface's update, with the lock the
     * registry is changed under.
     *
     * @param entity  the entity, or {@link #NONE}
     * @param playing whether the game runs: its values can be changed, its components stay
     */
    public void show(Registry registry, int entity, boolean playing) {
        // Another entity, with something typed for the one shown: focus leaves the field, which
        // takes what was typed, and the other is shown from the next frame.
        if (entity != this.entity && isTyping()) {
            tree.focus(AegisLayout.NONE);
            entity = this.entity;
        }
        boolean other = entity != this.entity;
        this.entity  = entity;
        this.playing = playing;
        layout.setHidden(labelNothing, entity != NONE);
        layout.setHidden(content, entity == NONE);
        if (entity == NONE) return;

        NameComponent named = registry.getComponent(entity, NameComponent.class);
        layout.setHidden(labelName, named == null);
        layout.setHidden(fieldName, named == null);
        if (named != null) {
            String is = named.name == null ? "" : named.name;
            if ((other || !isTypingName()) && !is.equals(nameShown)) {
                nameShown = is;
                ae.setText(fieldName, is);
            }
        }

        boolean lacks = false;
        for (int i = 0; i < types.length; i++) {
            Object component = registry.getComponent(entity, types[i]);
            layout.setHidden(addItems[i], component != null);
            lacks |= component == null;
            if (sections[i] == null) continue;
            sections[i].show(component, other);
            ae.setEnabled(sections[i].more, !playing);
        }
        ae.setEnabled(buttonAdd, lacks && !playing);
        showUnknown(registry.getComponent(entity, UnknownComponents.class));
    }

    private void showUnknown(UnknownComponents unknown) {
        int count = unknown == null ? 0 : unknown.data.size();
        layout.setHidden(labelUnknown, count == 0);
        if (unknown == this.unknown && count == unknownCount) return;
        this.unknown = unknown;
        unknownCount = count;
        List<String> names = unknown == null ? List.of() : names(unknown);
        for (int i = 0; i < unknownNames.length; i++) {
            layout.setHidden(unknownNames[i], i >= names.size());
            if (i >= names.size()) continue;
            boolean more = i == unknownNames.length - 1 && names.size() > unknownNames.length;
            ae.setLabel(unknownNames[i], more ? "+ " + (names.size() - i) : names.get(i));
        }
    }

    /** The components it keeps, and, of those the engine knows, the fields: "MeshComponent.glow". */
    List<String> names(UnknownComponents unknown) {
        List<String> names = new ArrayList<>();
        for (var e : unknown.data.entrySet()) {
            boolean known = false;
            for (Class<?> type : types) known |= type.getSimpleName().equals(e.getKey());
            if (known && e.getValue().isJsonObject()) {
                for (String field : e.getValue().getAsJsonObject().keySet()) names.add(e.getKey() + "." + field);
            } else {
                names.add(e.getKey());
            }
        }
        return names;
    }

    private boolean isTypingName() { return !nameShown.contentEquals(ae.text(fieldName)); }

    private boolean isTyping() {
        if (entity == NONE) return false;
        if (isTypingName()) return true;
        for (ComponentSection s : sections) if (s != null && s.isShown() && s.isTyping()) return true;
        return false;
    }

    /** Call it after the interface's update and before it is drawn: makes an open menu fit its section. */
    void readChanges() {
        if (!ae.isMenuOpen(menuComponent)) return;
        for (ComponentSection s : sections) if (s != null && s.more == ae.contextTarget()) menuOf = s;
        ae.setEnabled(itemRemove, ComponentLifeEdit.isRemovable(menuOf.type));
    }

    /**
     * Applies what the user did in the last update to the entity shown: values changed, a
     * component added, removed or put back as it starts. Call it after the frame, with the lock
     * the registry is changed under.
     *
     * @param record given each edit, already done
     */
    public void apply(Registry registry, Consumer<UndoableEdit> record) {
        if (entity == NONE) return;
        applyName(registry, record);
        for (ComponentSection s : sections) if (s != null) s.apply(registry, entity, record);
        if (playing) return;

        if (menuOf != null && ae.wasActivated(itemReset)) menuOf.reset(registry, entity, record);
        if (menuOf != null && ae.wasActivated(itemRemove)) give(record, ComponentLifeEdit.remove(registry, entity, menuOf.type));
        for (int i = 0; i < types.length; i++) {
            if (ae.wasActivated(addItems[i])) give(record, ComponentLifeEdit.add(registry, entity, types[i]));
        }
    }

    private void applyName(Registry registry, Consumer<UndoableEdit> record) {
        if (!isTypingName() || tree.focused() == fieldName && !ae.wasActivated(fieldName)) return;
        String typed = ae.text(fieldName).toString().strip();
        ae.setText(fieldName, nameShown);   // show() puts the new one there; an empty one is not taken
        if (!typed.isEmpty()) give(record, ComponentEdit.set(registry, entity, NameComponent.class, name, typed));
    }

    private static void give(Consumer<UndoableEdit> record, UndoableEdit edit) {
        if (edit != null) record.accept(edit);
    }
}
