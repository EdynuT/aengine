package com.aengine.aegis;

/**
 * What a text is for, which decides the font it is written in; see
 * {@link Aegis#loadFont(AegisText, String, float, int, int)}. A use with no font of its own takes
 * the {@link #NORMAL} one, so an interface with a single font needs none of this.
 */
public enum AegisText {
    /** Everything that is not one of the others. */
    NORMAL,
    /** Titles: the tabs', the dialogs', and the labels said to be titles. */
    TITLE,
    /** Numbers, in digits of one width, so that they do not shift as they change. */
    NUMBER
}
