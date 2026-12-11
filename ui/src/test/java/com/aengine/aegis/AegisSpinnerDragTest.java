package com.aengine.aegis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A spinner whose number is dragged, as Blender's: setSpinnerDraggable. */
class AegisSpinnerDragTest {

    private final TestShell    shell  = new TestShell();
    private final AegisLayout  layout = shell.layout;
    private final AegisWidgets ae     = shell.ae;

    private int spinner;

    /** A spinner from 0 to 100, at 50, stepping by 1, draggable; and the pointer on its number. */
    private float build(boolean draggable) {
        return build(draggable, 100.0f);
    }

    /** As {@link #build(boolean)}, up to {@code max}. */
    private float build(boolean draggable, float max) {
        spinner = ae.spinner(shell.root, "spinnerSize", 0.0f, max, 50.0f, 1.0f);
        ae.setSpinnerDraggable(spinner, draggable);
        shell.frame();
        float x = layout.x(spinner) + 10.0f;
        shell.pointerAt(x, layout.y(spinner) + layout.height(spinner) / 2.0f);
        shell.frame();
        return x;
    }

    private void moveTo(float x) {
        shell.pointerAt(x, layout.y(spinner) + layout.height(spinner) / 2.0f);
        shell.frame();
    }

    @Test
    void draggingRightRaisesTheValueAStepEveryFourPixels() {
        float x = build(true);
        shell.press();
        shell.frame();
        moveTo(x + 20.0f);
        assertEquals(55.0f, ae.spinnerValue(spinner));
        assertEquals("55", ae.text(spinner).toString());
        moveTo(x - 8.0f);
        assertEquals(48.0f, ae.spinnerValue(spinner), "left of where the press began: below it");
    }

    @Test
    void itFollowsPastTheSpinnersEdgeAndStopsAtItsRange() {
        float x = build(true);
        shell.press();
        shell.frame();
        moveTo(x + 4.0f * 500.0f);
        assertEquals(100.0f, ae.spinnerValue(spinner));
    }

    @Test
    void aDragIsReportedAsAChangeAndEndsWithoutFocus() {
        float x = build(true);
        shell.press();
        shell.frame();
        shell.pointerAt(x + 8.0f, layout.y(spinner) + 5.0f);
        shell.frame();
        assertTrue(ae.wasChanged(spinner));
        shell.release();
        shell.frame();
        shell.frame();
        assertNotEquals(spinner, shell.tree.focused(), "the next key is not typed into it");
        assertEquals(52.0f, ae.spinnerValue(spinner));
    }

    @Test
    void aClickThatDoesNotMoveIsAClickAndAPlainSpinnerIsNotDragged() {
        float x = build(true);
        shell.press();
        shell.frame();
        moveTo(x + 2.0f);   // under the threshold
        shell.release();
        shell.frame();
        assertEquals(50.0f, ae.spinnerValue(spinner));
        assertEquals(spinner, shell.tree.focused(), "focused, to type in");

        TestShell other = new TestShell();
        int plain = other.ae.spinner(other.root, "spinnerPlain", 0.0f, 100.0f, 50.0f, 1.0f);
        other.frame();
        float px = other.layout.x(plain) + 10.0f, py = other.layout.y(plain) + 5.0f;
        other.pointerAt(px, py);
        other.frame();
        other.press();
        other.frame();
        other.pointerAt(px + 40.0f, py);
        other.frame();
        assertEquals(50.0f, other.ae.spinnerValue(plain), "not draggable: dragging selects text");
    }

    @Test
    void anAngleGoesRoundInsteadOfStopping() {
        TestShell other = new TestShell();
        int angle = other.ae.spinner(other.root, "spinnerAngle", -180.0f, 180.0f, 179.0f, 1.0f);
        other.ae.setSpinnerWraps(angle, true);
        other.frame();
        other.tab();
        other.key(com.aengine.core.Keys.UP);
        assertEquals(180.0f, other.ae.spinnerValue(angle));
        other.key(com.aengine.core.Keys.UP);
        assertEquals(-179.0f, other.ae.spinnerValue(angle), "past 180: round to -179");
        other.key(com.aengine.core.Keys.DOWN);
        other.key(com.aengine.core.Keys.DOWN);
        assertEquals(179.0f, other.ae.spinnerValue(angle), "and back the other way");

        other.ae.setSpinnerValue(angle, 270.0f);
        assertEquals(-90.0f, other.ae.spinnerValue(angle));
        other.ae.setSpinnerValue(angle, -180.0f);
        assertEquals(180.0f, other.ae.spinnerValue(angle), "the two ends are one: shown as 180");
    }

    @Test
    void atTheWindowsEdgeThePointerIsSentRoundAndTheValueDoesNotJump() {
        float x = build(true, 100_000.0f);
        float right = layout.x(shell.root) + layout.width(shell.root);
        shell.press();
        shell.frame();
        moveTo(right - 1.0f);                       // to the right edge
        float atEdge = ae.spinnerValue(spinner);
        assertTrue(ae.pointerWarpAsked(), "sent round");
        assertTrue(ae.pointerWarpX() < layout.x(shell.root) + 10.0f, "to the left edge");

        // The host moves it there; then it carries on moving right, 8 pixels.
        moveTo(ae.pointerWarpX());
        assertEquals(atEdge, ae.spinnerValue(spinner), "the jump is not movement");
        moveTo(ae.pointerWarpX() + 8.0f);
        assertEquals(atEdge + 2.0f, ae.spinnerValue(spinner));
    }

    @Test
    void aHostThatCannotMoveThePointerLosesNothing() {
        float x = build(true, 100_000.0f);
        float right = layout.x(shell.root) + layout.width(shell.root);
        shell.press();
        shell.frame();
        moveTo(right - 1.0f);
        float atEdge = ae.spinnerValue(spinner);
        assertTrue(ae.pointerWarpAsked());
        moveTo(right - 1.0f);                       // it stayed where it was
        assertEquals(atEdge, ae.spinnerValue(spinner));
        moveTo(right - 9.0f);                       // and moved back 8 pixels
        assertEquals(atEdge - 2.0f, ae.spinnerValue(spinner));
        assertFalse(ae.pointerWarpAsked() && ae.pointerWarpX() > right - 10.0f, "never sent to where it is");
    }
}
