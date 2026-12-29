package com.aengine.editor.gui;

import static org.junit.jupiter.api.Assertions.*;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisText;
import com.aengine.aegis.AegisWidgets;
import com.aengine.core.Keys;
import com.aengine.ecs.Editable;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.*;
import com.aengine.ecs.serialization.ComponentRegistry;
import com.aengine.ecs.components.ColliderType;
import com.aengine.editor.UndoableEdit;
import com.google.gson.JsonObject;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.aengine.graphics.AssetManager;
import com.aengine.graphics.TextureAPI;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Inspector, given entities and worked by pointer and keys, with no window. */
class InspectorPanelTest {

    /** A component the engine does not have, as a plugin would bring. */
    public static class EngineComponent {
        @Editable(label = "Gears", min = 1, max = 8) public int gears = 5;
        @Editable(label = "Power", min = 0) public float power = 90.0f;
    }

    private Aegis aegis;
    private AegisLayout layout;
    private AegisWidgets ae;
    private InspectorPanel panel;
    private int root;
    private final Registry registry = new Registry();
    private final List<UndoableEdit> edits = new ArrayList<>();
    private int selected, other;
    private boolean playing, down;
    private float x, y;

    @BeforeEach
    void build() {
        build(ComponentRegistry.engine());
        selected = entity("Crate");
        other    = entity("Barrel");
        frame();
        frame();
    }

    private void build(ComponentRegistry components) {
        aegis = Aegis.headless(8192);
        layout = aegis.layout();
        ae = aegis.widgets();
        aegis.loadFont("/fonts/IBMPlex/IBMPlexSans-Regular.ttf", 17.0f, 512, 128);
        aegis.loadFont(AegisText.TITLE, "/fonts/IBMPlex/IBMPlexSans-SemiBold.ttf", 17.0f, 512, 128);
        aegis.loadIcons("/icons/icons.json", 18.0f);
        panel = new InspectorPanel(aegis.screens(), ae, layout, aegis.tree(), components);
        root = find("inspector");
    }

    private int entity(String name) {
        int id = registry.createEntity();
        registry.addComponent(id, new NameComponent(name));
        registry.addComponent(id, new TransformComponent());
        return id;
    }

    private int find(String name) {
        for (int n = 0; n < layout.nodeCount(); n++) if (name.equals(layout.nodeName(n))) return n;
        return fail("there is no " + name);
    }

    private boolean isShown(String name) {
        for (int n = find(name); n != AegisLayout.NONE; n = layout.parent(n)) if (layout.isHidden(n)) return false;
        return true;
    }

    private void frame() {
        panel.show(registry, selected, playing);
        aegis.begin(340, 2400, 1);
        layout.solve(root, 0, 0, 340, 2400);
        aegis.tree().update(root, x, y, down);
        ae.update(root);
        panel.readChanges();
        ae.draw(root);
        panel.apply(registry, edits::add);
    }

    private void click(String name) {
        int node = find(name);
        x = layout.x(node) + layout.width(node) * 0.5f;
        y = layout.y(node) + layout.height(node) * 0.5f;
        frame();
        down = true;
        frame();
        down = false;
        frame();
        frame();
    }

    private void key(int key) {
        ae.key(key, 0, false);
        frame();
    }

    /** Replaces what a field holds, without confirming it. */
    private void type(String field, String text) {
        aegis.tree().focus(find(field));
        frame();
        ae.key(Keys.A, Keys.MOD_CONTROL, false);
        ae.key(Keys.BACKSPACE, 0, false);
        text.codePoints().forEach(ae::character);
        frame();
    }

    private void enter(String field, String text) {
        type(field, text);
        key(Keys.ENTER);
        frame();
    }

    private void undo() {
        edits.removeLast().undo();
        aegis.tree().focus(AegisLayout.NONE);
        frame();
        frame();
    }

    private <T> T of(int entity, Class<T> type) { return registry.getComponent(entity, type); }

    private float spinner(String name) { return ae.spinnerValue(find(name)); }

    @Test
    void everyRegisteredComponentHasASection() {
        for (Class<?> type : ComponentRegistry.engine().types()) {
            if (type == NameComponent.class) continue;   // the field at the top
            find("section" + type.getSimpleName().replace("Component", ""));
        }
        find("fieldName");
        find("sliderSpriteColorA");
        find("spinnerTransformPositionX");
        find("comboColliderType");
    }

    @Test
    void aComponentRegisteredInATestIsShownWithoutTouchingThePanel() {
        ComponentRegistry components = new ComponentRegistry();
        components.register(NameComponent.class, null);
        components.register(EngineComponent.class, null);
        build(components);
        registry.addComponent(selected, new EngineComponent());
        frame();
        frame();
        assertTrue(isShown("spinnerEngineGears"));
        enter("spinnerEngineGears", "12");
        assertEquals(8, of(selected, EngineComponent.class).gears, "the most it takes");
    }

    @Test
    void onlyWhatTheEntityHasIsShown() {
        registry.addComponent(selected, new MeshComponent());
        frame();
        assertTrue(isShown("sectionTransform") && isShown("sectionMesh"));
        assertFalse(isShown("sectionSprite") || isShown("sectionCollider"));
        selected = other;
        frame();
        assertFalse(isShown("sectionMesh"));
        selected = InspectorPanel.NONE;
        frame();
        assertTrue(isShown("labelNothingSelected"));
        assertFalse(isShown("fieldName"));
    }

    @Test
    void aFittedSizeIsShownAndNotEditedAndUndoGivesTheUsersBack() {
        ColliderComponent collider = new ColliderComponent();
        collider.size.set(3, 2, 1);
        registry.addComponent(selected, collider);
        frame();
        frame();
        float box = layout.y(find("checkboxColliderFitted"));
        assertTrue(layout.y(find("labelColliderSize")) < box && box < layout.y(find("spinnerColliderSizeX")), "between the name and the numbers");
        assertTrue(ae.isEnabled(find("spinnerColliderSizeX")));

        click("checkboxColliderFitted");
        assertTrue(collider.fitted);
        collider.fit(new Vector3f(8, 8, 8));
        frame();
        assertEquals(4, spinner("spinnerColliderSizeX"));
        assertFalse(ae.isEnabled(find("spinnerColliderSizeX")));

        undo();
        assertFalse(collider.fitted);
        assertEquals(new Vector3f(3, 2, 1), collider.size);
        frame();
        assertTrue(ae.isEnabled(find("spinnerColliderSizeX")));

        click("checkboxColliderFitted");
        collider.fit(new Vector3f(8, 8, 8));
        frame();
        click("checkboxColliderFitted");
        assertEquals(new Vector3f(4, 4, 4), collider.size, "turned off, it goes on from there");
    }

    @Test
    void eachKindOfFieldIsEditedAndUndone() {
        RigidbodyComponent body = new RigidbodyComponent();
        ColliderComponent collider = new ColliderComponent();
        collider.type = ColliderType.AABB;
        AudioSourceComponent sound = new AudioSourceComponent();
        SpriteComponent sprite = new SpriteComponent();
        registry.addComponent(selected, body);
        registry.addComponent(selected, collider);
        registry.addComponent(selected, sound);
        registry.addComponent(selected, sprite);
        frame();
        frame();

        enter("spinnerRigidbodyMass", "7.5");
        assertEquals(7.5f, body.mass);
        undo();
        assertEquals(1.0f, body.mass);
        assertEquals(1.0f, spinner("spinnerRigidbodyMass"));

        click("checkboxRigidbodyIsKinematic");
        assertTrue(body.isKinematic);
        undo();
        assertFalse(body.isKinematic);
        assertFalse(ae.isChecked(find("checkboxRigidbodyIsKinematic")));

        aegis.tree().focus(find("comboColliderType"));
        key(Keys.ENTER);
        key(Keys.DOWN);
        key(Keys.ENTER);
        assertEquals(ColliderType.values()[1], collider.type);
        undo();
        assertEquals(ColliderType.AABB, collider.type);

        enter("fieldAudioSourceAudioPath", " boom ");
        assertEquals("boom", sound.audioPath);
        assertEquals("boom", ae.text(find("fieldAudioSourceAudioPath")).toString());
        undo();
        assertNull(sound.audioPath);
        assertEquals("", ae.text(find("fieldAudioSourceAudioPath")).toString());

        TransformComponent t = of(selected, TransformComponent.class);
        t.position.set(0.12345f, 2, 3);
        frame();
        enter("spinnerTransformPositionY", "9");
        assertEquals(new Vector3f(0.12345f, 9, 3), t.position, "the others exactly as they were");
        undo();
        assertEquals(new Vector3f(0.12345f, 2, 3), t.position);

        enter("spinnerSpriteColorG", "51");
        assertEquals(0.2f, sprite.color.y, 1e-6f);
        assertEquals(51.0f, ae.sliderValue(find("sliderSpriteColorG")));
        undo();
        assertEquals(1.0f, sprite.color.y);

        aegis.tree().focus(find("sliderSpriteColorA"));
        key(Keys.HOME);
        assertEquals(0.0f, sprite.color.w);
        assertEquals(0.0f, spinner("spinnerSpriteColorA"));

        enter("fieldName", "Box");
        assertEquals("Box", of(selected, NameComponent.class).name);
        undo();
        assertEquals("Crate", of(selected, NameComponent.class).name);
    }

    /** The grey of what has no texture would darken an image; a colour the user chose is a tint. */
    @Test
    void anImageGivenToAGreyQuadIsNotDarkened() throws ReflectiveOperationException {
        var cached = AssetManager.class.getDeclaredField("textureCache");   // a real one needs a GPU
        cached.setAccessible(true);
        @SuppressWarnings("unchecked") var textures = (Map<String, TextureAPI>) cached.get(null);
        textures.put("a.png", (TextureAPI) Proxy.newProxyInstance(TextureAPI.class.getClassLoader(),
            new Class<?>[] { TextureAPI.class }, (proxy, method, args) -> null));
        SpriteComponent sprite = (SpriteComponent) ComponentRegistry.engine().create(SpriteComponent.class);
        registry.addComponent(selected, sprite);
        frame();
        frame();
        assertEquals(SpriteComponent.UNTEXTURED, sprite.color);

        enter("fieldSpriteTexture", "a.png");
        assertEquals("a.png", sprite.texturePath);
        assertEquals(new Vector4f(1), sprite.color);
        assertEquals(1, edits.size());
        undo();
        assertNull(sprite.texturePath);
        assertEquals(SpriteComponent.UNTEXTURED, sprite.color);

        sprite.color.set(0.2f, 0.4f, 0.6f, 1);
        frame();
        enter("fieldSpriteTexture", "a.png");
        assertEquals(new Vector4f(0.2f, 0.4f, 0.6f, 1), sprite.color);
        textures.remove("a.png");
    }

    @Test
    void anEmptyNameIsNotTaken() {
        enter("fieldName", "  ");
        assertEquals("Crate", of(selected, NameComponent.class).name);
        assertEquals("Crate", ae.text(find("fieldName")).toString());
        assertTrue(edits.isEmpty());
    }

    /** To each side first, then up and down, as a view is turned; a place and a scale are in the usual order. */
    @Test
    void aRotationIsShownWithYBeforeX() {
        for (String field : new String[] { "Position", "Scale" }) {
            assertTrue(x(field + "X") < x(field + "Y") && x(field + "Y") < x(field + "Z"), field);
        }
        assertTrue(x("RotationY") < x("RotationX") && x("RotationX") < x("RotationZ"));

        TransformComponent t = of(selected, TransformComponent.class);
        t.rotation.set(10, 20, 30);
        frame();
        frame();
        assertEquals(10.0f, spinner("spinnerTransformRotationX"));
        assertEquals(20.0f, spinner("spinnerTransformRotationY"));
    }

    private float x(String field) { return layout.x(find("spinnerTransform" + field)); }

    @Test
    void anAngleGoesRoundAndIsNotAnEditByBeingShown() {
        TransformComponent t = of(selected, TransformComponent.class);
        t.rotation.y = 270.0f;
        frame();
        frame();
        assertEquals(-90.0f, spinner("spinnerTransformRotationY"));
        assertEquals(270.0f, t.rotation.y);
        assertTrue(edits.isEmpty());
    }

    @Test
    void theMenuListsOnlyWhatIsMissing() {
        click("buttonAddComponent");
        assertTrue(ae.isMenuOpen(find("menuAddComponent")));
        assertTrue(layout.isHidden(find("menuItemName")) && layout.isHidden(find("menuItemTransform")));
        assertFalse(layout.isHidden(find("menuItemMesh")));
        click("menuItemMesh");
        assertNotNull(of(selected, MeshComponent.class));
        assertTrue(isShown("sectionMesh"));
        assertTrue(layout.isHidden(find("menuItemMesh")));
        undo();
        assertNull(of(selected, MeshComponent.class));
    }

    @Test
    void aSectionsMenuRemovesItsComponentOrPutsItsValuesBack() {
        RigidbodyComponent body = new RigidbodyComponent();
        body.mass = 5;
        body.friction = 0.9f;
        registry.addComponent(selected, body);
        frame();
        frame();
        click("buttonRigidbodyMore");
        click("menuItemReset");
        assertEquals(1.0f, body.mass);
        assertEquals(0.2f, body.friction);
        assertEquals(1, edits.size(), "one step to undo");
        undo();
        assertEquals(5.0f, body.mass);
        assertEquals(0.9f, body.friction);
        click("buttonRigidbodyMore");
        click("menuItemRemove");
        assertNull(of(selected, RigidbodyComponent.class));
        undo();
        assertSame(body, of(selected, RigidbodyComponent.class));
        click("buttonTransformMore");
        click("menuItemRemove");
        assertNotNull(of(selected, TransformComponent.class), "an entity keeps its place");
    }

    @Test
    void aValueMovedByPhysicsShowsAndIsNotAnEdit() {
        playing = true;
        TransformComponent t = of(selected, TransformComponent.class);
        for (int i = 0; i < 20; i++) {
            t.position.y = i * 0.3337f;
            frame();
        }
        assertEquals(6.34f, spinner("spinnerTransformPositionY"), 0.001f);
        assertEquals(19 * 0.3337f, t.position.y);
        assertTrue(edits.isEmpty());
    }

    @Test
    void aNumberBeingTypedIsNotOverwritten() {
        TransformComponent t = of(selected, TransformComponent.class);
        type("spinnerTransformPositionX", "4");
        t.position.x = 1.0f;
        frame();
        assertEquals("4", ae.text(find("spinnerTransformPositionX")).toString());
        key(Keys.ENTER);
        assertEquals(4.0f, t.position.x);
    }

    @Test
    void choosingAnotherEntityWhileTypingAppliesToTheOneBefore() {
        int crate = selected;
        type("spinnerTransformPositionX", "4");
        selected = other;
        frame();
        frame();
        assertEquals(4.0f, of(crate, TransformComponent.class).position.x);
        assertEquals(0.0f, of(other, TransformComponent.class).position.x);
        assertEquals(0.0f, spinner("spinnerTransformPositionX"));
        type("fieldName", "Keg");
        selected = crate;
        frame();
        frame();
        assertEquals("Keg", of(other, NameComponent.class).name);
        assertEquals("Crate", ae.text(find("fieldName")).toString());
        assertEquals(2, edits.size());
    }

    /** Both are taken: the number as its field is left, and the tick that made it be left. */
    @Test
    void aNumberTypedAndACheckboxClickedAreBothApplied() {
        RigidbodyComponent body = new RigidbodyComponent();
        registry.addComponent(selected, body);
        frame();
        frame();
        type("spinnerRigidbodyMass", "3");
        click("checkboxRigidbodyIsKinematic");
        assertEquals(3.0f, body.mass);
        assertTrue(body.isKinematic);
        assertEquals(2, edits.size());
    }

    @Test
    void aComponentTheEngineDoesNotKnowIsNamed() {
        assertFalse(isShown("labelUnknown"));
        UnknownComponents unknown = new UnknownComponents();
        unknown.data.add("LightComponent", new JsonObject());
        JsonObject glow = new JsonObject();
        glow.addProperty("glow", 1);
        unknown.data.add("MeshComponent", glow);
        registry.addComponent(selected, unknown);
        frame();
        assertTrue(isShown("labelUnknown"));
        assertEquals(List.of("LightComponent", "MeshComponent.glow"), panel.names(unknown));
        assertTrue(isShown("labelUnknownName1") && isShown("labelUnknownName2"));
        assertFalse(isShown("labelUnknownName3"));
        selected = other;
        frame();
        assertFalse(isShown("labelUnknown") || isShown("labelUnknownName1"));
    }

    @Test
    void aPathOfNoFileIsMarked() {
        registry.addComponent(selected, new ScriptComponent());
        frame();
        enter("fieldScriptScriptPath", "assets://scripts/none.lua");
        assertTrue(ae.isInvalid(find("fieldScriptScriptPath")));
        assertTrue(isShown("labelScriptScriptPathMissing"));
        enter("fieldScriptScriptPath", "");
        assertFalse(ae.isInvalid(find("fieldScriptScriptPath")));
        assertFalse(isShown("labelScriptScriptPathMissing"));
    }

    @Test
    void whilePlayingNothingIsAddedOrRemoved() {
        registry.addComponent(selected, new MeshComponent());
        playing = true;
        frame();
        frame();
        click("buttonAddComponent");
        assertFalse(ae.isMenuOpen(find("menuAddComponent")));
        click("buttonMeshMore");
        assertFalse(ae.isMenuOpen(find("menuComponent")));
        enter("spinnerTransformPositionX", "2");
        assertEquals(2.0f, of(selected, TransformComponent.class).position.x, "values can be tried");
    }

    @Test
    void aFrameWithAnEntitySelectedAllocatesNothing() {
        registry.addComponent(selected, new SpriteComponent());
        registry.addComponent(selected, new RigidbodyComponent());
        registry.addComponent(selected, new ColliderComponent());
        registry.addComponent(selected, new AudioSourceComponent());
        java.util.function.Consumer<UndoableEdit> record = edits::add;
        TransformComponent t = of(selected, TransformComponent.class);
        for (int i = 0; i < 20_000; i++) showAndApply(t, i, record);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000; i++) showAndApply(t, i, record);
        assertEquals(0, (threads.getCurrentThreadAllocatedBytes() - before) / 1_000);
        assertTrue(edits.isEmpty());
    }

    private void showAndApply(TransformComponent t, int i, java.util.function.Consumer<UndoableEdit> record) {
        t.position.x = i;
        panel.show(registry, selected, false);
        panel.apply(registry, record);
    }
}
