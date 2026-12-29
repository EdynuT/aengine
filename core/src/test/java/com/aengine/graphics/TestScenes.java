package com.aengine.graphics;

import com.aengine.ecs.EntityTree;
import com.aengine.ecs.Registry;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.ecs.components.SpriteComponent;
import com.aengine.ecs.components.TransformComponent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Random;

/** What the backends are asked to draw, by the programs that look at them. No scene is its own mirror image. */
final class TestScenes {

    static final Vector4f BACKGROUND = new Vector4f(0.10f, 0.11f, 0.13f, 1.0f);

    private static final Vector3f NONE = new Vector3f();
    private static final Vector4f GRID = new Vector4f(0.0f, 0.0f, 0.0f, 1.0f);

    /** Draws an image over a rectangle, sampled as a texture. */
    private static final String IMAGE_VERTEX = """
        #version 330 core
        layout (location = 0) in vec2 a_Corner;
        layout (std140, binding = 1) uniform Draw { vec4 u_Rectangle; };
        out vec2 v_TexCoord;
        void main() {
            v_TexCoord = mix(u_Rectangle.xy, u_Rectangle.zw, a_Corner);
            gl_Position = vec4(v_TexCoord * 2.0 - 1.0, 0.0, 1.0);
        }""";
    private static final String IMAGE_FRAGMENT = """
        #version 330 core
        in vec2 v_TexCoord;
        layout (binding = 0) uniform sampler2D u_Image;
        out vec4 color;
        void main() { color = texture(u_Image, v_TexCoord); }""";

    private static ShaderAPI imageShader;
    private static PipelineAPI imagePipeline, clippedPipeline;
    private static MeshAPI corners;
    private static final UniformData RECTANGLE = new UniformData(16);

    private TestScenes() {}

    static void init() {
        Renderer2D.init();
        Renderer3D.init();
        VertexAttribute[] layout = { VertexAttribute.FLOAT2 };
        imageShader = RenderContext.createShader(IMAGE_VERTEX, IMAGE_FRAGMENT, true);
        imagePipeline = RenderContext.createPipeline(PipelineDescription.of(imageShader, layout));
        clippedPipeline = RenderContext.createPipeline(PipelineDescription.of(imageShader, layout).withScissor());
        corners = RenderContext.createMesh(new float[] { 0, 0, 1, 0, 1, 1, 0, 1 }, new int[] { 0, 1, 2, 2, 3, 0 }, layout);
    }

    /** A camera 14 units from the centre, looking at it from an angle around it, in degrees. */
    static Camera camera(float angle, float width, float height) {
        Camera camera = Camera.perspective(60.0f, width / height, 0.1f, 200.0f);
        float turn = (float) Math.toRadians(angle);
        camera.setPosition((float) Math.sin(turn) * 14.0f, 6.0f, (float) Math.cos(turn) * 14.0f);
        camera.setYaw(-90.0f - angle);
        camera.setPitch(-20.0f);
        return camera;
    }

    /** Two cubes and two sprites without perspective. One cube is nearer than both sprites, which are over it. */
    static void flat() {
        Camera camera = Camera.orthographic(-1, 1, -1, 1);
        camera.setOrthographic(10, (float) RenderScenes.WIDTH / RenderScenes.HEIGHT, -1000, 1000);
        camera.setPosition(1, 0, 0);
        Registry registry = new Registry();
        for (int i = 0; i < 4; i++) {
            int e = registry.createEntity();
            registry.addComponent(e, new TransformComponent(new Vector3f(i * 1.5f - 1, i * 0.4f, i == 0 ? 8 : -i),
                new Vector3f(20 * i, 30, 10), new Vector3f(2, 2, 2)));
            if (i % 2 == 0) registry.addComponent(e, new MeshComponent());
            else {
                SpriteComponent sprite = new SpriteComponent();
                sprite.color.set(0.2f + 0.2f * i, 0.7f, 0.3f, 0.6f);
                registry.addComponent(e, sprite);
            }
        }
        SceneRenderer scene = new SceneRenderer();
        scene.begin(camera);
        scene.entities(registry);
        scene.end();
    }

    /** Solid ground, cubes and sprites. */
    static Registry world() {
        Registry registry = new Registry();
        registry.setGroundSolid(true);
        for (int i = 0; i < 6; i++) {
            int e = registry.createEntity();
            registry.addComponent(e, new TransformComponent(new Vector3f(i * 1.8f - 5, i * 0.5f, -i),
                new Vector3f(15 * i, 30, 5), new Vector3f(1.5f, 1, 1)));
            if (i % 2 == 0) registry.addComponent(e, new MeshComponent());
            else {
                SpriteComponent sprite = new SpriteComponent();
                sprite.color.set(0.15f * i, 0.5f, 0.8f, 0.7f);
                registry.addComponent(e, sprite);
            }
        }
        return registry;
    }

    static void world(SceneRenderer renderer, Registry registry, Camera camera) {
        renderer.begin(camera);
        renderer.entities(registry);
        renderer.end();
    }

    /** 30 cubes turned and stretched; one is mirrored by a negative scale. */
    static void cubes(Camera camera) {
        Renderer3D.beginScene(camera);
        Random random = new Random(7);
        for (int i = 0; i < 30; i++) {
            Vector3f position = new Vector3f(random.nextFloat(-9, 9), random.nextFloat(0.5f, 5), random.nextFloat(-9, 7));
            Vector3f rotation = new Vector3f(random.nextFloat(360), random.nextFloat(360), random.nextFloat(360));
            Vector3f scale = new Vector3f(random.nextFloat(0.5f, 2.5f), random.nextFloat(0.5f, 2), random.nextFloat(0.5f, 2));
            if (i == 3) scale.x = -scale.x;
            Renderer3D.drawCube(position, rotation, scale, new Vector4f(random.nextFloat(), random.nextFloat(), random.nextFloat(), 1));
        }
        Renderer3D.endScene();
    }

    /** One cube. */
    static void cube(Camera camera) {
        Renderer3D.beginScene(camera);
        Renderer3D.drawCube(new Vector3f(3, 3, 1), new Vector3f(20, 40, 0), new Vector3f(2, 3, 1), new Vector4f(0.3f, 0.8f, 0.4f, 1));
        Renderer3D.endScene();
    }

    /** A selected cube with its outline, half hidden by another. */
    /** A cube inside another, inside another, each turned and scaled, and a quad inside the last. */
    static void nested(Camera camera) {
        Registry registry = new Registry();
        Matrix4f place = new Matrix4f();
        int parent = EntityTree.NONE;
        Renderer3D.beginScene(camera);
        for (int i = 0; i < 4; i++) {
            int entity = registry.createEntity();
            EntityTree.put(registry, entity, parent);
            registry.addComponent(entity, new TransformComponent(new Vector3f(i == 0 ? -3 : 1.6f, i == 0 ? 1 : 0.4f, 0),
                new Vector3f(10, 25, 15), i == 0 ? new Vector3f(2, 1.5f, 2) : new Vector3f(0.8f)));
            EntityTree.world(registry, entity, place);
            if (i < 3) Renderer3D.drawMesh(MeshComponent.CUBE, place, new Vector4f(0.3f + 0.2f * i, 0.6f, 0.9f - 0.2f * i, 1));
            else Renderer2D.drawEntityQuad(place, new SpriteComponent(new Vector4f(1, 0.8f, 0.2f, 1)));
            if (i == 1) Renderer3D.drawOutline(MeshComponent.CUBE, place, new Vector4f(1.0f, 0.6f, 0.1f, 1), 0.08f);
            parent = entity;
        }
        Renderer3D.endScene();
    }

    static void outline(Camera camera) {
        Renderer3D.beginScene(camera);
        Vector3f at = new Vector3f(-1.5f, 1.5f, 0), turned = new Vector3f(15, 30, 0), size = new Vector3f(3, 2, 2);
        Renderer3D.drawCube(at, turned, size, new Vector4f(0.2f, 0.5f, 0.9f, 1));
        Renderer3D.drawOutline(MeshComponent.CUBE, at, turned, size, new Vector4f(1.0f, 0.6f, 0.1f, 1), 0.08f);
        Renderer3D.drawCube(new Vector3f(0.5f, 1.0f, 3.0f), new Vector3f(0, 50, 10), new Vector3f(1.5f), new Vector4f(0.8f, 0.3f, 0.3f, 1));
        Renderer3D.endScene();
    }

    /** A grid, to go with another scene seen by the same camera. */
    static void grid(Camera camera) {
        Renderer3D.beginScene(camera);
        Renderer3D.drawGrid(NONE, new Vector3f(200, 1, 200), GRID);
        Renderer3D.endScene();
    }

    /**
     * Shows part of an image at the same place of what is drawn into.
     *
     * @param texture its handle
     * @param left    the part's edges, from 0 to 1, the origin at the bottom left
     */
    static void image(int texture, float left, float bottom, float right, float top) {
        draw(imagePipeline, texture, left, bottom, right, top);
    }

    /** Shows an image over all of what is drawn into, limited to a rectangle in pixels from the top left. */
    static void clippedImage(int texture, int x, int y, int width, int height) {
        RenderContext.device().setScissor(x, y, width, height);
        draw(clippedPipeline, texture, 0, 0, 1, 1);
    }

    private static void draw(PipelineAPI pipeline, int texture, float left, float bottom, float right, float top) {
        pipeline.bind();
        RenderContext.device().bindTexture(0, texture);
        pipeline.push(RECTANGLE.clear().vec4(new Vector4f(left, bottom, right, top)));
        corners.draw();
    }

    static void cleanup() {
        corners.cleanup();
        clippedPipeline.cleanup();
        imagePipeline.cleanup();
        imageShader.cleanup();
        Renderer3D.cleanup();
        Renderer2D.cleanup();
    }
}
