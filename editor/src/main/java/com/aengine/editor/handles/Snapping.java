package com.aengine.editor.handles;

/**
 * The steps a drag goes by, and whether it does: a button turns them on, and holding Ctrl does the
 * opposite of what the button says.
 */
public final class Snapping {

    /**
     * @param move   in units
     * @param rotate in degrees
     * @param scale  of a scale of 1
     */
    public record Steps(float move, float rotate, float scale) {
        /** Those the editor starts with. */
        public static final Steps FACTORY = new Steps(0.5f, 15.0f, 0.1f);
    }

    private Steps steps = Steps.FACTORY;
    private boolean on, reversed;

    /** Chooses the steps, each a number above 0. */
    public void setSteps(Steps steps) { this.steps = steps; }

    /** @return the steps, in use or not */
    public Steps steps() { return steps; }

    /** Turns it on or off, as the button does. */
    public void setOn(boolean on) { this.on = on; }

    /** @return what the button says */
    public boolean isOn() { return on; }

    /** Does the opposite of the button, while Ctrl is held. Say it each frame. */
    public void reverse(boolean reversed) { this.reversed = reversed; }

    private float inUse(float step) { return on != reversed ? step : 0.0f; }

    /** @return the step of a move now, or 0 for none */
    float move() { return inUse(steps.move); }

    float rotate() { return inUse(steps.rotate); }

    float scale() { return inUse(steps.scale); }

    /** The place on the world's grid nearest to a number, or the number itself when there is no snapping. */
    public float place(float value) { return HandleMath.snapped(value, move()); }
}
