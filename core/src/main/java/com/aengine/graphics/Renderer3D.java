package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.aengine.ecs.components.MeshComponent;
import com.aengine.utils.FileUtils;
import com.aengine.utils.Logger;

import static org.lwjgl.opengl.GL30.*;

/**
 * Draws simple 3D geometry — a flat plane (used for the editor grid) and lit meshes — alongside
 * the 2D batch.
 *
 * <p>Each call is its own draw, not batched. Before drawing, it flushes
 * {@link Renderer2D} so quads queued earlier go through the depth buffer first.
 * {@link #beginScene} also starts the 2D renderer, so a 3D frame is framed with this
 * class's {@code beginScene}/{@code endScene} and may mix both kinds of drawing.</p>
 *
 * <p>Requires {@link Renderer2D#init()} as well as {@link #init()}. All state is static,
 * and every method must run on the GL thread. Meshes go through {@link MeshAPI}; the grid
 * plane still calls OpenGL directly, so this class is still tied to the OpenGL backend.</p>
 *
 * <p>Meshes are lit by one directional light and an ambient term, both fixed for now, so a
 * mesh's faces are told apart by their shading.</p>
 */
public class Renderer3D {

    private static ShaderAPI gridShader;

    /** Shader for meshes: position and normal in, colour lit by {@link #LIGHT_DIRECTION} out. */
    private static ShaderAPI litShader;

    /** Where the light comes from, towards the light, in world space: above, front and right. */
    private static final Vector3f LIGHT_DIRECTION = new Vector3f(0.4f, 1.0f, 0.6f).normalize();

    /** Light every face gets, lit or not, so faces turned away from the light are not black. */
    private static final float AMBIENT = 0.35f;

    /** The built-in meshes, by the name a {@link MeshComponent} gives. */
    private static final java.util.Map<String, MeshAPI> meshes = new java.util.HashMap<>();

    private static Camera activeCameraContext;

    /** Scratch model matrix for {@link #drawPlane} and {@link #drawMesh}; GL thread only. */
    private static final Matrix4f TRANSFORM = new Matrix4f();

    /** Scratch scale for {@link #drawOutline}; GL thread only. */
    private static final Vector3f OUTLINE_SCALE = new Vector3f();

    // Direct hardware pointers for isolated static geometry
    private static int gridVAO, gridVBO, gridEBO;

    private Renderer3D() {}

    /** Compiles the grid and mesh shaders and uploads the plane and the built-in meshes. */
    public static void init() {
        Logger.info(Logger.System.RENDERER, "Initializing core 3D Projection Subsystem...");
        
        String vertSrc = FileUtils.readResource("/shaders/opengl/grid.vert");
        String fragSrc = FileUtils.readResource("/shaders/opengl/grid.frag");
        gridShader = RenderContext.createShader(vertSrc, fragSrc, true);

        // Mesh shader. Kept inline rather than in a resource file because it is short: transform
        // the vertex and its normal, then a diffuse term from one directional light plus ambient.
        String litVert =
            "#version 330 core\n" +
            "layout (location = 0) in vec3 a_Position;\n" +
            "layout (location = 1) in vec3 a_Normal;\n" +
            "uniform mat4 u_ViewProjection;\n" +
            "uniform mat4 u_Transform;\n" +
            "out vec3 v_Normal;\n" +
            "void main() {\n" +
            "    // The normal matrix keeps normals perpendicular under non-uniform scale.\n" +
            "    v_Normal = mat3(transpose(inverse(u_Transform))) * a_Normal;\n" +
            "    gl_Position = u_ViewProjection * u_Transform * vec4(a_Position, 1.0);\n" +
            "}";

        String litFrag =
            "#version 330 core\n" +
            "in vec3 v_Normal;\n" +
            "out vec4 FragColor;\n" +
            "uniform vec4 u_Color;\n" +
            "uniform vec3 u_LightDirection;\n" +
            "uniform float u_Ambient;\n" +
            "void main() {\n" +
            "    float diffuse = max(dot(normalize(v_Normal), u_LightDirection), 0.0);\n" +
            "    float light = u_Ambient + (1.0 - u_Ambient) * diffuse;\n" +
            "    FragColor = vec4(u_Color.rgb * light, u_Color.a);\n" +
            "}";

        litShader = RenderContext.createShader(litVert, litFrag, true);

        // Upload the structural floor quad directly to VRAM once
        setupGridHardware();

        Primitives.MeshData cube = Primitives.cube();
        meshes.put(MeshComponent.CUBE, RenderContext.createMesh(cube.vertices(), cube.indices(), Primitives.LAYOUT));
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

        gridVAO = glGenVertexArrays();
        gridVBO = glGenBuffers();
        gridEBO = glGenBuffers();

        glBindVertexArray(gridVAO);

        glBindBuffer(GL_ARRAY_BUFFER, gridVBO);
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);

        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, gridEBO);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);

        glVertexAttribPointer(0, 3, GL_FLOAT, false, 3 * Float.BYTES, 0);
        glEnableVertexAttribArray(0);

        glBindVertexArray(0);
    }

    /**
     * Starts a frame for both renderers.
     *
     * @param camera the camera to draw through; kept until the next {@code beginScene}
     */
    public static void beginScene(Camera camera) {
        activeCameraContext = camera;
        Renderer2D.beginScene(camera);
    }

    /**
     * Draws a flat 1x1 plane lying in the XZ plane (facing up) through the grid shader,
     * which draws grid lines rather than a solid fill.
     *
     * @param position centre in world units
     * @param rotation rotation in degrees, applied X then Y then Z
     * @param scale    size on each axis; a plane has no height, so Y has no visible effect
     * @param color    grid line colour, RGBA from 0 to 1
     */
    public static void drawPlane(Vector3f position, Vector3f rotation, Vector3f scale, Vector4f color) {
        // Force the 2D renderer to clear its queue to preserve depth testing order
        Renderer2D.flush();

        gridShader.bind();
        gridShader.setMat4("u_ViewProjection", activeCameraContext.getViewProjection());
        gridShader.setVec4("u_GridColor", color);

        // Hardware-side spatial transformation
        Matrix4f transform = TRANSFORM.identity()
            .translate(position)
            .rotateX((float) Math.toRadians(rotation.x))
            .rotateY((float) Math.toRadians(rotation.y))
            .rotateZ((float) Math.toRadians(rotation.z))
            .scale(scale);

        gridShader.setMat4("u_Transform", transform);

        // Bypass Renderer2D entirely. Dispatch draw command natively.
        glBindVertexArray(gridVAO);
        glDrawElements(GL_TRIANGLES, 6, GL_UNSIGNED_INT, 0);
        glBindVertexArray(0);

        gridShader.unbind();
    }

    /**
     * Draws a mesh with the entity's real position, rotation and scale, lit by the scene's
     * light. Colour only — texturing a mesh needs UV coordinates, which the built-in meshes
     * do not carry yet.
     *
     * @param mesh     a built-in mesh's name, as {@link MeshComponent#mesh}; an unknown name
     *                 draws nothing
     * @param position centre in world units
     * @param rotation rotation in degrees, applied X then Y then Z
     * @param scale    size on each axis; the built-in cube is 1x1x1 unscaled
     * @param color    RGBA from 0 to 1, before lighting
     */
    public static void drawMesh(String mesh, Vector3f position, Vector3f rotation, Vector3f scale, Vector4f color) {
        MeshAPI drawn = meshes.get(mesh);
        if (drawn == null) return;
        modelMatrix(position, rotation, scale);
        drawLit(drawn, color, AMBIENT);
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
     * @param rotation rotation in degrees, applied X then Y then Z
     * @param scale    the mesh's own scale, which the outline grows from
     * @param color    the outline's colour, unlit
     * @param width    how far the outline reaches past the mesh, in world units
     */
    public static void drawOutline(String mesh, Vector3f position, Vector3f rotation, Vector3f scale,
                                   Vector4f color, float width) {
        MeshAPI drawn = meshes.get(mesh);
        if (drawn == null) return;
        OUTLINE_SCALE.set(Math.abs(scale.x) + 2.0f * width,
                          Math.abs(scale.y) + 2.0f * width,
                          Math.abs(scale.z) + 2.0f * width);
        modelMatrix(position, rotation, OUTLINE_SCALE);
        // Front faces culled: of the grown mesh only the far side is drawn, which the mesh
        // itself hides except at its edges. OpenGL here until pipelines carry their culling.
        glEnable(GL_CULL_FACE);
        glCullFace(GL_FRONT);
        drawLit(drawn, color, 1.0f);   // full ambient: the colour as given, unshaded
        glCullFace(GL_BACK);
        glDisable(GL_CULL_FACE);
    }

    /** Sets {@link #TRANSFORM} to the model matrix: translate, rotate X then Y then Z, scale. */
    private static void modelMatrix(Vector3f position, Vector3f rotation, Vector3f scale) {
        com.aengine.ecs.components.TransformComponent.modelMatrix(position, rotation, scale, TRANSFORM);
    }

    /** Draws a mesh through the lit shader with {@link #TRANSFORM} as its model matrix. */
    private static void drawLit(MeshAPI mesh, Vector4f color, float ambient) {
        // Force the 2D renderer to clear its queue to preserve depth testing order
        Renderer2D.flush();

        litShader.bind();
        litShader.setMat4("u_ViewProjection", activeCameraContext.getViewProjection());
        litShader.setVec4("u_Color", color);
        litShader.setVec3("u_LightDirection", LIGHT_DIRECTION);
        litShader.setFloat("u_Ambient", ambient);
        litShader.setMat4("u_Transform", TRANSFORM);

        mesh.draw();

        litShader.unbind();
    }

    /**
     * Draws the built-in cube, as {@link #drawMesh} with {@link MeshComponent#CUBE}.
     *
     * @param position centre in world units
     * @param rotation rotation in degrees, applied X then Y then Z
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

    /** Deletes both shaders, the plane and the built-in meshes. */
    public static void cleanup() {
        Logger.info(Logger.System.RENDERER, "3D Context terminated.");
        if (gridShader  != null) gridShader.cleanup();
        if (litShader   != null) litShader.cleanup();

        glDeleteVertexArrays(gridVAO);
        glDeleteBuffers(gridVBO);
        glDeleteBuffers(gridEBO);

        for (MeshAPI mesh : meshes.values()) mesh.cleanup();
        meshes.clear();
    }
}
