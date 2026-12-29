package com.aengine.editor.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisWidgets;
import com.aengine.core.Keys;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import com.aengine.editor.EditorActions;
import com.aengine.editor.FakeEditor;
import com.aengine.editor.handles.Tool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Hierarchy, given scenes and worked by pointer and keys, with no window. */
class HierarchyPanelTest {

    private final Aegis aegis = Aegis.headless(8192);
    private final AegisLayout layout = aegis.layout();
    private final AegisWidgets ae = aegis.widgets();
    private final FakeEditor editor = new FakeEditor();
    private final Registry registry = new Registry();
    private HierarchyPanel panel;
    private int root, tree, filter, selected = HierarchyPanel.NONE;
    private float x, y;
    private boolean down;

    private int car, wheel, tyre, camera;

    private int entity(String name, int parent) {
        int id = registry.createEntity();
        assertTrue(EntityTree.put(registry, id, parent));
        registry.addComponent(id, new TransformComponent());
        registry.addComponent(id, new NameComponent(name));
        return id;
    }

    @BeforeEach
    void build() {
        aegis.loadFont("/fonts/IBMPlex/IBMPlexSans-Regular.ttf", 17.0f, 512, 128);
        aegis.loadIcons("/icons/icons.json", 18.0f);
        EditorActions.register(aegis.actions(), editor, editor);
        panel = new HierarchyPanel(aegis.screens(), ae, layout);
        root = find("hierarchy");
        tree = find("treeScene");
        filter = find("fieldFilter");
        car    = entity("Car", EntityTree.NONE);
        wheel  = entity("Wheel", car);
        tyre   = entity("Tyre", wheel);
        camera = entity("C\u00e2mera", EntityTree.NONE);
        frame();
        frame();
    }

    private int find(String name) {
        for (int n = 0; n < layout.nodeCount(); n++) if (name.equals(layout.nodeName(n))) return n;
        return fail("there is no " + name);
    }

    private void frame() {
        panel.show(registry, selected);
        aegis.begin(300, 400, 1);
        layout.solve(root, 0, 0, 300, 400);
        aegis.tree().update(root, x, y, down);
        ae.update(root);
        ae.draw(root);
        aegis.actions().runAsked();
        panel.readChanges();
        if (panel.chosen() != HierarchyPanel.NONE) selected = panel.chosen();
    }

    private void key(int key) {
        ae.key(key, 0, false);
        frame();
    }

    private float rowHeight() { return layout.height(tree) / rows(); }

    /** The tree as it is shown: "Car(Wheel) Camera", a closed item with "+". */
    private String shown() { return level(AegisWidgets.NO_ITEM); }

    private int rows() { return shown().split("[ (]+").length; }

    private String level(int parent) {
        StringBuilder out = new StringBuilder();
        for (int item = 0; item < items(); item++) {
            if (ae.treeItemParent(tree, item) != parent) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(ae.treeItemText(tree, item));
            boolean holds = false;
            for (int i = 0; i < items(); i++) holds |= ae.treeItemParent(tree, i) == item;
            if (holds) out.append(ae.isTreeItemExpanded(tree, item) ? "(" + level(item) + ")" : "+");
        }
        return out.toString();
    }

    private int items() { return ae.treeItemCount(tree); }

    /** The pointer in the middle of a row, past its icon. */
    private void point(int row) {
        x = layout.x(tree) + 70;
        y = layout.y(tree) + (row + 0.5f) * rowHeight();
        frame();
    }

    private void press()   { down = true;  frame(); }
    private void release() { down = false; frame(); }

    private void filter(String text) {
        aegis.tree().focus(filter);
        ae.key(Keys.A, Keys.MOD_CONTROL, false);
        ae.key(Keys.BACKSPACE, 0, false);
        text.codePoints().forEach(ae::character);
        frame();
        frame();
    }

    @Test
    void entitiesAreListedInsideTheirParents() {
        assertEquals("Car+ C\u00e2mera", shown());
        selected = tyre;
        frame();
        assertEquals("Car(Wheel(Tyre)) C\u00e2mera", shown());
        assertEquals(4, panel.count());
    }

    @Test
    void whatWasOpenStaysOpenWhenTheSceneChanges() {
        selected = tyre;
        frame();
        registry.destroyEntity(tyre);
        selected = HierarchyPanel.NONE;
        int crate = entity("Crate", EntityTree.NONE);   // under the number the tyre had
        entity("Bolt", wheel);
        entity("Lid", crate);
        frame();
        assertEquals("Car(Wheel(Bolt)) Crate+ C\u00e2mera", shown());
    }

    @Test
    void aNameChangedElsewhereShows() {
        registry.getComponent(car, NameComponent.class).name = "Truck";
        frame();
        assertEquals("Truck+ C\u00e2mera", shown());
        registry.removeComponent(car, NameComponent.class);
        frame();
        assertEquals("Entity #" + (car + 1) + "+ C\u00e2mera", shown());
    }

    @Test
    void choosingInTheTreeIsReportedOnce() {
        point(1);
        press();
        assertEquals(camera, panel.chosen());
        release();
        assertEquals(HierarchyPanel.NONE, panel.chosen());
    }

    @Test
    void choosingInTheSceneOpensTheParentsAndScrollsToIt() {
        for (int i = 0; i < 60; i++) entity("E" + i, EntityTree.NONE);
        int last = entity("Last", entity("Holder", EntityTree.NONE));
        frame();
        selected = last;
        frame();
        frame();
        frame();
        assertTrue(shown().endsWith("Holder(Last)"));
        int pane = layout.parent(tree);
        assertTrue(layout.scrollOffset(pane) > layout.scrollRange(pane) - rowHeight(), "it scrolled to the end");
        assertEquals(HierarchyPanel.NONE, panel.chosen());
    }

    /** Or the selection inside would open it again at once. */
    @Test
    void aParentCanBeClosedOverTheSelectionWhichMovesToIt() {
        selected = tyre;
        frame();
        x = layout.x(tree) + ae.style().treePaddingX + 5;   // the car's arrow
        y = layout.y(tree) + rowHeight() * 0.5f;
        frame();
        press();
        release();
        frame();
        assertEquals("Car+ C\u00e2mera", shown());
        assertEquals(car, selected);
    }

    @Test
    void theFilterShowsMatchesAndWhatHoldsThem() {
        filter("TYR");
        assertEquals("Car(Wheel(Tyre))", shown());
        filter("camera");
        assertEquals("C\u00e2mera", shown());
        filter("nothing");
        assertEquals("", shown());
        filter("e");
        registry.getComponent(camera, NameComponent.class).name = "Sun";
        frame();
        assertEquals("Car(Wheel(Tyre))", shown(), "a name changed no longer matches");
        filter("");
        assertEquals("Car+ Sun", shown(), "open and closed as before");
    }

    @Test
    void theArrowsOfWhatHasNothingLeftInsideGo() {
        registry.destroyEntity(wheel);
        frame();
        assertEquals("Car C\u00e2mera", shown());
    }

    private void drag(int from, float toY) {
        point(from);
        press();
        y = toY;
        frame();
        frame();
        release();
    }

    @Test
    void droppingOnAnEntityMovesItInside() {
        drag(1, layout.y(tree) + 5);
        assertEquals(camera, panel.moved());
        assertEquals(car, panel.movedInto());
        frame();
        assertEquals(HierarchyPanel.NONE, panel.moved());
    }

    @Test
    void droppingOnEmptyRoomTakesItOut() {
        selected = tyre;
        frame();
        frame();
        drag(2, 390);
        assertEquals(tyre, panel.moved());
        assertEquals(EntityTree.NONE, panel.movedInto());
    }

    @Test
    void droppingOnWhatIsInsideItDoesNothing() {
        selected = tyre;
        frame();
        frame();
        drag(0, layout.y(tree) + rowHeight() * 2.5f);
        assertEquals(HierarchyPanel.NONE, panel.moved());
    }

    @Test
    void aContextMenuSelectsWhatItWasOpenedOn() {
        editor.selected = true;
        point(1);
        ae.secondaryButton(true);
        frame();
        ae.secondaryButton(false);
        frame();
        assertEquals(camera, selected);
        assertTrue(ae.isMenuOpen(find("menuEntity")));
    }

    private void rename(String text) {
        panel.rename(selected);
        frame();
        frame();
        assertTrue(ae.isEditingTreeItem(tree));
        text.codePoints().forEach(ae::character);
        key(Keys.ENTER);
    }

    @Test
    void renamingGivesTheEntityAndTheName() {
        selected = tyre;
        rename("  Rubber ");
        assertEquals(tyre, panel.renamed());
        assertEquals("Rubber", panel.newName());
        frame();
        assertEquals(HierarchyPanel.NONE, panel.renamed());
    }

    @Test
    void anEmptyNameIsNotAccepted() {
        selected = car;
        rename("   ");
        assertEquals(HierarchyPanel.NONE, panel.renamed());
        assertEquals("Car+ C\u00e2mera", shown());
    }

    @Test
    void renamingWhatTheFilterHidesClearsTheFilter() {
        filter("tyre");
        selected = camera;
        rename("Eye");
        assertEquals(camera, panel.renamed());
        assertEquals("", ae.text(filter).toString());
    }

    @Test
    void aFrameWithNothingNewAllocatesNothing() {
        for (int i = 0; i < 500; i++) registry.addComponent(entity("E" + i, i % 3 == 0 ? EntityTree.NONE : car), new SpriteComponent());
        for (int i = 0; i < 3_000; i++) panel.show(registry, car);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 500; i++) panel.show(registry, car);
        assertEquals(0, (threads.getCurrentThreadAllocatedBytes() - before) / 500);
    }

    /** A key pressed and the letter it types, as a window gives them. */
    private void type(ShellKeys keys, int key, char letter) {
        keys.press(key, 0);
        keys.character(letter);
        frame();
    }

    @Test
    void aShortcutsLetterDoesNotMoveTheSelection() {
        entity("East", EntityTree.NONE);
        entity("Xylophone", EntityTree.NONE);
        ShellKeys keys = new ShellKeys(aegis, editor, editor);
        selected = car;
        frame();
        aegis.tree().focus(tree);
        type(keys, Keys.E, 'e');
        assertEquals(Tool.ROTATE, editor.tool());
        assertEquals(car, selected, "E is the tool's, and not the first letter of East");
        type(keys, Keys.X, 'x');
        assertTrue(editor.localAxes);
        assertEquals(car, selected);

        type(keys, Keys.C, 'c');
        assertEquals(camera, selected, "C is no shortcut, so it finds a name");

        aegis.tree().focus(filter);
        type(keys, Keys.E, 'e');
        assertEquals("e", ae.text(filter).toString(), "in a field it is a letter as any other");
        assertEquals(Tool.ROTATE, editor.tool());

        editor.holding = true;
        type(keys, Keys.A, 'a');
        editor.holding = false;
        editor.playing = editor.gameFocused = true;
        type(keys, Keys.A, 'a');
        assertEquals("e", ae.text(filter).toString(), "while something is held it is nobody's, and then the game's");
    }
}
