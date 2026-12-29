package com.aengine.aegis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a theme may set — the closed list, step 3f part 1.
 *
 * <p>Each entry is a name, a type and a default. The loader checks a theme's names against
 * this list, falls back to these defaults for what a theme leaves out, and writes what it
 * resolves into the {@link AegisStyle} field the entry is bound to. Nothing outside this list
 * is themeable: a name a theme uses that is not here is a mistake to report, not a property to
 * invent (§7, <em>Scope discipline</em>).</p>
 *
 * <h2>Names</h2>
 *
 * <p>{@code kind.part.state} — {@code button.fill.hover}. The first part is the kind of
 * widget the entry dresses, which is what a panel-and-kind rule such as
 * {@code inspector.button.fill} matches against; {@code field} dresses text fields and
 * text boxes alike, and {@code focus} every widget that draws a focus ring.</p>
 *
 * <p>The <strong>palette</strong> — {@code accent}, {@code text}, {@code surface} and the rest
 * — is bound to no field. Widgets never read it; the other entries point at it.</p>
 *
 * <h2>Defaults point at the palette</h2>
 *
 * <p>A widget entry's default is a reference, {@code @global.surface.raised}, not a colour.
 * That is what lets a theme written before a widget existed still dress it: the new widget's
 * defaults resolve against that theme's palette. Only values with no palette colour to stand
 * for — the white of a hovered slider thumb, the translucent selection — are written out.</p>
 *
 * <h2>Format</h2>
 *
 * <p>Every entry records the {@link #FORMAT} it arrived in. A theme declares the format it was
 * written against, and entries newer than that are what the loader is to report as unset — how
 * an engine update tells a theme author what is new (§7, <em>How a custom theme survives an
 * engine update</em>): {@link AegisTheme} notes, for a theme declaring an older format, the
 * entries added since that it does not set.</p>
 *
 * <p>The format stays 1 while the framework is in development: widgets and entries added
 * before release arrive in format 1, since nobody yet has a theme they could break. It is
 * raised only after release, and rarely — each raise flags every custom theme.</p>
 *
 * <p>Built once, when the class loads; read at theme load, never in the frame loop.</p>
 */
public final class AegisThemeCatalogue {

    /** The catalogue's current format. Raised when entries are added; each entry records its own. */
    public static final int FORMAT = 1;

    /** What kind of value an entry holds. */
    public enum Type {
        /** {@code "#RRGGBB"} or {@code "#RRGGBBAA"}. */
        COLOUR,
        /** A number of pixels. */
        SIZE
    }

    /** Where a resolved colour goes: the style's array for it, which the loader copies into. */
    @FunctionalInterface
    public interface ColourField {
        /**
         * Picks the colour field out of a style.
         *
         * @param style the style being written
         * @return the style's own {@code float[4]}, which the loader overwrites in place
         */
        float[] of(AegisStyle style);
    }

    /** Where a resolved size goes. */
    @FunctionalInterface
    public interface SizeField {
        /**
         * Writes the size into its field of a style.
         *
         * @param style the style being written
         * @param value the resolved size in pixels
         */
        void set(AegisStyle style, float value);
    }

    /**
     * One themeable property.
     *
     * @param name         its name, as a theme writes it
     * @param type         colour or size
     * @param defaultValue what it is when a theme does not set it — a value or an
     *                     {@code @reference}, written as a theme would write it
     * @param since        the {@link #FORMAT} it arrived in
     * @param colourField  where a colour goes; {@code null} for sizes and for the palette
     * @param sizeField    where a size goes; {@code null} for colours
     */
    public record Entry(String name, Type type, String defaultValue, int since,
                        ColourField colourField, SizeField sizeField) {

        /**
         * Whether this is a palette colour: one no widget reads, there for others to point at.
         *
         * @return {@code true} for a palette entry
         */
        public boolean isPalette() { return type == Type.COLOUR && colourField == null; }

        /**
         * The kind of widget it dresses — the part before the first dot. Empty for the palette.
         *
         * @return {@code button}, {@code checkbox}, {@code slider}, {@code field},
         *         {@code focus}, or empty
         */
        public String widgetKind() {
            if (isPalette()) return "";
            int dot = name.indexOf('.');
            return dot < 0 ? name : name.substring(0, dot);
        }
    }

    private static final List<Entry>        ENTRIES = new ArrayList<>();
    private static final Map<String, Entry> BY_NAME = new HashMap<>();

    static {
        // ── Palette ─────────────────────────────────────────────────────────────────────
        palette("accent",         "#F0A63C");   // focus, a ticked checkbox, a slider's fill, the shown tab
        palette("accent.text",    "#1B1508");   // written on the accent
        palette("selected",       "#4A3A1E");   // behind what is selected: a tree's item, text in a field
        palette("text",           "#E4E5E6");
        palette("text.dim",       "#A3A8AD");   // placeholders, shortcuts, the tabs not shown
        palette("surface",        "#17191A");   // sunken: inside fields, empty slider track
        palette("surface.raised", "#313437");   // raised: a resting button
        palette("surface.hover",  "#383C3E");   // raised, under the pointer
        palette("panel",          "#232527");   // a panel, and what opens over it
        palette("bar",            "#1C1E20");   // the menu, tool and status bars, and behind the tabs
        palette("background",     "#151617");   // behind the panels: the window itself
        palette("border",         "#35383B");

        // ── Focus, drawn by every focusable widget but the text field ────────────────────
        colour("focus.ring",       "@global.accent", s -> s.focusRing);
        size  ("focus.ring.width", "2",              (s, v) -> s.focusRingWidth = v);
        size  ("focus.ring.gap",   "2",              (s, v) -> s.focusRingGap = v);

        // ── Button ─────────────────────────────────────────────────────────────────────
        colour("button.fill",         "@global.surface.raised", s -> s.buttonFill);
        colour("button.fill.hover",   "@global.surface.hover",  s -> s.buttonHover);
        colour("button.fill.pressed", "@global.surface",        s -> s.buttonPressed);
        colour("button.border",       "@global.border",         s -> s.buttonBorder);
        colour("button.text",         "@global.text",           s -> s.buttonText);
        colour("button.fill.primary", "@global.accent",         s -> s.buttonPrimary);       // the button that matters most, and Play
        colour("button.text.primary", "@global.accent.text",    s -> s.buttonPrimaryText);
        size  ("button.border.width", "1",  (s, v) -> s.buttonBorderWidth = v);
        size  ("button.radius",       "4",  (s, v) -> s.buttonRadius = v);
        size  ("button.padding.x",    "12", (s, v) -> s.buttonPaddingX = v);
        size  ("button.padding.y",    "5",  (s, v) -> s.buttonPaddingY = v);

        // ── Checkbox ───────────────────────────────────────────────────────────────────
        colour("checkbox.fill",       "@global.surface",        s -> s.checkboxFill);
        colour("checkbox.fill.hover", "@global.surface.raised", s -> s.checkboxHover);
        colour("checkbox.border",     "@global.border",         s -> s.checkboxBorder);
        colour("checkbox.mark",       "@global.accent",         s -> s.checkboxMark);
        colour("checkbox.text",       "@global.text",           s -> s.checkboxText);
        size  ("checkbox.size",       "16", (s, v) -> s.checkboxSize = v);
        size  ("checkbox.radius",     "3",  (s, v) -> s.checkboxRadius = v);
        size  ("checkbox.mark.inset", "4",  (s, v) -> s.checkboxMarkInset = v);
        size  ("checkbox.gap",        "8",  (s, v) -> s.checkboxGap = v);
        size  ("checkbox.padding.y",  "4",  (s, v) -> s.checkboxPaddingY = v);

        // ── Slider ─────────────────────────────────────────────────────────────────────
        colour("slider.track",         "@global.surface", s -> s.sliderTrack);
        colour("slider.fill",          "@global.accent",  s -> s.sliderFill);
        colour("slider.thumb",         "@global.text",    s -> s.sliderThumb);
        colour("slider.thumb.hover",   "#FFFFFF",         s -> s.sliderThumbHover);
        colour("slider.thumb.pressed", "#C4C7CA",         s -> s.sliderThumbPressed);
        colour("slider.text",          "@global.text",    s -> s.sliderText);
        size  ("slider.width",         "200", (s, v) -> s.sliderWidth = v);
        size  ("slider.track.height",  "4",   (s, v) -> s.sliderTrackHeight = v);
        size  ("slider.thumb.size",    "14",  (s, v) -> s.sliderThumbSize = v);
        size  ("slider.value.width",   "44",  (s, v) -> s.sliderValueWidth = v);
        size  ("slider.gap",           "8",   (s, v) -> s.sliderGap = v);
        size  ("slider.padding.y",     "4",   (s, v) -> s.sliderPaddingY = v);

        // ── Text field and text box ────────────────────────────────────────────────────
        colour("field.fill",           "@global.surface",  s -> s.textFieldFill);
        colour("field.fill.hover",     "#1D2021",          s -> s.textFieldHover);
        colour("field.border",         "@global.border",   s -> s.textFieldBorder);
        colour("field.border.focused", "@global.accent",   s -> s.textFieldBorderFocused);
        colour("field.border.invalid", "#E2574C",          s -> s.textFieldBorderInvalid);
        colour("field.text",           "@global.text",     s -> s.textFieldText);
        colour("field.placeholder",    "@global.text.dim", s -> s.textFieldPlaceholder);
        colour("field.caret",          "@global.text",     s -> s.textFieldCaret);
        colour("field.selection",      "@global.selected",        s -> s.textFieldSelection);
        size  ("field.width",          "200", (s, v) -> s.textFieldWidth = v);
        size  ("field.radius",         "4",   (s, v) -> s.textFieldRadius = v);
        size  ("field.border.width",   "1",   (s, v) -> s.textFieldBorderWidth = v);
        size  ("field.padding.x",      "8",   (s, v) -> s.textFieldPaddingX = v);
        size  ("field.padding.y",      "5",   (s, v) -> s.textFieldPaddingY = v);
        size  ("field.caret.width",    "2",   (s, v) -> s.textFieldCaretWidth = v);

        // ── Label ──────────────────────────────────────────────────────────────────────
        colour("label.text",      "@global.text", s -> s.labelText);
        colour("label.text.dim",  "@global.text.dim", s -> s.labelTextDim);   // what only accompanies something else
        size  ("label.padding.y", "4", (s, v) -> s.labelPaddingY = v);   // as a checkbox's, so the two line up in a row

        // ── Separator ──────────────────────────────────────────────────────────────────
        colour("separator.line",       "@global.border", s -> s.separatorLine);
        size  ("separator.line.width", "1", (s, v) -> s.separatorThickness = v);
        size  ("separator.margin",     "4", (s, v) -> s.separatorMargin = v);   // clear space on each side of the line

        // ── Spinner. Its caret, selection, radius, border width and padding are the text
        //    field's, so a spinner and a field line up in a panel.
        colour("spinner.fill",           "@global.surface",  s -> s.spinnerFill);
        colour("spinner.fill.hover",     "#1D2021",          s -> s.spinnerHover);
        colour("spinner.border",         "@global.border",   s -> s.spinnerBorder);
        colour("spinner.border.focused", "@global.accent",   s -> s.spinnerBorderFocused);
        colour("spinner.text",           "@global.text",     s -> s.spinnerText);
        colour("spinner.arrow",          "@global.text.dim", s -> s.spinnerArrow);
        colour("spinner.arrow.hover",    "@global.text",     s -> s.spinnerArrowHover);
        size  ("spinner.width",          "120", (s, v) -> s.spinnerWidth = v);
        size  ("spinner.button.width",   "20",  (s, v) -> s.spinnerButtonWidth = v);

        // ── Tabs: the bar of a tabbed pane ─────────────────────────────────────────────
        colour("tabs.bar.fill",      "@global.bar",            s -> s.tabsBarFill);
        colour("tabs.fill",          "#00000000",        s -> s.tabsFill);
        colour("tabs.fill.hover",    "@global.surface.hover",  s -> s.tabsHover);
        colour("tabs.fill.selected", "@global.panel", s -> s.tabsSelected);
        colour("tabs.text",          "@global.text.dim",       s -> s.tabsText);
        colour("tabs.text.selected", "@global.text",           s -> s.tabsTextSelected);
        colour("tabs.accent",        "@global.accent",         s -> s.tabsAccent);   // the line marking the shown tab
        colour("tabs.border",        "#00000000",         s -> s.tabsBorder);   // the line under the bar
        size  ("tabs.padding.x",     "12", (s, v) -> s.tabsPaddingX = v);
        size  ("tabs.padding.y",     "6",  (s, v) -> s.tabsPaddingY = v);
        size  ("tabs.gap",           "0",  (s, v) -> s.tabsGap = v);
        size  ("tabs.radius",        "0",  (s, v) -> s.tabsRadius = v);
        size  ("tabs.accent.height", "2",  (s, v) -> s.tabsAccentHeight = v);

        // ── Split pane: its divider ────────────────────────────────────────────────────
        colour("split.line",          "#00000000", s -> s.splitLine);
        colour("split.line.hover",    "@global.accent", s -> s.splitLineHover);   // under the pointer, or dragged
        size  ("split.divider.width", "8", (s, v) -> s.splitSize = v);            // the room the divider takes
        size  ("split.line.width",    "2", (s, v) -> s.splitLineWidth = v);

        // ── Tree ───────────────────────────────────────────────────────────────────────
        colour("tree.text",          "@global.text",          s -> s.treeText);
        colour("tree.text.selected", "@global.text",               s -> s.treeTextSelected);
        colour("tree.fill.selected", "@global.selected",             s -> s.treeSelected);
        colour("tree.fill.hover",    "#383C3E80",             s -> s.treeHover);
        colour("tree.arrow",         "@global.text.dim",      s -> s.treeArrow);
        colour("tree.drop",           "@global.accent",         s -> s.treeDrop);
        size  ("tree.indent",        "16", (s, v) -> s.treeIndent = v);   // each level; also the arrow's room
        size  ("tree.padding.x",     "4",  (s, v) -> s.treePaddingX = v);
        size  ("tree.padding.y",     "3",  (s, v) -> s.treePaddingY = v);

        // ── Overlay: popups, lists, menus and dialogs stand on it. Global values only. ────
        colour("overlay.fill",          "@global.panel",        s -> s.overlayFill);
        colour("overlay.border",        "@global.border", s -> s.overlayBorder);
        colour("overlay.shadow",        "#00000059",      s -> s.overlayShadow);
        colour("overlay.scrim",         "#00000073",      s -> s.overlayScrim);   // over what is below a dialog
        size  ("overlay.radius",        "4", (s, v) -> s.overlayRadius = v);
        size  ("overlay.shadow.offset", "4", (s, v) -> s.overlayShadowOffset = v);

        // ── Combo box, and its list ───────────────────────────────────────────────────
        colour("combo.fill",               "@global.surface.raised", s -> s.comboFill);
        colour("combo.fill.hover",         "@global.surface.hover",  s -> s.comboHover);
        colour("combo.border",             "@global.border",         s -> s.comboBorder);
        colour("combo.text",               "@global.text",           s -> s.comboText);
        colour("combo.arrow",              "@global.text.dim",       s -> s.comboArrow);
        colour("combo.item.fill.selected", "@global.accent",         s -> s.comboHighlight);       // the item the open list points at
        colour("combo.item.text.selected", "@global.accent.text",                s -> s.comboHighlightText);
        size  ("combo.padding.x",          "10", (s, v) -> s.comboPaddingX = v);
        size  ("combo.padding.y",          "5",  (s, v) -> s.comboPaddingY = v);
        size  ("combo.radius",             "4",  (s, v) -> s.comboRadius = v);
        size  ("combo.arrow.width",        "20", (s, v) -> s.comboArrowWidth = v);

        // ── Menus: a bar's titles, and the items of its menus ─────────────────────────
        colour("menu.text",             "@global.text",          s -> s.menuText);
        colour("menu.shortcut.text",    "@global.text.dim",      s -> s.menuTextDim);         // shortcuts, submenu arrows
        colour("menu.fill.selected",    "@global.accent",        s -> s.menuHighlight);       // the item pointed at, the open title
        colour("menu.text.selected",    "@global.accent.text",               s -> s.menuHighlightText);
        colour("menu.title.fill.hover", "@global.surface.hover", s -> s.menuTitleHover);
        size  ("menu.padding.x",        "10", (s, v) -> s.menuPaddingX = v);
        size  ("menu.padding.y",        "4",  (s, v) -> s.menuPaddingY = v);
        size  ("menu.gap",              "28", (s, v) -> s.menuGap = v);                       // text to shortcut
        size  ("menu.check.width",      "18", (s, v) -> s.menuCheckWidth = v);

        // ── Dialog: its title bar, and the outline of its default button ───────────────
        colour("dialog.title.text",       "@global.text",   s -> s.dialogTitle);
        colour("dialog.line",             "@global.border", s -> s.dialogLine);         // under the title bar
        colour("dialog.close.fill.hover", "#B03A3A",        s -> s.dialogCloseHover);
        colour("dialog.default.border",   "@global.accent", s -> s.dialogDefault);      // the default button's outline
        size  ("dialog.title.padding.y",  "6", (s, v) -> s.dialogTitlePaddingY = v);

        // ── Tooltip. Global values only: it belongs to no panel. ─────────────────────────
        colour("tooltip.fill",      "@global.background",        s -> s.tooltipFill);
        colour("tooltip.border",    "@global.border", s -> s.tooltipBorder);
        colour("tooltip.text",      "@global.text",   s -> s.tooltipText);
        size  ("tooltip.padding.x", "6",   (s, v) -> s.tooltipPaddingX = v);
        size  ("tooltip.padding.y", "6",   (s, v) -> s.tooltipPaddingY = v);
        size  ("tooltip.radius",    "4",   (s, v) -> s.tooltipRadius = v);
        size  ("tooltip.width",     "320", (s, v) -> s.tooltipWidth = v);   // the widest; longer text wraps

        // ── Scroll bar, on any scrolling panel. Global values only for now: panels are
        //    not dressed by rules, so inspector.scrollbar.thumb reaches nothing yet.
        colour("scrollbar.thumb",       "#55595D",   s -> s.scrollbarThumb);
        colour("scrollbar.thumb.hover", "@global.text.dim", s -> s.scrollbarThumbHover);   // under the pointer, or dragged
        size  ("scrollbar.width", "4", (s, v) -> s.scrollbarWidth = v);

        // ── Toggle button — step 4b. Its text colour also draws its icon.
        colour("foldout.fill",        "@global.surface.raised", s -> s.foldoutFill);
        colour("foldout.fill.hover",  "@global.surface.hover",  s -> s.foldoutHover);
        colour("foldout.text",        "@global.text",           s -> s.foldoutText);
        size  ("foldout.padding.y",   "4",                      (s, v) -> s.foldoutPaddingY = v);

        colour("toggle.fill",                "#00000000",        s -> s.toggleFill);
        colour("toggle.fill.hover",          "@global.surface.hover",  s -> s.toggleHover);
        colour("toggle.fill.selected",       "@global.accent", s -> s.toggleSelected);
        colour("toggle.fill.selected.hover", "@global.accent",  s -> s.toggleSelectedHover);
        colour("toggle.border",              "#00000000",              s -> s.toggleBorder);
        colour("toggle.text",                "@global.text",       s -> s.toggleText);
        colour("toggle.text.selected",       "@global.accent.text",           s -> s.toggleTextSelected);
        size  ("toggle.radius",       "4", (s, v) -> s.toggleRadius = v);
        size  ("toggle.border.width", "1", (s, v) -> s.toggleBorderWidth = v);
        size  ("toggle.padding.x",    "8", (s, v) -> s.togglePaddingX = v);
        size  ("toggle.padding.y",    "5", (s, v) -> s.togglePaddingY = v);

        // ── Icons, and widgets that cannot be used — step 4b. Global values only.
        size  ("icon.gap",         "6",   (s, v) -> s.buttonIconGap = v);     // between an icon and its text
        size  ("disabled.opacity", "0.4", (s, v) -> s.disabledOpacity = v);   // how faded a disabled widget is

        // ── Window and panels: what the screen and each registered panel draw behind
        //    their widgets — step 4a. Global values only, as the scroll bar's.
        colour("window.fill",  "@global.background", s -> s.windowFill);
        colour("bar.fill",     "@global.bar",        s -> s.barFill);         // the menu, tool and status bars
        colour("panel.fill",   "@global.panel",            s -> s.panelFill);
        colour("panel.border", "@global.border",            s -> s.panelBorder);
        size  ("panel.radius",       "4", (s, v) -> s.panelRadius = v);
        size  ("panel.border.width", "0", (s, v) -> s.panelBorderWidth = v);

        // ── Surface: an area code draws into, such as the viewport's scene — step 4a.
        colour("surface.fill",           "@global.background", s -> s.surfaceFill);    // shown while it has nothing to show
        colour("surface.border.focused", "@global.accent",     s -> s.surfaceBorderFocused);
        size  ("surface.border.width",   "1", (s, v) -> s.surfaceBorderWidth = v);

        // ── Axes: the handles the editor draws over the scene. Global values only: they
        //    are not widgets.
        colour("axis.x",     "#E5534B",        s -> s.axisX);
        colour("axis.y",     "#6BBF59",        s -> s.axisY);
        colour("axis.z",     "#4C8DF0",        s -> s.axisZ);
        colour("axis.hover", "@global.accent", s -> s.axisHover);   // under the pointer, or held
    }

    private AegisThemeCatalogue() { }

    /**
     * Every entry, in the order declared: the palette, then each widget's.
     *
     * @return a read-only view of the catalogue
     */
    public static List<Entry> entries() { return Collections.unmodifiableList(ENTRIES); }

    /**
     * The entry with this name, or {@code null} if nothing by that name is themeable.
     *
     * @param name the full name as a theme writes it, e.g. {@code "button.fill.hover"}
     * @return the entry, or {@code null}
     */
    public static Entry find(String name) { return BY_NAME.get(name); }

    // -----------------------------------------------------------------------------------
    // Declaring
    // -----------------------------------------------------------------------------------

    private static void palette(String name, String defaultValue) {
        add(new Entry(name, Type.COLOUR, defaultValue, 1, null, null));
    }

    private static void colour(String name, String defaultValue, ColourField field) {
        add(new Entry(name, Type.COLOUR, defaultValue, 1, field, null));
    }

    private static void size(String name, String defaultValue, SizeField field) {
        add(new Entry(name, Type.SIZE, defaultValue, 1, null, field));
    }

    private static void add(Entry entry) {
        if (BY_NAME.putIfAbsent(entry.name(), entry) != null) {
            throw new IllegalStateException("Theme catalogue declares \"" + entry.name() + "\" twice.");
        }
        ENTRIES.add(entry);
    }
}
