package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.utils.FileUtils;
import com.aengine.utils.Logger;

/**
 * Draws simple 3D geometry — a grid (the editor's) and lit meshes — alongside
 * the 2D batch.
 *
 * <p>Each call is its own draw, not batched. Before drawing, it flushes
 * {@link Renderer2D} so quads queued earlier go through the depth buffer first.
 * {@link #beginScene} also starts the 2D renderer, so a 3D frame is framed with this
 * class's {@code beginScene}/{@code endScene} and may mix both kinds of drawing.</p>
 *
 * <p>Requires {@link Renderer2D#init()} as well as {@link #init()}. All state is static,
 * and every method must run on the render thread. Everything is tested against depth, each kind
 * of draw through its own {@link PipelineAPI}.</p>
 *
 * <p>Meshes are lit by one directional light and an ambient term, both fixed for now, so a
 * mesh's faces are told apart by their shading.</p>
 */
public class Renderer3D {

    private static ShaderAPI gridShader;

    /** Shader for meshes: position and normal in, colour lit by the {@link SceneUniforms} light out. */
    private static ShaderAPI litShader;

    private static PipelineAPI gridPipeline;
    private static PipelineAPI meshPipeline;
    /** The mesh pipeline showing only the far side: see {@link #drawOutline}. */
    private static PipelineAPI outlinePipeline;

    /** The mesh of {@link Primitives#plane}, for the ground; not one an entity is offered. */
    static final String PLANE = "plane";

    /** The built-in meshes, by the name a {@link MeshComponent} gives. */
    private static final java.util.Map<String, MeshAPI> meshes = new java.util.HashMap<>();

    /** Scratch model matrix for {@link #drawGrid} and {@link #drawMesh}; render thread only. */
    private static final Matrix4f TRANSFORM = new Matrix4f();

    /** What {@link PipelineAPI#push} takes for the grid and for meshes; render thread only. */
    private static final UniformData DRAW = new UniformData(PipelineAPI.MAX_PUSH_BYTES);

    /** Scratch scale for {@link #drawOutline}; render thread only. */
    private static final Matrix4f OUTLINED = new Matrix4f();
    private static final Vector3f SIDE = new Vector3f(), OTHER_SIDE = new Vector3f();
    private static final Vector4f[] GROWN = { new Vector4f(), new Vector4f(), new Vector4f() };

    private static final VertexAttribute[] GRID_LAYOUT = { VertexAttribute.FLOAT3 };

    /** The plane the grid shader draws on: a 1x1 quad lying in XZ. */
    private static MeshAPI gridPlane;

    private Renderer3D() {}

    /** Compiles the grid and mesh shaders, creates their pipelines and uploads the plane and the built-in meshes. */
    public static void init() {
        Logger.info(Logger.System.RENDERER, "Initializing core 3D Projection Subsystem...");
        
        String vertSrc = FileUtils.readResource("/shaders/engine/grid.vert");
        String fragSrc = FileUtils.readResource("/shaders/engine/grid.frag");
        gridShader = RenderContext.createShader(vertSrc, fragSrc, true);
        gridPipeline = RenderContext.createPipeline(PipelineDescription.of(gridShader, GRID_LAYOUT).withDepth().withBlend());

        // Mesh shader. Kept inline rather than in a resource file because it is short: transform
        // the vertex and its normal, then a diffuse term from one directional light plus ambient.
        String litDraw =
            "layout (std140, binding = 1) uniform Draw {\n" +
            "    mat4  u_Transform;\n" +
            "    vec4  u_Color;\n" +
            "    float u_Shading;\n" +   // 1 lit by the scene, 0 the colour as given
            "    float u_Squares;\n" +   // 1 with the squares of what has no texture, 0 without
            "};\n";

        String litVert =
            "#version 330 core\n" +
            "layout (location = 0) in vec3 a_Position;\n" +
            "layout (location = 1) in vec3 a_Normal;\n" +
            "layout (std140, binding = 0) uniform Scene { mat4 u_ViewProjection; vec3 u_LightDirection; float u_Ambient; };\n" +
            litDraw +
            "out vec3 v_Normal;\n" +
            "out vec3 v_OwnNormal;\n" +
            "out vec3 v_Place;\n" +
            "void main() {\n" +
            "    // The normal matrix keeps normals perpendicular under non-uniform scale.\n" +
            "    v_Normal = mat3(transpose(inverse(u_Transform))) * a_Normal;\n" +
            "    v_OwnNormal = a_Normal;\n" +
            "    v_Place = a_Position * vec3(length(u_Transform[0].xyz), length(u_Transform[1].xyz), length(u_Transform[2].xyz));\n" +
            "    gl_Position = u_ViewProjection * u_Transform * vec4(a_Position, 1.0);\n" +
            "}";

        String litFrag =
            "#version 330 core\n" +
            "in vec3 v_Normal;\n" +
            "in vec3 v_OwnNormal;\n" +
            "in vec3 v_Place;\n" +
            "out vec4 FragColor;\n" +
            "layout (std140, binding = 0) uniform Scene { mat4 u_ViewProjection; vec3 u_LightDirection; float u_Ambient; };\n" +
            litDraw + FileUtils.readResource("/shaders/engine/squares.glsl") +
            "void main() {\n" +
            "    float diffuse = max(dot(normalize(v_Normal), u_LightDirection), 0.0);\n" +
            "    float light = u_Ambient + (1.0 - u_Ambient) * diffuse;\n" +
            "    float lines = mix(1.0, squares(v_Place, v_OwnNormal), u_Squares);\n" +
            "    FragColor = vec4(u_Color.rgb * mix(1.0, light, u_Shading) * lines, u_Color.a);\n" +
            "}";

        litShader = RenderContext.createShader(litVert, litFrag, true);
        PipelineDescription lit = PipelineDescription.of(litShader, Primitives.LAYOUT).withDepth();
        meshPipeline    = RenderContext.createPipeline(lit);
        outlinePipeline = RenderContext.createPipeline(lit.withCull(CullMode.FRONT));

        // Upload the structural floor quad directly to VRAM once
        setupGridHardware();

        Primitives.MeshData cube = Primitives.cube();
        meshes.put(MeshComponent.CUBE, RenderContext.createMesh(cube.vertices(), cube.indices(), Primitives.LAYOUT));
        Primitives.MeshData plane = Primitives.plane();
        meshes.put(PLANE, RenderContext.createMesh(plane.vertices(), plane.indices(), Primitives.LAYOUT));
    }

    private static void setupGridHardware() {
        // Flat 1x1 quad centered at origin, facing Y-up natively
        float[] vertices = {
            -0.5f, 0.0f, -0.5f,
             0.5f, 0.0f, -0.5f,
             0.5f, 0.0f,  0.5f,
            -0.5f, 0.0f,  0.5f
        };

        int[] indices = { 0, 1, 2, 2, 3, 0 };

        gridPlane = RenderContext.createMesh(vertices, indices, GRID_LAYOUT);
    }

    /**
     * Starts a 3D frame for both renderers: what is nearer hides what is farther, quads
     * included. For a frame of quads in drawing order see {@link Renderer2D#beginScene}.
     *
     * @param camera the camera to draw through; its matrix is read now, so moving it before
     *               {@link #endScene()} does not affect this frame
     */
    public static void beginScene(Camera camera) {
        Renderer2D.beginScene(camera, true);
    }

    /**
     * Draws the lines of a grid on a level plane, one each unit and stronger ones farther
     * apart, and the two through the middle of the world. Between them what is behind is seen,
     * so draw it after what is solid.
     *
     * @param position the plane's centre in world units
     * @param size     how far it reaches on X and on Z; Y has no visible effect
     * @param color    the lines' colour, RGBA from 0 to 1
     */
    public static void drawGrid(Vector3f position, Vector3f size, Vector4f color) {
        // Force the 2D renderer to clear its queue to preserve depth testing order
        Renderer2D.flush();

        gridPipeline.bind();
        gridPipeline.push(DRAW.clear().mat4(TRANSFORM.identity().translate(position).scale(size)).vec4(color));
        gridPlane.draw();
    }

    /**
     * Draws a mesh with the entity's real position, rotation and scale, lit by the scene's
     * light. Colour only — texturing a mesh needs UV coordinates, which the built-in meshes
     * do not carry yet — with the squares of what has no texture over it.
     *
     * @param mesh     a built-in mesh's name, as {@link MeshComponent#mesh}; an unknown name
     *                 draws nothing
     * @param position centre in world units
     * @param rotation rotation in degrees, as {@link com.aengine.ecs.components.TransformComponent#modelMatrix} applies it
     * @param scale    size on each axis; the built-in cube is 1x1x1 unscaled
     * @param color    RGBA from 0 to 1, before lighting
     */
    public static void drawMesh(String mesh, Vector3f position, Vector3f rotation, Vector3f scale, Vector4f color) {
        MeshAPI drawn = meshes.get(mesh);
        if (drawn == null) return;
        modelMatrix(position, rotation, scale);
        drawLit(meshPipeline, drawn, color, 1.0f, 1.0f);
    }

    /**
     * The same, placed by a matrix, as an entity inside another is (see
     * {@link com.aengine.ecs.EntityTree#world}).
     *
     * @param model from the mesh's space to the world's
     */
    public static void drawMesh(String mesh, Matrix4f model, Vector4f color) {
        MeshAPI drawn = meshes.get(mesh);
        if (drawn == null) return;
        TRANSFORM.set(model);
        drawLit(meshPipeline, drawn, color, 1.0f, 1.0f);
    }

    /** The same without the squares, for the ground. */
    static void drawPlain(String mesh, Matrix4f model, Vector4f color) {
        TRANSFORM.set(model);
        drawLit(meshPipeline, meshes.get(mesh), color, 1.0f, 0.0f);
    }

    /**
     * Draws an outline around a mesh, as the editor marks the selected entity: the mesh,
     * grown by {@code width} on every side, with only its back faces drawn, in a flat colour.
     * Seen from outside, it shows as a rim around the mesh drawn with {@link #drawMesh}.
     *
     * <p>Growing by scale suits convex meshes such as the built-in cube; a concave mesh would
     * need its vertices pushed out along their normals instead.</p>
     *
     * @param mesh     a built-in mesh's name; an unknown name draws nothing
     * @param position centre in world units
     * @param rotation rotation in degrees, as {@link com.aengine.ecs.components.TransformComponent#modelMatrix} applies it
     * @param scale    the mesh's own scale, which the outline grows from
     * @param color    the outline's colour, unlit
     * @param width    how far the outline reaches past the mesh, in world units
     */
    public static void drawOutline(String mesh, Vector3f position, Vector3f rotation, Vector3f scale,
                                   Vector4f color, float width) {
        drawOutline(mesh, com.aengine.ecs.components.TransformComponent.modelMatrix(position, rotation, scale, OUTLINED), color, width);
    }

    /**
     * The same, placed by a matrix; the outline is as wide in the world whatever the scale.
     *
     * @param model from the mesh's space to the world's
     */
    public static void drawOutline(String mesh, Matrix4f model, Vector4f color, float width) {
        MeshAPI drawn = meshes.get(mesh);
        if (drawn == null) return;
        grown(model, width, TRANSFORM);
        // Front faces culled: of the grown mesh only the far side is drawn, which the mesh
        // itself hides except at its edges.
        drawLit(outlinePipeline, drawn, color, 0.0f, 0.0f);   // the colour as given, unshaded
    }

    /** A model matrix whose unit cube reaches {@code width} further on every side, in world units, and is not mirrored. */
    static Matrix4f grown(Matrix4f model, float width, Matrix4f dest) {
        float mirrored = model.determinant3x3() < 0 ? -1 : 1;
        for (int axis = 0; axis < 3; axis++) {
            model.getColumn(axis, SIDE);
            float length = SIDE.length();
            if (length < 1e-6f) {   // flat on this axis: it points where the other two do not
                model.getColumn((axis + 1) % 3, SIDE).cross(model.getColumn((axis + 2) % 3, OTHER_SIDE));
                length = 0;
                if (SIDE.lengthSquared() < 1e-12f) SIDE.zero().setComponent(axis, 1);
            }
            SIDE.normalize((length + 2.0f * width) * (axis == 0 ? mirrored : 1));
            GROWN[axis].set(SIDE, 0);
        }
        return dest.set(model).setColumn(0, GROWN[0]).setColumn(1, GROWN[1]).setColumn(2, GROWN[2]);
    }

    /** Sets {@link #TRANSFORM} to the model matrix: translate, rotate, scale. */
    private static void modelMatrix(Vector3f position, Vector3f rotation, Vector3f scale) {
        com.aengine.ecs.components.TransformComponent.modelMatrix(position, rotation, scale, TRANSFORM);
    }

    /** Draws a mesh through a pipeline of the lit shader, with {@link #TRANSFORM} as its model matrix. */
    private static void drawLit(PipelineAPI pipeline, MeshAPI mesh, Vector4f color, float shading, float squares) {
        // Force the 2D renderer to clear its queue to preserve depth testing order
        Renderer2D.flush();

        pipeline.bind();
        pipeline.push(DRAW.clear().mat4(TRANSFORM).vec4(color).number(shading).number(squares));

        mesh.draw();
    }

    /**
     * Draws the built-in cube, as {@link #drawMesh} with {@link MeshComponent#CUBE}.
     *
     * @param position centre in world units
     * @param rotation rotation in degrees, as {@link com.aengine.ecs.components.TransformComponent#modelMatrix} applies it
     * @param scale    size on each axis; the unscaled cube is 1x1x1
     * @param color    RGBA from 0 to 1, before lighting
     */
    public static void drawCube(Vector3f position, Vector3f rotation, Vector3f scale, Vector4f color) {
        drawMesh(MeshComponent.CUBE, position, rotation, scale, color);
    }

    /** Ends the frame, drawing whatever the 2D batch still holds. */
    public static void endScene() {
        Renderer2D.endScene();
    }

    /** Deletes the pipelines, both shaders, the plane and the built-in meshes. */
    public static void cleanup() {
        Logger.info(Logger.System.RENDERER, "3D Context terminated.");
        if (gridPipeline    != null) gridPipeline.cleanup();
        if (meshPipeline    != null) meshPipeline.cleanup();
        if (outlinePipeline != null) outlinePipeline.cleanup();
        if (gridShader  != null) gridShader.cleanup();
        if (litShader   != null) litShader.cleanup();

        if (gridPlane   != null) gridPlane.cleanup();

        for (MeshAPI mesh : meshes.values()) mesh.cleanup();
        meshes.clear();
    }
}
