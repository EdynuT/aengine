package com.aengine.editor.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisLayoutFile;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisText;
import com.aengine.aegis.AegisWidgets;
import com.aengine.editor.EditorActions;
import com.aengine.editor.FakeEditor;
import com.aengine.utils.Logger;
import com.google.gson.JsonParser;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The factory layout, built with the editor's own bars and no window. */
class FactoryLayoutTest {

    private static final String[] PANELS = { "menu", "toolbar", "hierarchy", "viewport", "game", "assets", "console", "inspector", "status" };

    @TempDir Path user;

    private final Aegis aegis = Aegis.headless(1024);
    private final AegisLayout layout = aegis.layout();
    private final AegisScreens screens = aegis.screens();
    private Toolbar toolbar;
    private MenuBar menus;
    private int root;   // 0 until built: the menu bar has that handle

    @BeforeEach
    void registerThePanels() {
        System.setProperty("aengine.userdata", user.toString());
        AegisWidgets ae = aegis.widgets();
        aegis.loadFont("/fonts/IBMPlex/IBMPlexSans-Regular.ttf", 17.0f, 512, 128);
        aegis.loadFont(AegisText.TITLE, "/fonts/IBMPlex/IBMPlexSans-SemiBold.ttf", 17.0f, 512, 128);
        aegis.loadIcons("/icons/icons.json", 18.0f);
        FakeEditor editor = new FakeEditor();
        EditorActions.register(aegis.actions(), editor, editor);
        menus   = new MenuBar(screens, ae, layout);
        toolbar = new Toolbar(screens, ae, layout);
        new StatusBar(screens, ae, layout, editor);
        for (String name : new String[] { "viewport", "game", "assets", "console" }) screens.columnPanel(name);
        new HierarchyPanel(screens, ae, layout);
        new InspectorPanel(screens, ae, layout, aegis.tree(), com.aengine.ecs.serialization.ComponentRegistry.engine());
        screens.retirePanel("output", "the Console will show the whole log");
        menus.showScene("scene_3d.scene", "/project");
        menus.showLayout("Factory");
    }

    @AfterEach
    void putThemBack() { System.clearProperty("aengine.userdata"); }

    @Test
    void theInspectorHasTheFullHeight() {
        build(FactoryLayout.read(), 1600, 900);
        assertEquals(bottom("assets"), bottom("inspector"), 0.5f);
        assertEquals(y("hierarchy"), y("inspector"), 0.5f);
        assertEquals(336.0f, layout.width(node("inspector")), 0.5f);
        assertEquals(262.0f, layout.width(node("hierarchy")), 0.5f);
    }

    @Test
    void assetsAndConsoleAreUnderTheHierarchyAndTheScene() {
        build(FactoryLayout.read(), 1600, 900);
        assertTrue(y("assets") > bottom("hierarchy") && y("assets") > bottom("viewport"));
        assertEquals(x("hierarchy"), x("assets"), 0.5f);
        assertEquals(right("viewport"), right("assets"), 0.5f);
        assertEquals(screens.paneOf("assets"), screens.paneOf("console"), "two tabs of one dock");
    }

    @Test
    void everyPanelIsInItAndItFitsIn1280By720() {
        build(FactoryLayout.read(), 1280, 720);
        for (String name : PANELS) {
            assertTrue(screens.paneOf(name) != AegisLayout.NONE || layout.parent(node(name)) != AegisLayout.NONE, name + " is shown");
            if (name.equals("console") || name.equals("game")) continue;   // behind the assets, and the scene
            assertTrue(x(name) >= 0.0f && right(name) <= 1280.5f && y(name) >= 0.0f && bottom(name) <= 720.5f, name + " is inside the window");
        }
        assertTrue(layout.width(node("viewport")) > 600.0f && layout.height(node("viewport")) > 300.0f, "the scene has room");
    }

    /** The rest is for the panels to come, plugins' components, and the project's own layouts. */
    @Test
    void theEditorUsesLessThanThreeQuartersOfTheNodes() {
        build(FactoryLayout.read(), 1280, 720);
        assertTrue(layout.nodeCount() < Aegis.LAYOUT_NODES * 3 / 4, layout.nodeCount() + " of " + Aegis.LAYOUT_NODES);
    }

    @Test
    void playAndTheScenesNameAreInTheMiddle() {
        build(FactoryLayout.read(), 1600, 900);
        int pause = child("toolbar", "togglePause"), scene = child("menu", "labelScene");
        assertEquals(800.0f, layout.x(pause) + layout.width(pause) * 0.5f, 2.0f);
        assertEquals(800.0f, layout.x(scene) + layout.width(scene) * 0.5f, 2.0f);
    }

    /** Before version 2 there was an Output panel, which the layout guide put beside the Console. */
    @Test
    void aLayoutThatNamesTheOutputPanelStillBuilds() throws Exception {
        String[] docks = { "{ \"type\": \"tabs\", \"height\": 200, \"panels\": [\"console\", \"output\"], \"closed\": [\"output\"] }",
            "{ \"type\": \"tabs\", \"height\": 200, \"panels\": [\"console\"] }, { \"type\": \"tabs\", \"height\": 100, \"panels\": [\"output\"] }",
            "{ \"type\": \"tabs\", \"height\": 200, \"panels\": [\"console\"] }, { \"type\": \"panel\", \"panel\": \"output\", \"height\": 100 }" };
        for (String dock : docks) {
            AegisLayoutFile old = AegisLayoutFile.parse(new StringReader("""
                { "name": "Old", "format": 1, "screens": { "editor": { "root": { "type": "column", "alignX": "stretch", "children": [
                    { "type": "panel", "panel": "menu", "height": 28 },
                    { "type": "tabs", "grow": 1, "panels": ["viewport"] }, %s
                ] } } } }
                """.formatted(dock)), "old layout");
            build(old, 1280, 720);
            assertSame(old, screens.builtFrom("editor"));
            assertEquals(720.0f, bottom("console"), 0.5f, dock);
            assertFalse(screens.describe("editor").toString().contains("output"), "nor is it written down again");
        }
    }

    @Test
    void anArrangementOfTheOldFactoryLayoutIsSetAside() throws Exception {
        Path old = user.resolve("arrangements/factory/factory.json");
        Files.createDirectories(old.getParent());
        Files.writeString(old, "{ \"name\": \"Factory\", \"format\": 1, \"screens\": { \"editor\":"
            + " { \"root\": { \"type\": \"panel\", \"panel\": \"viewport\" } } } }");
        AegisLayoutFile[] inLine = ShellFiles.loadLayouts(ShellFiles.Choice.FACTORY);
        assertEquals(1, inLine.length);
        assertEquals(FactoryLayout.SOURCE, inLine[0].source());

        build(FactoryLayout.read(), 1280, 720);
        ShellFiles.saveArrangement(ShellFiles.Choice.FACTORY, "Factory", "editor", screens.describe("editor"));
        assertEquals(2, ShellFiles.loadLayouts(ShellFiles.Choice.FACTORY).length, "one of this version is used");
        assertTrue(Files.exists(old), "and the old one is left where it is");
    }

    /** The guide shows the factory layout whole, and arrangements to copy: all of them work as written. */
    @Test
    void theLayoutGuidesExamplesBuild() throws Exception {
        String guide = Files.readString(Path.of("../docs/LAYOUT_GUIDE.md"));
        String factory = block(guide, "## 11. ");
        assertEquals(JsonParser.parseString(FactoryLayout.TEXT), JsonParser.parseString(factory));

        String middle = factory.substring(factory.indexOf("{ \"type\": \"row\""), factory.indexOf("{ \"type\": \"panel\", \"panel\": \"status\""));
        String bars   = factory.substring(factory.indexOf("{ \"type\": \"panel\", \"panel\": \"menu\""), factory.indexOf("{ \"type\": \"row\""));
        for (String layout : new String[] {
            factory.replace(middle, block(guide, "**Arranged as Unreal's.**") + ","),
            factory.replace(bars, block(guide, "**The menu bar inside the toolbar**") + ",") }) {
            AegisLayoutFile file = AegisLayoutFile.parse(new StringReader(layout), "the guide");
            int before = Logger.warnings();
            build(file, 1280, 720);
            assertSame(file, screens.builtFrom("editor"));
            assertEquals(before, Logger.warnings(), "nothing to warn of");
        }
    }

    /** The first block of JSON after a heading. */
    private static String block(String guide, String heading) {
        int start = guide.indexOf("```json\n", guide.indexOf(heading)) + 8;
        return guide.substring(start, guide.indexOf("```", start));
    }

    private void build(AegisLayoutFile file, int width, int height) {
        root = root == 0 ? screens.build("editor", file) : screens.rebuild("editor", file);
        for (int frame = 0; frame < 3; frame++) {
            menus.beginFrame();
            toolbar.beginFrame();
            layout.solve(root, 0.0f, 0.0f, width, height);
        }
    }

    /** What stands for a panel on the screen: its pane when it is in tabs. */
    private int node(String panel) {
        int pane = screens.paneOf(panel);
        return pane != AegisLayout.NONE ? pane : screens.panel(panel);
    }

    private int child(String panel, String name) {
        for (int c = layout.firstChild(screens.panel(panel)); c != AegisLayout.NONE; c = layout.nextSibling(c)) {
            if (name.equals(layout.nodeName(c))) return c;
        }
        return fail(panel + " has no " + name);
    }

    private float x(String panel)      { return layout.x(node(panel)); }
    private float y(String panel)      { return layout.y(node(panel)); }
    private float right(String panel)  { return x(panel) + layout.width(node(panel)); }
    private float bottom(String panel) { return y(panel) + layout.height(node(panel)); }
}
