package com.aengine.aegis;

import com.aengine.core.Keys;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Step 3g-6: the tree, worked by pointer and keyboard. */
class AegisTreeViewTest {

    private final TestShell    shell  = new TestShell();
    private final AegisLayout  layout = shell.layout;
    private final AegisWidgets ae     = shell.ae;

    private int treeScene, world, camera, lights, sun, fill, player;

    /**
     * World            (open)
     *   Main Camera
     *   Lights         (closed)
     *     Sun
     *     Fill light
     * Player
     */
    private void build() {
        treeScene = ae.treeView(shell.root, "treeScene");
        world  = ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "World");
        camera = ae.addTreeItem(treeScene, world, "Main Camera");
        lights = ae.addTreeItem(treeScene, world, "Lights");
        sun    = ae.addTreeItem(treeScene, lights, "Sun");
        fill   = ae.addTreeItem(treeScene, lights, "Fill light");
        player = ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "Player");
        ae.setTreeItemExpanded(treeScene, world, true);
        shell.frame();
    }

    private float rowHeight() {
        AegisStyle style = ae.style();
        return shell.aegis.lineHeight() + style.treePaddingY * 2.0f;
    }

    /** The pointer on a row, at an x from the tree's left. */
    private void pressRow(int row, float x) {
        shell.pointerAt(layout.x(treeScene) + x, layout.y(treeScene) + row * rowHeight() + 3.0f);
        shell.frame();
        shell.press();
        shell.frame();
        shell.release();
        shell.frame();
    }

    @Test
    void itAsksForTheRowsShownAndGrowsAsItemsOpen() {
        build();
        assertEquals(4 * rowHeight(), layout.height(treeScene), "World, Main Camera, Lights, Player");
        ae.setTreeItemExpanded(treeScene, lights, true);
        shell.frame();
        assertEquals(6 * rowHeight(), layout.height(treeScene));
    }

    @Test
    void aPressSelectsAndOnTheArrowOpens() {
        build();
        pressRow(2, 80.0f);                                    // Lights' text
        assertEquals(lights, ae.selectedTreeItem(treeScene));
        assertFalse(ae.isTreeItemExpanded(treeScene, lights));

        float arrow = ae.style().treePaddingX + ae.style().treeIndent + 4.0f;   // level 1's arrow
        pressRow(2, arrow);
        assertTrue(ae.isTreeItemExpanded(treeScene, lights));
        shell.frame();
        assertEquals(6 * rowHeight(), layout.height(treeScene));
    }

    @Test
    void aDoubleClickOpensAndActivates() {
        build();
        shell.pointerAt(layout.x(treeScene) + 80.0f, layout.y(treeScene) + 2 * rowHeight() + 3.0f);
        shell.frame();
        shell.press();
        shell.frame();
        assertTrue(ae.wasChanged(treeScene));
        shell.release();
        shell.frame();
        shell.waitMillis(200);
        shell.press();
        shell.frame();
        assertTrue(ae.isTreeItemExpanded(treeScene, lights));
        assertTrue(ae.wasActivated(treeScene));
        shell.release();
        shell.frame();

        shell.waitMillis(900);                                  // too slow: two single clicks
        shell.press();
        shell.frame();
        shell.release();
        shell.frame();
        shell.waitMillis(900);
        shell.press();
        shell.frame();
        assertTrue(ae.isTreeItemExpanded(treeScene, lights));
        assertFalse(ae.wasActivated(treeScene));
    }

    @Test
    void theArrowKeysWalkOpenAndClose() {
        build();
        shell.tab();
        assertEquals(treeScene, shell.tree.focused());

        shell.key(Keys.DOWN);
        assertEquals(world, ae.selectedTreeItem(treeScene), "nothing selected: the first key starts at the top");
        shell.key(Keys.DOWN);
        assertEquals(camera, ae.selectedTreeItem(treeScene));
        shell.key(Keys.DOWN);
        assertEquals(lights, ae.selectedTreeItem(treeScene));

        shell.key(Keys.RIGHT);
        assertTrue(ae.isTreeItemExpanded(treeScene, lights), "Right opens a closed item");
        assertEquals(lights, ae.selectedTreeItem(treeScene));
        shell.key(Keys.RIGHT);
        assertEquals(sun, ae.selectedTreeItem(treeScene), "and then goes to its first child");

        shell.key(Keys.LEFT);
        assertEquals(lights, ae.selectedTreeItem(treeScene), "Left goes to the parent");
        shell.key(Keys.LEFT);
        assertFalse(ae.isTreeItemExpanded(treeScene, lights), "then closes it");

        shell.key(Keys.END);
        assertEquals(player, ae.selectedTreeItem(treeScene));
        shell.key(Keys.HOME);
        assertEquals(world, ae.selectedTreeItem(treeScene));
        shell.key(Keys.UP);
        assertEquals(world, ae.selectedTreeItem(treeScene), "stops at the top");

        shell.key(Keys.ENTER);
        assertTrue(ae.wasActivated(treeScene));
    }

    @Test
    void closingAnItemMovesTheSelectionOutOfIt() {
        build();
        ae.selectTreeItem(treeScene, fill);
        assertTrue(ae.isTreeItemExpanded(treeScene, lights), "selecting from code shows the item");
        ae.setTreeItemExpanded(treeScene, world, false);
        assertEquals(world, ae.selectedTreeItem(treeScene));
        shell.frame();
        assertFalse(ae.wasChanged(treeScene));
    }

    @Test
    void typingALetterGoesToTheNextItemStartingWithIt() {
        build();
        ae.setTreeItemExpanded(treeScene, lights, true);
        shell.tab();
        shell.type("p");
        assertEquals(player, ae.selectedTreeItem(treeScene));
        shell.type("L");
        assertEquals(lights, ae.selectedTreeItem(treeScene), "around from the top, either case");
    }

    @Test
    void inAScrollingColumnTheSelectionIsKeptInView() {
        int pane = layout.column(shell.root);
        layout.setSize(pane, 300.0f, 80.0f);
        layout.setScrollable(pane, true);
        treeScene = ae.treeView(pane, "treeScene");
        int last = AegisWidgets.NO_ITEM;
        for (int i = 0; i < 30; i++) last = ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "Entity " + i);
        shell.frame();
        shell.tab();
        shell.key(Keys.END);
        assertEquals(last, ae.selectedTreeItem(treeScene));
        float rowTop = layout.y(treeScene) + 29 * rowHeight();
        assertTrue(rowTop + rowHeight() <= layout.y(pane) + layout.height(pane) + 0.5f, "the last row is in view");
        assertDoesNotThrow(shell::draw);
    }

    @Test
    void anItemCanBeRenamedInPlace() {
        build();
        ae.selectTreeItem(treeScene, camera);
        ae.setTreeItemText(treeScene, camera, "Editor Camera");
        shell.frame();
        assertEquals("Editor Camera", ae.treeItemText(treeScene, camera));
        assertEquals(camera, ae.selectedTreeItem(treeScene), "still selected");
        assertEquals(world, ae.treeItemParent(treeScene, camera), "still where it was");
    }

    @Test
    void clearingEmptiesTheTreeAndItCanBeFilledAgain() {
        build();
        ae.selectTreeItem(treeScene, sun);
        ae.clearTreeItems(treeScene);
        shell.frame();
        assertEquals(AegisWidgets.NO_ITEM, ae.selectedTreeItem(treeScene), "nothing selected");
        assertEquals(rowHeight(), layout.height(treeScene), "no rows: an empty tree keeps one row's height");

        int cube = ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "Cube #1");
        int quad = ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "Quad #2");
        shell.frame();
        assertEquals(0, cube, "numbering starts again");
        assertEquals("Quad #2", ae.treeItemText(treeScene, quad));
        assertEquals(2 * rowHeight(), layout.height(treeScene));
        pressRow(1, 20.0f);
        assertEquals(quad, ae.selectedTreeItem(treeScene), "the new items take the pointer");
    }

    // --- renaming ---

    private int fieldOver() { return shell.tree.focused(); }

    private void type(String text) { text.codePoints().forEach(ae::character); }

    private void rename(int item) {
        ae.setTreeRenamable(treeScene);
        ae.editTreeItem(treeScene, item);
        shell.frame();
    }

    @Test
    void theTextIsSelectedAndEnterTakesWhatIsTyped() {
        build();
        rename(player);
        assertTrue(ae.isEditingTreeItem(treeScene));
        assertEquals("Player", ae.text(fieldOver()).toString());
        assertEquals(0, ae.selectionStart(fieldOver()));
        assertEquals(6, ae.selectionEnd(fieldOver()));
        assertEquals(player, ae.selectedTreeItem(treeScene));
        type("Hero");
        shell.frame();
        assertFalse(ae.wasTreeItemRenamed(treeScene));
        ae.key(Keys.ENTER, 0, false);
        shell.frame();
        assertTrue(ae.wasTreeItemRenamed(treeScene));
        assertEquals("Hero", ae.treeItemNewText(treeScene));
        assertFalse(ae.wasActivated(treeScene), "the Enter was the field's");
        assertEquals(treeScene, shell.tree.focused());
        shell.frame();
        assertFalse(ae.wasTreeItemRenamed(treeScene));
        assertFalse(ae.isEditingTreeItem(treeScene));
    }

    @Test
    void escapeGivesUp() {
        build();
        rename(player);
        type("Hero");
        ae.key(Keys.ESCAPE, 0, false);
        shell.frame();
        assertFalse(ae.wasTreeItemRenamed(treeScene));
        assertFalse(ae.isAnyOverlayOpen());
        assertEquals(treeScene, shell.tree.focused());
    }

    @Test
    void leavingTheFieldTakesTheTextAndTheSameTextIsNoChange() {
        build();
        rename(player);
        type("Hero");
        shell.pointerAt(400.0f, 500.0f);
        shell.press();
        shell.frame();
        assertEquals("Hero", ae.treeItemNewText(treeScene));
        shell.release();
        shell.frame();

        rename(player);
        type("Player");
        ae.key(Keys.TAB, 0, false);
        shell.frame();
        shell.frame();
        assertFalse(ae.wasTreeItemRenamed(treeScene));
        assertFalse(ae.isAnyOverlayOpen());
    }

    @Test
    void aLetterTypedWhileRenamingDoesNotMoveTheSelection() {
        build();
        rename(player);
        type("M");
        ae.key(Keys.UP, 0, false);
        shell.frame();
        assertEquals(player, ae.selectedTreeItem(treeScene));
    }

    @Test
    void theFieldFollowsItsItemAsItScrolls() {
        int pane = layout.column(shell.root);
        layout.setHeight(pane, 100.0f);
        layout.setScrollable(pane, true);
        treeScene = ae.treeView(pane, "treeScene");
        for (int i = 0; i < 40; i++) ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "Item " + i);
        shell.frame();
        rename(2);
        int popup = layout.parent(fieldOver());
        shell.frame();
        float y = layout.y(popup);
        layout.setScrollOffset(pane, 10.0f);
        shell.frame();
        shell.frame();
        assertEquals(y - 10.0f, layout.y(popup), 1.0f);
        layout.setScrollOffset(pane, 400.0f);
        shell.frame();
        shell.frame();
        assertFalse(ae.isEditingTreeItem(treeScene), "out of sight it ends");
    }

    @Test
    void clearingTheTreeEndsTheRenaming() {
        build();
        rename(player);
        type("Hero");
        ae.clearTreeItems(treeScene);
        shell.frame();
        assertFalse(ae.isEditingTreeItem(treeScene));
        assertFalse(ae.wasTreeItemRenamed(treeScene));
    }

    // --- dragging ---

    private void pointAtRow(float row) { shell.pointerAt(layout.x(treeScene) + 90.0f, layout.y(treeScene) + row * rowHeight()); }

    private void startDrag(float row) {
        ae.setTreeDraggable(treeScene, true);
        pointAtRow(row);
        shell.frame();
        shell.press();
        shell.frame();
    }

    @Test
    void anItemIsDroppedOnAnother() {
        build();
        startDrag(3.5f);   // Player
        pointAtRow(1.5f);  // Main Camera
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene));
        shell.release();
        shell.frame();
        assertTrue(ae.wasTreeItemDropped(treeScene));
        assertEquals(player, ae.droppedTreeItem(treeScene));
        assertEquals(camera, ae.treeDropTarget(treeScene));
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene), "once");
    }

    @Test
    void aPressThatMovesLessThanFourPixelsIsAClick() {
        build();
        startDrag(1.02f);
        pointAtRow(0.98f);
        shell.frame();
        shell.release();
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene));
        assertEquals(camera, ae.selectedTreeItem(treeScene));
    }

    @Test
    void droppedOnItselfOrOutsideNothingHappens() {
        build();
        startDrag(3.1f);
        pointAtRow(3.9f);
        shell.frame();
        shell.release();
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene));
        startDrag(3.1f);
        shell.pointerAt(790.0f, 590.0f);
        shell.frame();
        shell.release();
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene));
    }

    @Test
    void theRoomBelowTheItemsIsAPlaceToDrop() {
        int pane = layout.column(shell.root);
        layout.setHeight(pane, 300.0f);
        layout.setScrollable(pane, true);
        treeScene = ae.treeView(pane, "treeScene");
        int only = ae.addTreeItem(treeScene, AegisWidgets.NO_ITEM, "Only");
        shell.frame();
        ae.setTreeDraggable(treeScene, true);
        shell.pointerAt(layout.x(treeScene) + 25.0f, layout.y(treeScene) + 5.0f);
        shell.frame();
        shell.press();
        shell.frame();
        shell.pointerAt(layout.x(pane) + 20.0f, layout.y(pane) + 250.0f);
        shell.frame();
        shell.release();
        shell.frame();
        assertTrue(ae.wasTreeItemDropped(treeScene));
        assertEquals(only, ae.droppedTreeItem(treeScene));
        assertEquals(AegisWidgets.NO_ITEM, ae.treeDropTarget(treeScene));
    }

    @Test
    void escapeGivesTheDragUp() {
        build();
        startDrag(3.5f);
        pointAtRow(1.5f);
        shell.frame();
        ae.key(Keys.ESCAPE, 0, false);
        shell.frame();
        shell.release();
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene));
    }

    @Test
    void aClosedItemRestedOnOpens() {
        build();
        startDrag(3.5f);
        pointAtRow(2.5f);   // Lights
        shell.frame();
        shell.waitMillis(600);
        shell.frame();
        assertFalse(ae.isTreeItemExpanded(treeScene, lights));
        shell.waitMillis(200);
        shell.frame();
        assertTrue(ae.isTreeItemExpanded(treeScene, lights));
        shell.release();
        shell.frame();
    }

    @Test
    void aTreeNotDraggableReportsNothing() {
        build();
        startDrag(3.5f);
        ae.setTreeDraggable(treeScene, false);
        shell.release();
        shell.frame();
        pointAtRow(3.5f);
        shell.press();
        shell.frame();
        pointAtRow(1.5f);
        shell.frame();
        shell.release();
        shell.frame();
        assertFalse(ae.wasTreeItemDropped(treeScene));
    }
}
