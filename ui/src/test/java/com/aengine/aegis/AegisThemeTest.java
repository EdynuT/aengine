package com.aengine.aegis;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Themes: global values, scoped rules, and the path a widget is dressed by. */
class AegisThemeTest {

    private final TestShell    shell   = new TestShell();
    private final AegisWidgets ae      = shell.ae;
    private final AegisScreens screens = shell.aegis.screens();

    @Test
    void theFactoryThemeIsTheStyleCodeStartsWith() throws Exception {
        AegisStyle factory = AegisTheme.factory().globalStyle();
        AegisStyle fresh   = new AegisStyle();
        for (Field field : AegisStyle.class.getFields()) {
            if (field.getType() == float[].class) {   // a hex colour is 1/255 fine
                assertArrayEquals((float[]) field.get(factory), (float[]) field.get(fresh), 0.005f, field.getName());
            } else {
                assertEquals(field.getFloat(factory), field.getFloat(fresh), field.getName());
            }
        }
    }

    @Test
    void theAxesHaveTheirColoursAndTheOneHeldHasTheAccents() throws Exception {
        AegisStyle factory = AegisTheme.factory().globalStyle();
        assertArrayEquals(new float[] { 0xE5 / 255f, 0x53 / 255f, 0x4B / 255f, 1 }, factory.axisX, 1e-3f);
        assertArrayEquals(new float[] { 0x6B / 255f, 0xBF / 255f, 0x59 / 255f, 1 }, factory.axisY, 1e-3f);
        assertArrayEquals(new float[] { 0x4C / 255f, 0x8D / 255f, 0xF0 / 255f, 1 }, factory.axisZ, 1e-3f);
        assertArrayEquals(factory.focusRing, factory.axisHover, 1e-3f);
    }

    /** Text needs a contrast of 4.5 with what is behind it: WCAG 2.2, level AA. */
    @Test
    void theFactoryThemeIsReadable() {
        AegisStyle s = AegisTheme.factory().globalStyle();
        float[] panel = s.panelFill, bar = s.barFill;
        readable("a label on a panel", s.labelText, panel);
        readable("a label on a bar", s.labelText, bar);
        readable("a dim label on a panel", s.labelTextDim, panel);
        readable("a dim label on a bar", s.labelTextDim, bar);
        readable("a button", s.buttonText, s.buttonFill);
        readable("a button under the pointer", s.buttonText, s.buttonHover);
        readable("a button held", s.buttonText, s.buttonPressed);
        readable("the main button", s.buttonPrimaryText, s.buttonPrimary);
        readable("Play while the scene plays", s.buttonPrimary, s.buttonFill);
        readable("a toggle on a bar", s.toggleText, over(s.toggleFill, bar));
        readable("a toggle under the pointer", s.toggleText, over(s.toggleHover, bar));
        readable("a toggle pressed", s.toggleTextSelected, over(s.toggleSelected, bar));
        readable("a checkbox", s.checkboxText, panel);
        readable("a slider's value", s.sliderText, panel);
        readable("a field", s.textFieldText, s.textFieldFill);
        readable("a field under the pointer", s.textFieldText, s.textFieldHover);
        readable("a placeholder", s.textFieldPlaceholder, s.textFieldFill);
        readable("a placeholder under the pointer", s.textFieldPlaceholder, s.textFieldHover);
        readable("selected text", s.textFieldText, over(s.textFieldSelection, s.textFieldFill));
        readable("a spinner", s.spinnerText, s.spinnerFill);
        readable("a spinner under the pointer", s.spinnerText, s.spinnerHover);
        readable("a tab", s.tabsText, over(s.tabsFill, s.tabsBarFill));
        readable("a tab under the pointer", s.tabsText, over(s.tabsHover, s.tabsBarFill));
        readable("the shown tab", s.tabsTextSelected, over(s.tabsSelected, s.tabsBarFill));
        readable("a tree's item", s.treeText, panel);
        readable("a tree's item under the pointer", s.treeText, over(s.treeHover, panel));
        readable("a tree's selected item", s.treeTextSelected, over(s.treeSelected, panel));
        readable("a foldout's title", s.foldoutText, over(s.foldoutFill, panel));
        readable("a foldout's title under the pointer", s.foldoutText, over(s.foldoutHover, panel));
        readable("a combo box", s.comboText, s.comboFill);
        readable("a combo box's list", s.comboText, s.overlayFill);
        readable("a combo box's item pointed at", s.comboHighlightText, s.comboHighlight);
        readable("a menu's item", s.menuText, s.overlayFill);
        readable("a menu's shortcut", s.menuTextDim, s.overlayFill);
        readable("a menu's item pointed at", s.menuHighlightText, s.menuHighlight);
        readable("a menu's title under the pointer", s.menuText, s.menuTitleHover);
        readable("a dialog's title", s.dialogTitle, s.overlayFill);
        readable("a dialog's close mark", s.dialogTitle, s.dialogCloseHover);
        readable("a tooltip", s.tooltipText, s.tooltipFill);
    }

    private static void readable(String what, float[] ink, float[] behind) {
        double a = luminance(ink), b = luminance(behind);
        double contrast = (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
        assertTrue(contrast >= 4.5, what + " has a contrast of " + contrast);
    }

    /** A colour that may be translucent, over an opaque one. */
    private static float[] over(float[] top, float[] below) {
        float[] out = { 0.0f, 0.0f, 0.0f, 1.0f };
        for (int i = 0; i < 3; i++) out[i] = top[i] * top[3] + below[i] * (1.0f - top[3]);
        return out;
    }

    private static double luminance(float[] c) {
        return 0.2126 * linear(c[0]) + 0.7152 * linear(c[1]) + 0.0722 * linear(c[2]);
    }

    private static double linear(float c) { return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); }

    /** The theme of the guide's quick start, as it was before the palette grew. */
    @Test
    void aThemeWithTheFirstPaletteStillRepaintsTheEditor() throws Exception {
        AegisTheme ocean = theme("""
            { "name": "Ocean", "description": "Dark blue panels with a teal accent.", "format": 1,
              "global": { "accent": "#2EC4B6", "background": "#0B1320", "surface": "#13203A",
                          "surface.raised": "#1C2E52", "surface.hover": "#27406E", "button.radius": 4 } }
            """);
        AegisStyle style = ocean.globalStyle();
        float[] teal = { 0x2E / 255.0f, 0xC4 / 255.0f, 0xB6 / 255.0f, 1.0f };
        assertArrayEquals(teal, style.tabsAccent, 0.003f);
        assertArrayEquals(teal, style.toggleSelected, 0.003f);
        assertArrayEquals(teal, style.buttonPrimary, 0.003f);
        readable("text on another accent", style.menuHighlightText, style.menuHighlight);
    }

    @Test
    void aScopedRuleDressesOnlyTheWidgetItNames() throws Exception {
        int viewport = screens.columnPanel("viewport");
        int play = ae.button(viewport, "buttonPlay", "Play");
        int stop = ae.button(viewport, "buttonStop", "Stop");
        shell.layout.attach(viewport, shell.root);

        ae.applyTheme(theme("""
            { "name": "Test", "format": 1,
              "global": { "button.padding.x": 20 },
              "danger": "#FF0000",
              "viewport.buttonStop.fill": "@danger"
            }
            """), shell.root);

        assertSame(ae.style(), ae.styleOf(play), "no rule reaches it: it shares the global style");
        assertNotSame(ae.style(), ae.styleOf(stop));
        assertArrayEquals(new float[] { 1.0f, 0.0f, 0.0f, 1.0f }, ae.styleOf(stop).buttonFill, 0.001f);
        assertEquals(20.0f, ae.styleOf(stop).buttonPaddingX, "its own style still starts from the global values");
    }

    @Test
    void aWidgetKeepsItsDressingWhenALayoutMovesIt() throws Exception {
        int viewport = screens.columnPanel("viewport");
        int toolbar  = screens.rowPanel("toolbar");
        int stop = ae.button(viewport, "buttonStop", "Stop");
        shell.layout.attach(viewport, shell.root);
        shell.layout.attach(toolbar, shell.root);
        shell.layout.attach(stop, toolbar);

        ae.applyTheme(theme("""
            { "name": "Test", "format": 1,
              "viewport.buttonStop.fill": "#FF0000",
              "toolbar.button.fill": "#00FF00"
            }
            """), shell.root);

        assertArrayEquals(new float[] { 1.0f, 0.0f, 0.0f, 1.0f }, ae.styleOf(stop).buttonFill, 0.001f);
    }

    @Test
    void aThemeWithMorePaddingMakesAButtonLarger() throws Exception {
        int play = ae.button(shell.root, "buttonPlay", "Play");
        float before = shell.layout.requestedWidth(play);

        ae.applyTheme(theme("""
            { "name": "Test", "format": 1, "global": { "button.padding.x": 30 } }
            """), shell.root);

        assertEquals(before + (30.0f - new AegisStyle().buttonPaddingX) * 2.0f, shell.layout.requestedWidth(play));
    }

    @Test
    void whatIsNotJsonIsUnusable() {
        assertThrows(AegisTheme.Unusable.class, () -> theme("{ \"name\": "));
    }

    private static AegisTheme theme(String text) throws AegisTheme.Unusable {
        return AegisTheme.parse(new StringReader(text), "test");
    }
}
