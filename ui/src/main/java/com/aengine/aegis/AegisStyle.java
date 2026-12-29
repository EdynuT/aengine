package com.aengine.aegis;

/**
 * Every colour and measurement the widgets draw with, in one place.
 *
 * <p>This is where the theme plugs in. Each field is bound to one entry of
 * {@link AegisThemeCatalogue}, and {@link AegisTheme} writes every one of them when it builds
 * a style, so what a widget draws with is always what the theme resolved. The values written
 * below are the starting point of a fresh object only; they mirror the catalogue's factory
 * defaults. No widget names a colour in its drawing code: it reads the field here.</p>
 *
 * <p>Colours are {@code {r, g, b, a}} in 0–1; sizes are pixels. Fields are public and mutable
 * because the theme writes them; nothing reads them by name in the frame loop. Each field's
 * theme name is the catalogue entry bound to it, e.g. {@code buttonHover} is
 * {@code button.fill.hover}.</p>
 */
public final class AegisStyle {

    /** A style holding the built-in defaults, before any theme has written to it. */
    public AegisStyle() {}

    // ── Focus, shared by every focusable widget ─────────────────────────────

    /** The ring drawn around the widget that has keyboard focus. */
    public final float[] focusRing      = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** Ring thickness. */
    public float         focusRingWidth = 2.0f;
    /** Space between a widget's edge and its ring, so the ring reads as a ring, not a border. */
    public float         focusRingGap   = 2.0f;

    // ── Button ──────────────────────────────────────────────────────────────

    /** The button's background at rest. */
    public final float[] buttonFill     = { 0.192f, 0.204f, 0.216f, 1.000f };
    /** The background while the pointer is over it. */
    public final float[] buttonHover    = { 0.220f, 0.235f, 0.243f, 1.000f };
    /** The background while it is held down with the pointer over it. */
    public final float[] buttonPressed  = { 0.090f, 0.098f, 0.102f, 1.000f };
    /** The outline. */
    public final float[] buttonBorder   = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** The label. */
    public final float[] buttonText     = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The background of the button that matters most where it is; see {@link AegisLook#PRIMARY}. */
    public final float[] buttonPrimary  = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The label on it. */
    public final float[] buttonPrimaryText = { 0.106f, 0.082f, 0.031f, 1.000f };
    /** Outline thickness, drawn inside the button's edge; 0 for none. */
    public float         buttonBorderWidth = 1.0f;
    /** Corner radius. */
    public float         buttonRadius   = 4.0f;
    /** Space between the label and the button's left and right edges. */
    public float         buttonPaddingX = 12.0f;
    /** Space between the label's line box and the button's top and bottom edges. */
    public float         buttonPaddingY = 5.0f;

    // ── Checkbox ────────────────────────────────────────────────────────────

    /** The square's background, unticked. */
    public final float[] checkboxFill    = { 0.090f, 0.098f, 0.102f, 1.000f };
    /** The square's background while the pointer is over the checkbox. */
    public final float[] checkboxHover   = { 0.192f, 0.204f, 0.216f, 1.000f };
    /** The square's outline. */
    public final float[] checkboxBorder  = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** The mark inside the square when ticked. */
    public final float[] checkboxMark    = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The label beside the square. */
    public final float[] checkboxText    = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Side of the square. */
    public float         checkboxSize    = 16.0f;
    /** Corner radius of the square. */
    public float         checkboxRadius  = 3.0f;
    /** How far the ticked mark sits inside the square's edge. */
    public float         checkboxMarkInset = 4.0f;
    /** Space between the square and its label. */
    public float         checkboxGap     = 8.0f;
    /** Space above and below the label's line box. */
    public float         checkboxPaddingY = 4.0f;

    // ── Slider ──────────────────────────────────────────────────────────────

    /** The track, the part the thumb has not covered. */
    public final float[] sliderTrack        = { 0.090f, 0.098f, 0.102f, 1.000f };
    /** The track from the minimum up to the thumb. */
    public final float[] sliderFill         = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The round thumb at rest. */
    public final float[] sliderThumb        = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The thumb while the pointer is over the slider. */
    public final float[] sliderThumbHover   = { 1.000f, 1.000f, 1.000f, 1.000f };
    /** The thumb while it is being dragged. */
    public final float[] sliderThumbPressed = { 0.769f, 0.780f, 0.792f, 1.000f };
    /** The value written beside the track. */
    public final float[] sliderText         = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Width a slider asks for; a stretching parent may give it more. */
    public float         sliderWidth        = 200.0f;
    /** Thickness of the track. */
    public float         sliderTrackHeight  = 4.0f;
    /** Diameter of the round thumb. */
    public float         sliderThumbSize    = 14.0f;
    /** Room kept at the right for the value, written as a whole number — enough for "-100". */
    public float         sliderValueWidth   = 44.0f;
    /** Space between the track and the value. */
    public float         sliderGap          = 8.0f;
    /** Space above and below the value's line box. */
    public float         sliderPaddingY     = 4.0f;

    // ── Text field ──────────────────────────────────────────────────────────

    /** The field's background. Text fields and text boxes share every {@code textField} value. */
    public final float[] textFieldFill          = { 0.090f, 0.098f, 0.102f, 1.000f };
    /** The background while the pointer is over the field. */
    public final float[] textFieldHover         = { 0.114f, 0.125f, 0.129f, 1.000f };
    /** The outline while the field does not have focus. */
    public final float[] textFieldBorder        = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** The border while the field has focus — it stands in for the focus ring. */
    public final float[] textFieldBorderFocused = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The outline of a field whose text is no good, such as a file that is not there. */
    public final float[] textFieldBorderInvalid = { 0.886f, 0.341f, 0.298f, 1.000f };
    /** The text typed into the field. */
    public final float[] textFieldText          = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The hint shown while the field is empty. */
    public final float[] textFieldPlaceholder   = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** The blinking insertion bar. */
    public final float[] textFieldCaret         = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Behind selected text; translucent, so the text reads through it. */
    public final float[] textFieldSelection     = { 0.290f, 0.227f, 0.118f, 1.000f };
    /** Width a text field asks for; a stretching parent may give it more. */
    public float         textFieldWidth         = 200.0f;
    /** Corner radius. */
    public float         textFieldRadius        = 4.0f;
    /** Outline thickness, drawn inside the field's edge. */
    public float         textFieldBorderWidth   = 1.0f;
    /** Space between the text and the field's left and right edges. */
    public float         textFieldPaddingX      = 8.0f;
    /** Space between the text's line box and the field's top and bottom edges. */
    public float         textFieldPaddingY      = 5.0f;
    /** Width of the caret. */
    public float         textFieldCaretWidth    = 2.0f;

    // ── Label ────────────────────────────────────────────────────────────

    /** The label's text. */
    public final float[] labelText          = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** A label that only accompanies something else; see {@link AegisWidgets#setDim}. */
    public final float[] labelTextDim = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** Space above and below the text; a checkbox's, by default, so the two line up in a row. */
    public float         labelPaddingY      = 4.0f;

    // ── Separator ────────────────────────────────────────────────────────

    /** The line. */
    public final float[] separatorLine      = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** How thick the line is. */
    public float         separatorThickness = 1.0f;
    /** Clear space on each side of the line, along the direction its parent stacks in. */
    public float         separatorMargin    = 4.0f;

    // ── Spinner ─────────────────────────────────────────────────────────────
    // Its caret, selection, radius, border width and padding are the text field's, so the two
    // line up in a panel.

    /** The field, resting. */
    public final float[] spinnerFill          = { 0.090f, 0.098f, 0.102f, 1.000f };
    /** The field under the pointer. */
    public final float[] spinnerHover         = { 0.114f, 0.125f, 0.129f, 1.000f };
    /** Its outline. */
    public final float[] spinnerBorder        = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** Its outline while it has focus. */
    public final float[] spinnerBorderFocused = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The number. */
    public final float[] spinnerText          = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The two arrows. */
    public final float[] spinnerArrow         = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** The arrow under the pointer. */
    public final float[] spinnerArrowHover    = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The width it asks for. */
    public float         spinnerWidth         = 120.0f;
    /** How wide the part holding the arrows is. */
    public float         spinnerButtonWidth   = 20.0f;

    // ── Tabs ────────────────────────────────────────────────────────────────

    /** The whole bar, behind the tabs. */
    public final float[] tabsBarFill = { 0.110f, 0.118f, 0.125f, 1.000f };
    /** A tab that is not the one shown. */
    public final float[] tabsFill         = { 0.000f, 0.000f, 0.000f, 0.000f };
    /** Such a tab under the pointer. */
    public final float[] tabsHover        = { 0.220f, 0.235f, 0.243f, 1.000f };
    /** The tab whose panel is shown. */
    public final float[] tabsSelected     = { 0.137f, 0.145f, 0.153f, 1.000f };
    /** A tab's title. */
    public final float[] tabsText         = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** The shown tab's title. */
    public final float[] tabsTextSelected = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The line marking the shown tab. */
    public final float[] tabsAccent       = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The line under the whole bar. */
    public final float[] tabsBorder       = { 0.000f, 0.000f, 0.000f, 0.000f };
    /** Space left and right of a title. */
    public float         tabsPaddingX     = 12.0f;
    /** Space above and below a title. */
    public float         tabsPaddingY     = 6.0f;
    /** Space between one tab and the next. */
    public float         tabsGap          = 0.0f;
    /** How round a tab's top corners are. */
    public float         tabsRadius       = 0.0f;
    /** How thick the line marking the shown tab is. */
    public float         tabsAccentHeight = 2.0f;

    // ── Split pane ──────────────────────────────────────────────────────────

    /** The divider's line. */
    public final float[] splitLine      = { 0.000f, 0.000f, 0.000f, 0.000f };
    /** The line under the pointer, or being dragged. */
    public final float[] splitLineHover = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The room the divider takes between the two sides — what the pointer can take hold of. */
    public float         splitSize      = 8.0f;
    /** How thick the line drawn along it is. */
    public float         splitLineWidth = 2.0f;

    // ── Tree ────────────────────────────────────────────────────────────────

    /** An item's text. */
    public final float[] treeText         = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The selected item's text. */
    public final float[] treeTextSelected = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Behind the selected item. */
    public final float[] treeSelected     = { 0.290f, 0.227f, 0.118f, 1.000f };
    /** Behind the item under the pointer. */
    public final float[] treeHover        = { 0.220f, 0.235f, 0.243f, 0.502f };
    /** The arrow that opens and closes an item. */
    public final float[] treeArrow        = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** The outline of the item another would be dropped on. */
    public final float[] treeDrop = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** How far each level is set in from the one above; also the room the arrow takes. */
    public float         treeIndent       = 16.0f;
    /** Space left of the first level and right of the longest text. */
    public float         treePaddingX     = 4.0f;
    /** Space above and below each item's text. */
    public float         treePaddingY     = 3.0f;

    // ── Overlay: what any popup, list, menu or dialog stands on ─────────────────

    /** Its background. */
    public final float[] overlayFill    = { 0.137f, 0.145f, 0.153f, 1.000f };
    /** Its outline. */
    public final float[] overlayBorder  = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** The shadow drawn under it, offset down and right. */
    public final float[] overlayShadow  = { 0.000f, 0.000f, 0.000f, 0.349f };
    /** Laid over everything below a modal overlay. */
    public final float[] overlayScrim   = { 0.000f, 0.000f, 0.000f, 0.451f };
    /** How round its corners are. */
    public float         overlayRadius  = 4.0f;
    /** How far its shadow falls. */
    public float         overlayShadowOffset = 4.0f;

    // ── Combo box ───────────────────────────────────────────────────────────

    /** The box, resting. */
    public final float[] comboFill          = { 0.192f, 0.204f, 0.216f, 1.000f };
    /** The box under the pointer. */
    public final float[] comboHover         = { 0.220f, 0.235f, 0.243f, 1.000f };
    /** Its outline. */
    public final float[] comboBorder        = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** The chosen item's text, in the box and in the list. */
    public final float[] comboText          = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The arrow at its right. */
    public final float[] comboArrow         = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** Behind the item the open list points at. */
    public final float[] comboHighlight     = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** That item's text. */
    public final float[] comboHighlightText = { 0.106f, 0.082f, 0.031f, 1.000f };
    /** Space left and right of the text. */
    public float         comboPaddingX      = 10.0f;
    /** Space above and below the text, in the box and in each row of the list. */
    public float         comboPaddingY      = 5.0f;
    /** How round its corners are. */
    public float         comboRadius        = 4.0f;
    /** The room the arrow takes. */
    public float         comboArrowWidth    = 20.0f;

    // ── Menus: the bar's titles and the menus' items ───────────────────────

    /** An item's or a title's text. */
    public final float[] menuText          = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** A shortcut written at an item's right, and a submenu's arrow. */
    public final float[] menuTextDim       = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** Behind the item pointed at, and the title whose menu is open. */
    public final float[] menuHighlight     = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** The text on it. */
    public final float[] menuHighlightText = { 0.106f, 0.082f, 0.031f, 1.000f };
    /** Behind a title under the pointer, no menu being open. */
    public final float[] menuTitleHover    = { 0.220f, 0.235f, 0.243f, 1.000f };
    /** Space left and right of a title's or an item's text. */
    public float         menuPaddingX      = 10.0f;
    /** Space above and below it. */
    public float         menuPaddingY      = 4.0f;
    /** Space between an item's text and its shortcut. */
    public float         menuGap           = 28.0f;
    /** The room at an item's left where a tick shows. */
    public float         menuCheckWidth    = 18.0f;

    // ── Dialog: its title bar; it stands on the overlay's background ───────────

    /** The title. */
    public final float[] dialogTitle       = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** The line under the title bar. */
    public final float[] dialogLine        = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** Behind the close mark under the pointer. */
    public final float[] dialogCloseHover  = { 0.690f, 0.227f, 0.227f, 1.000f };
    /** Space above and below the title. */
    public float         dialogTitlePaddingY = 6.0f;
    /** The default button's outline, which Enter activates from anywhere in the dialog. */
    public final float[] dialogDefault     = { 0.941f, 0.651f, 0.235f, 1.000f };

    // ── Tooltip ─────────────────────────────────────────────────────────────

    /** Its background. */
    public final float[] tooltipFill    = { 0.082f, 0.086f, 0.090f, 1.000f };
    /** Its outline. */
    public final float[] tooltipBorder  = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** Its text. */
    public final float[] tooltipText    = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Space between its edge and its text, across. */
    public float         tooltipPaddingX = 6.0f;
    /** Space between its edge and its text, up and down. */
    public float         tooltipPaddingY = 6.0f;
    /** How round its corners are. */
    public float         tooltipRadius  = 4.0f;
    /** The widest it gets; longer text wraps. */
    public float         tooltipWidth   = 320.0f;

    // ── Scroll bar ──────────────────────────────────────────────────────────

    /** The bar showing where a scrolling panel is, which is dragged to scroll it. */
    public final float[] scrollbarThumb     = { 0.333f, 0.349f, 0.365f, 1.000f };
    /** The bar under the pointer, or being dragged. */
    public final float[] scrollbarThumbHover = { 0.639f, 0.659f, 0.678f, 1.000f };
    /** How thick it is. */
    public float         scrollbarWidth     = 4.0f;

    // Toggle button — step 4b.
    /** A foldout's title bar. */
    public final float[] foldoutFill = { 0.192f, 0.204f, 0.216f, 1.000f };
    /** The same, under the pointer. */
    public final float[] foldoutHover = { 0.220f, 0.235f, 0.243f, 1.000f };
    /** Its text and its arrow. */
    public final float[] foldoutText = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Space above and below its text. */
    public float foldoutPaddingY = 4.0f;

    /** At rest, released. */
    public final float[] toggleFill          = { 0.000f, 0.000f, 0.000f, 0.000f };
    /** Released, under the pointer. */
    public final float[] toggleHover         = { 0.220f, 0.235f, 0.243f, 1.000f };
    /** Pressed. */
    public final float[] toggleSelected      = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** Pressed, under the pointer. */
    public final float[] toggleSelectedHover = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** Its edge. */
    public final float[] toggleBorder        = { 0.000f, 0.000f, 0.000f, 0.000f };
    /** Its text and icon, released. */
    public final float[] toggleText          = { 0.894f, 0.898f, 0.902f, 1.000f };
    /** Its text and icon, pressed. */
    public final float[] toggleTextSelected  = { 0.106f, 0.082f, 0.031f, 1.000f };
    /** How round its corners are. */
    public float toggleRadius      = 4.0f;
    /** How thick its edge is. */
    public float toggleBorderWidth = 1.0f;
    /** Space beside its content. */
    public float togglePaddingX    = 8.0f;
    /** Space above and below its content. */
    public float togglePaddingY    = 5.0f;

    // Icons, and disabled widgets — step 4b.
    /** Between an icon and the text after it. */
    public float buttonIconGap   = 6.0f;
    /** How faded a disabled widget is drawn: 0 invisible, 1 as usual. */
    public float disabledOpacity = 0.4f;

    // Window and panels — step 4a. Global values only.
    /** Behind the panels: the window itself. */
    public final float[] windowFill         = { 0.082f, 0.086f, 0.090f, 1.000f };
    /** The background of a bar: the menu's, the tools', the status'. */
    public final float[] barFill            = { 0.110f, 0.118f, 0.125f, 1.000f };
    /** A panel's background. */
    public final float[] panelFill          = { 0.137f, 0.145f, 0.153f, 1.000f };
    /** A panel's edge. */
    public final float[] panelBorder        = { 0.208f, 0.220f, 0.231f, 1.000f };
    /** How round a panel's corners are. */
    public float         panelRadius        = 4.0f;
    /** How thick a panel's edge is. */
    public float         panelBorderWidth   = 0.0f;

    // Surface — step 4a.
    /** What a surface shows while it has nothing to show. */
    public final float[] surfaceFill          = { 0.082f, 0.086f, 0.090f, 1.000f };
    /** Its edge while it has focus: the keys go to what it shows. */
    public final float[] surfaceBorderFocused = { 0.941f, 0.651f, 0.235f, 1.000f };
    /** How thick that edge is. */
    public float         surfaceBorderWidth   = 1.0f;

    // Axes: the handles drawn over the scene. Global values only.
    /** What moves, turns or scales along X. */
    public final float[] axisX     = { 0.898f, 0.325f, 0.294f, 1.000f };
    /** Along Y. */
    public final float[] axisY     = { 0.420f, 0.749f, 0.349f, 1.000f };
    /** Along Z. */
    public final float[] axisZ     = { 0.298f, 0.553f, 0.941f, 1.000f };
    /** The handle under the pointer, or held. */
    public final float[] axisHover = { 0.941f, 0.651f, 0.235f, 1.000f };
}
