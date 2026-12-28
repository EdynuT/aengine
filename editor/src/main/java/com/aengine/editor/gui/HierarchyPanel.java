package com.aengine.editor.gui;

import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisWidgets;
import com.aengine.ecs.EntityOrder;
import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.AudioSourceComponent;
import com.aengine.ecs.components.CameraComponent;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.NameComponent;
import com.aengine.ecs.components.SpriteComponent;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The Hierarchy: the scene's entities, those inside others under them, to choose, rename, and
 * drag into one another; a filter, and what can be created.
 *
 * <p>It changes nothing in the scene. {@link #show} gives it the scene before the frame; after
 * it, {@link #chosen}, {@link #renamed} and {@link #moved} say what the user asked.</p>
 */
public final class HierarchyPanel {

    /** No entity: nothing was chosen, renamed or moved. */
    public static final int NONE = EntityTree.NONE;

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");

    private final AegisWidgets ae;
    private final AegisLayout layout;
    private final int tree, fieldFilter;

    private final EntityOrder order = new EntityOrder();

    /** What the tree was built from, by place in the order: built again only when one of these changes. */
    private int[] shownEntity = new int[64], shownDepth = new int[64];
    private String[] shownName = new String[64];
    private int shownCount = -1;
    private String filter = "";
    private boolean filterChanged;

    /** The tree's item for an entity, by its number, and whether it was open; the entity of an item. */
    private int[] itemOf = new int[64];
    private boolean[] open = new boolean[64];
    private int[] entityOf = new int[64];

    private int selected = NONE;
    private int toRename = NONE;

    private int chosen = NONE, renamed = NONE, moved = NONE, movedInto = NONE;
    private String newName;

    HierarchyPanel(AegisScreens screens, AegisWidgets ae, AegisLayout layout) {
        this.ae = ae;
        this.layout = layout;
        int panel = screens.columnPanel("hierarchy");
        layout.setPadding(panel, 4.0f);
        layout.setGap(panel, 4.0f);
        layout.setAlignX(panel, AegisLayout.Align.STRETCH);
        screens.setPanelTitle("hierarchy", "Hierarchy");

        int top = layout.row(panel);
        layout.setGap(top, 4.0f);
        layout.setAlignY(top, AegisLayout.Align.CENTER);
        int create = ae.menuButton(top, "buttonCreate", "");
        ae.setIcon(create, "add");
        ae.setTooltip(create, "Create an entity");
        int menuCreate = ae.contextMenu("menuCreateEntity");
        ae.actionItem(menuCreate, "menuItemEmpty", "create.empty");
        ae.actionItem(menuCreate, "menuItemChild", "create.child");
        ae.actionItem(menuCreate, "menuItemCube", "create.cube");
        ae.actionItem(menuCreate, "menuItemQuad", "create.quad");
        ae.actionItem(menuCreate, "menuItemCamera", "create.camera");
        ae.setButtonMenu(create, menuCreate);
        fieldFilter = ae.textField(top, "fieldFilter", 64);
        ae.setPlaceholder(fieldFilter, "Filter");
        layout.setGrow(fieldFilter, 1.0f);

        int pane = layout.column(panel);
        layout.setAlignX(pane, AegisLayout.Align.STRETCH);
        layout.setScrollable(pane, true);
        layout.setGrow(pane, 1.0f);
        ae.setContextMenu(pane, menuCreate);
        tree = ae.treeView(pane, "treeScene");
        ae.setTreeRenamable(tree);
        ae.setTreeDraggable(tree, true);
        int menuEntity = ae.contextMenu("menuEntity");
        ae.actionItem(menuEntity, "menuItemRename", "edit.rename");
        ae.actionItem(menuEntity, "menuItemDuplicate", "edit.duplicate");
        ae.actionItem(menuEntity, "menuItemDelete", "edit.delete");
        ae.separator(menuEntity, "separatorEntity");
        ae.actionItem(menuEntity, "menuItemChild", "create.child");
        ae.actionItem(menuEntity, "menuItemTakeOut", "edit.takeOut");
        ae.setContextMenu(tree, menuEntity);
    }

    /**
     * Shows the scene, and which entity is selected. Call every frame, before the interface's:
     * the tree is built again only when an entity, its place, or the filter changed.
     *
     * @param selected the selected entity, or {@link #NONE}
     */
    public void show(Registry registry, int selected) {
        order.update(registry);
        boolean rebuilt = isChanged(registry);
        if (rebuilt) build(registry);
        else for (int i = 0; i < shownCount; i++) icon(registry, shownEntity[i]);

        if (rebuilt || selected != this.selected) {
            int item = itemOf(selected);
            ae.selectTreeItem(tree, item);
            if (selected != this.selected && item != AegisWidgets.NO_ITEM) ae.scrollToTreeItem(tree, item);
            this.selected = selected;
        }
        // Asked for before the panel was open, or the entity in the tree: once both are.
        if (toRename != NONE && layout.width(tree) > 0.0f) {
            int item = itemOf(toRename);
            if (item != AegisWidgets.NO_ITEM) ae.editTreeItem(tree, item);
            toRename = NONE;
        }
    }

    /** @return how many entities the scene has */
    public int count() { return order.size(); }

    /** Puts the cursor in an entity's name, with the filter cleared if it hides the entity. */
    public void rename(int entity) {
        if (itemOf(entity) == AegisWidgets.NO_ITEM) {
            ae.setText(fieldFilter, "");
            setFilter("");
        }
        toRename = entity;
    }

    /** What the user did, read after the interface's frame. */
    void readChanges() {
        chosen = renamed = moved = movedInto = NONE;
        newName = null;
        if (ae.wasChanged(fieldFilter)) setFilter(ae.text(fieldFilter).toString());

        // Closing an item with the selection inside moves it to the item, which is a choice too.
        int item = ae.selectedTreeItem(tree);
        int entity = item == AegisWidgets.NO_ITEM ? NONE : entityOf[item];
        if (entity != NONE && entity != selected) chosen = selected = entity;

        if (ae.wasTreeItemRenamed(tree) && item != AegisWidgets.NO_ITEM) {
            String name = ae.treeItemNewText(tree).strip();
            if (!name.isEmpty()) {
                renamed = entityOf[item];
                newName = name;
            }
        }
        if (ae.wasTreeItemDropped(tree)) {
            int dropped = ae.droppedTreeItem(tree), target = ae.treeDropTarget(tree);
            boolean insideItself = false;
            for (int up = target; up != AegisWidgets.NO_ITEM; up = ae.treeItemParent(tree, up)) insideItself |= up == dropped;
            if (!insideItself) {
                moved = entityOf[dropped];
                movedInto = target == AegisWidgets.NO_ITEM ? NONE : entityOf[target];
            }
        }
    }

    /** @return the entity chosen this frame, or {@link #NONE} */
    public int chosen() { return chosen; }

    /** @return the entity given another name this frame, {@link #newName}, or {@link #NONE} */
    public int renamed() { return renamed; }

    /** @return the name given, never blank */
    public String newName() { return newName; }

    /** @return the entity dragged this frame into {@link #movedInto}, or {@link #NONE} */
    public int moved() { return moved; }

    /** @return the entity it was dropped on, or {@link #NONE} for the room below them all */
    public int movedInto() { return movedInto; }

    // -------------------------------------------------------------------------------------

    private void setFilter(String text) {
        String wanted = plain(text);
        if (wanted.equals(filter)) return;
        if (filter.isEmpty()) keepOpen();   // with a filter all are open: what was before is what counts
        filter = wanted;
        filterChanged = true;
    }

    /** Without case and accents, so "camera" finds "Câmera". */
    private static String plain(String text) {
        return ACCENTS.matcher(Normalizer.normalize(text.strip(), Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static String nameOf(Registry registry, int entity) {
        NameComponent n = registry.getComponent(entity, NameComponent.class);
        return n == null || n.name == null ? "" : n.name;   // one a script made while playing
    }

    private boolean isChanged(Registry registry) {
        if (filterChanged || order.size() != shownCount) return true;
        for (int i = 0; i < shownCount; i++) {
            if (order.get(i) != shownEntity[i] || order.depth(i) != shownDepth[i]) return true;
        }
        // A name changed is only written, unless it can change what the filter shows.
        for (int i = 0; i < shownCount; i++) {
            String name = nameOf(registry, shownEntity[i]);
            if (name.equals(shownName[i])) continue;
            if (!filter.isEmpty()) return true;
            shownName[i] = name;
            ae.setTreeItemText(tree, itemOf[shownEntity[i]], label(name, shownEntity[i]));
        }
        return false;
    }

    private static String label(String name, int entity) { return name.isEmpty() ? "Entity #" + (entity + 1) : name; }

    private int itemOf(int entity) {
        return entity < 0 || entity >= itemOf.length ? AegisWidgets.NO_ITEM : itemOf[entity];
    }

    /** Remembers which entities are open, by their number: the items are about to be others. */
    private void keepOpen() {
        for (int entity = 0; entity < itemOf.length; entity++) {
            if (itemOf[entity] != AegisWidgets.NO_ITEM) open[entity] = ae.isTreeItemExpanded(tree, itemOf[entity]);
        }
    }

    private void build(Registry registry) {
        if (shownCount >= 0 && filter.isEmpty() && !filterChanged) keepOpen();
        filterChanged = false;
        int count = order.size(), highest = 0;
        for (int i = 0; i < count; i++) highest = Math.max(highest, order.get(i));
        if (count > shownEntity.length) {
            shownEntity = new int[count * 2];
            shownDepth  = new int[count * 2];
            shownName   = new String[count * 2];
            entityOf    = new int[count * 2];
        }
        if (highest >= itemOf.length) {
            itemOf = new int[highest * 2];
            open = Arrays.copyOf(open, highest * 2);
        }
        Arrays.fill(itemOf, AegisWidgets.NO_ITEM);
        Arrays.fill(shownName, null);   // let the strings go
        shownCount = count;
        for (int i = 0; i < count; i++) {
            shownEntity[i] = order.get(i);
            shownDepth[i]  = order.depth(i);
            shownName[i]   = nameOf(registry, order.get(i));
        }

        // With a filter: what matches, and what holds it. From the last up, each holder comes after what it holds.
        boolean[] shown = new boolean[count];
        int depthWanted = -1;
        for (int i = count - 1; i >= 0; i--) {
            boolean holds = shownDepth[i] < depthWanted;
            shown[i] = holds || filter.isEmpty() || plain(label(shownName[i], shownEntity[i])).contains(filter);
            if (shown[i]) depthWanted = shownDepth[i];
            if (depthWanted == 0) depthWanted = -1;
        }

        ae.clearTreeItems(tree);
        int[] above = new int[EntityTree.DEEPEST + 1];
        for (int i = 0; i < count; i++) {
            if (!shown[i]) continue;
            int entity = shownEntity[i], depth = shownDepth[i];
            int item = ae.addTreeItem(tree, depth == 0 ? AegisWidgets.NO_ITEM : above[depth - 1], label(shownName[i], entity));
            above[depth] = item;
            itemOf[entity] = item;
            entityOf[item] = entity;
            icon(registry, entity);
        }
        for (int i = 0; i < count; i++) {
            int item = itemOf[shownEntity[i]];
            if (item != AegisWidgets.NO_ITEM && (!filter.isEmpty() || open[shownEntity[i]])) ae.setTreeItemExpanded(tree, item, true);
        }
    }

    private void icon(Registry registry, int entity) {
        int item = itemOf[entity];
        if (item == AegisWidgets.NO_ITEM) return;
        ae.setTreeItemIcon(tree, item, registry.hasComponent(entity, MeshComponent.class) ? "cube"
            : registry.hasComponent(entity, SpriteComponent.class) ? "quad"
            : registry.hasComponent(entity, CameraComponent.class) ? "camera"
            : registry.hasComponent(entity, AudioSourceComponent.class) ? "sound" : "entity");
    }
}
