package com.aengine.graphics;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector2f;
import com.aengine.utils.FileUtils;
import com.aengine.utils.Logger;

/**
 * Batched quad renderer: collects textured, tinted quads and draws them in as few draw
 * calls as possible.
 *
 * <p>A batch holds up to 1000 quads and as many different textures as the GPU has sampler
 * slots ({@link HardwareCapabilities#getMaxTextureSlots()}). When either runs out, the
 * batch is drawn and a new one starts, transparently. Per frame:</p>
 * <pre>{@code
 * Renderer2D.beginScene(camera);
 * Renderer2D.drawEntityQuad(transform, sprite);   // any number of times
 * Renderer2D.endScene();                          // draws what is left
 * }</pre>
 *
 * <p>A quad is 1x1 world units before scaling, centred on its position, and keeps its real Z
 * and rotation. In a scene started here, a quad drawn later covers the earlier ones, which show
 * through where it is see-through. In one started with {@link Renderer3D#beginScene}, nearer
 * quads hide farther ones regardless of order, and see-through ones too: there alpha is written,
 * not blended.</p>
 *
 * <p>All state is static: there is one 2D renderer per process. Every method must run on
 * the render thread, after {@link #init()}.</p>
 */
public class Renderer2D {

    private static final int MAX_QUADS = 1000;
    private static final int VERTICES_PER_QUAD = 4;
    private static final int INDICES_PER_QUAD = 6;
    private static final int VERTEX_SIZE_FLOATS = 10; // pos(3), uv(2), color(4), texIndex(1)
    
    private static final int MAX_VERTICES = MAX_QUADS * VERTICES_PER_QUAD;
    private static final int MAX_INDICES = MAX_QUADS * INDICES_PER_QUAD;
    
    private static int maxTextureSlots;

    private static ShaderAPI   batchShader;
    /** The batch on the GPU: its vertices streamed, its indices always the same quads. */
    private static DynamicMeshAPI batchMesh;

    /** The camera and light, for this class's shader and {@link Renderer3D}'s. */
    private static SceneUniforms sceneUniforms;

    /** The batch's vertex: position, texture coordinates, colour, texture slot. */
    private static final VertexAttribute[] BATCH_LAYOUT = {
        VertexAttribute.FLOAT3, VertexAttribute.FLOAT2, VertexAttribute.FLOAT4, VertexAttribute.FLOAT1
    };

    /** Quads over each other in the order drawn, blended: 2D scenes. */
    private static PipelineAPI orderedPipeline;
    /** Quads hidden by what is nearer: in 3D scenes. */
    private static PipelineAPI depthPipeline;
    /** The one of the two the current scene uses. */
    private static PipelineAPI batchPipeline;

    private static float[] vertexBuffer;
    private static int     vertexCount = 0;
    private static int     indexCount  = 0;

    private static TextureAPI[] textureSlots;
    private static int          textureSlotIndex = 0;

    /** Textures already reported as larger than the GPU accepts, so each is reported once. */
    private static final java.util.Set<Integer> oversizeReported = new java.util.HashSet<>();

    /** In place of a texture's slot: the colour alone with the squares of what has no texture over it. */
    private static final float SQUARES = -2.0f;

    /** The tint of an untinted quad. Read only. */
    private static final Vector4f WHITE = new Vector4f(1.0f);

    // Allocation-free static math transformations
    private static final Matrix4f transformMatrix = new Matrix4f();

    private static final Vector4f[] LOCAL_VERTEX_POSITIONS = {
        new Vector4f(-0.5f, -0.5f, 0.0f, 1.0f),
        new Vector4f( 0.5f, -0.5f, 0.0f, 1.0f),
        new Vector4f( 0.5f,  0.5f, 0.0f, 1.0f),
        new Vector4f(-0.5f,  0.5f, 0.0f, 1.0f)
    };

    private static final Vector2f[] LOCAL_UV_COORDS = {
        new Vector2f(0.0f, 0.0f),
        new Vector2f(1.0f, 0.0f),
        new Vector2f(1.0f, 1.0f),
        new Vector2f(0.0f, 1.0f)
    };

    private Renderer2D() {}

    /**
     * Reads the GPU limits, compiles the batch shader (sized
     * to the GPU's sampler count) and reserves the batch buffers. Call once, on the
     * render thread, after the window exists.
     */
    public static void init() {
        Logger.info(Logger.System.RENDERER, "Initializing Batch Renderer pipeline...");

        // Ensure hardware capability mapping is bound and active before allocating buffers
        HardwareCapabilities.initialize();
        maxTextureSlots = HardwareCapabilities.getMaxTextureSlots();

        String vertSrc = FileUtils.readResource("/shaders/engine/texture.vert");
        String fragSrc = FileUtils.readAndInjectResource("/shaders/engine/texture.frag", maxTextureSlots);
        
        batchShader = RenderContext.createShader(vertSrc, fragSrc, true);
        PipelineDescription batch = PipelineDescription.of(batchShader, BATCH_LAYOUT);
        orderedPipeline = RenderContext.createPipeline(batch.withBlend());
        depthPipeline   = RenderContext.createPipeline(batch.withDepth());
        sceneUniforms   = new SceneUniforms();


        vertexBuffer = new float[MAX_VERTICES * VERTEX_SIZE_FLOATS];
        textureSlots = new TextureAPI[maxTextureSlots];
        
        batchMesh = RenderContext.createDynamicMesh(MAX_VERTICES * VERTEX_SIZE_FLOATS, quadIndices(), BATCH_LAYOUT);

        Logger.info(Logger.System.RENDERER, "Batch storage allocations verified. Capable of %d quads per draw call.", MAX_QUADS);
    }

    /**
     * Starts a 2D frame, where quads cover each other in the order they are drawn: sends the
     * camera to the GPU and empties the batch. For a frame with depth see
     * {@link Renderer3D#beginScene}.
     *
     * @param camera the camera to draw through; its matrix is read now, so moving it
     *               before {@link #endScene()} does not affect this frame
     */
    public static void beginScene(Camera camera) {
        beginScene(camera, false);
    }

    /** Starts a frame; with {@code depth}, nearer quads hide farther ones. */
    static void beginScene(Camera camera, boolean depth) {
        batchPipeline = depth ? depthPipeline : orderedPipeline;
        sceneUniforms.upload(camera);
        startBatch();
    }

    private static void startBatch() {
        vertexCount = 0;
        indexCount = 0;
        textureSlotIndex = 0;
    }

    /** Ends a frame by drawing whatever is still in the batch. */
    public static void endScene() {
        flush();
    }

    /**
     * Draws the quads collected so far and empties the batch. Used by {@link Renderer3D}
     * before drawing meshes, so the quads reach the depth buffer first. Does nothing when
     * the batch is empty.
     */
    public static void flush() {
        if (indexCount == 0) return;

        // Sequentially bind texture units to hardware slots before draw execution
        for (int i = 0; i < textureSlotIndex; i++) {
            textureSlots[i].bind(i);
        }

        batchPipeline.bind();

        batchMesh.uploadVertices(vertexBuffer, vertexCount);
        batchMesh.draw(0, indexCount);

        startBatch();
    }

    /** Two triangles for every four vertices, for the largest batch. */
    private static int[] quadIndices() {
        int[] indices = new int[MAX_INDICES];
        for (int i = 0, first = 0; i < indices.length; i += INDICES_PER_QUAD, first += VERTICES_PER_QUAD) {
            indices[i]     = first;
            indices[i + 1] = first + 1;
            indices[i + 2] = first + 2;
            indices[i + 3] = first + 2;
            indices[i + 4] = first + 3;
            indices[i + 5] = first;
        }
        return indices;
    }

    private static void nextBatch() {
        flush();
    }

    /**
     * Queues an untextured, unrotated quad of one colour.
     *
     * @param position centre in world units
     * @param size     width, height and depth scale; a quad is flat, so Z has no visible effect
     * @param color    RGBA from 0 to 1
     */
    public static void drawQuad(Vector3f position, Vector3f size, Vector4f color) {
        drawQuad(position, size, null, color);
    }

    /**
     * Queues an unrotated quad showing a texture with no tint.
     *
     * @param position centre in world units
     * @param size     width, height and depth scale
     * @param texture  the texture to show
     */
    public static void drawQuad(Vector3f position, Vector3f size, TextureAPI texture) {
        drawQuad(position, size, texture, WHITE);
    }

    /**
     * Queues an unrotated quad, the general form of the other {@code drawQuad} overloads.
     *
     * @param position centre in world units
     * @param size     width, height and depth scale
     * @param texture  the texture to show, or {@code null} for the tint colour alone
     * @param tint     RGBA from 0 to 1, multiplied with the texture
     */
    public static void drawQuad(Vector3f position, Vector3f size, TextureAPI texture, Vector4f tint) {
        if (indexCount >= MAX_INDICES) {
            nextBatch();
        }

        float textureIndex = getOrCreateTextureIndex(texture);

        // Mutate transformation data within the static matrix registry to ensure zero-heap allocation
        transformMatrix.identity()
                       .translate(position)
                       .scale(size);

        // Capture the absolute top base index where this specific quad sequence block starts
        int baseIndex = vertexCount;

        for (int i = 0; i < VERTICES_PER_QUAD; i++) {
            Vector4f transformedPos = tempVertexPos.set(LOCAL_VERTEX_POSITIONS[i]).mul(transformMatrix);

            vertexBuffer[baseIndex + 0] = transformedPos.x;
            vertexBuffer[baseIndex + 1] = transformedPos.y;
            vertexBuffer[baseIndex + 2] = transformedPos.z; 
            vertexBuffer[baseIndex + 3] = LOCAL_UV_COORDS[i].x;
            vertexBuffer[baseIndex + 4] = LOCAL_UV_COORDS[i].y;
            vertexBuffer[baseIndex + 5] = tint.x;
            vertexBuffer[baseIndex + 6] = tint.y;
            vertexBuffer[baseIndex + 7] = tint.z;
            vertexBuffer[baseIndex + 8] = tint.w;
            vertexBuffer[baseIndex + 9] = textureIndex;

            // Move the local writing head pointer forward by exactly one vertex size unit
            baseIndex += VERTEX_SIZE_FLOATS;
        }

        // Finalize the batch state by incrementing global tracker metrics only after safe allocation pass
        vertexCount += (VERTICES_PER_QUAD * VERTEX_SIZE_FLOATS);
        indexCount  += INDICES_PER_QUAD;
    }

    // Static allocation-free math hooks to handle complex 2D/3D matrix rotations layout
    private static final org.joml.Vector4f tempVertexPos = new org.joml.Vector4f();

    /**
     * Specialized ECS integration path. Evaluates packed component data arrays sequentially
     * without creating auxiliary wrapper objects during batch submission. Supports full 3D rotations.
     *
     * @param transform position, rotation (degrees) and scale of the quad
     * @param sprite    texture and colour; a {@code null} texture draws the colour alone
     */
    public static void drawEntityQuad(com.aengine.ecs.components.TransformComponent transform, com.aengine.ecs.components.SpriteComponent sprite) {
        drawEntityQuad(transform.modelMatrix(transformMatrix), sprite);
    }

    /**
     * The same, placed by a matrix, as an entity inside another is (see
     * {@link com.aengine.ecs.EntityTree#world}).
     *
     * @param model from the quad's space, a unit square about its centre, to the world's
     */
    public static void drawEntityQuad(Matrix4f model, com.aengine.ecs.components.SpriteComponent sprite) {
        if (indexCount >= MAX_INDICES) {
            nextBatch();
        }

        // Fetch dynamic hardware texture slot mappings via pre-existing optimized cache scanner
        boolean plain = sprite.texture == null;
        float textureIndex = plain ? SQUARES : getOrCreateTextureIndex(sprite.texture);
        float width  = plain ? length(model.m00(), model.m01(), model.m02()) : 0;
        float height = plain ? length(model.m10(), model.m11(), model.m12()) : 0;

        for (int i = 0; i < VERTICES_PER_QUAD; i++) {
            // Stream position values into shared static vector container to shield L1 cache from object allocation
            tempVertexPos.set(LOCAL_VERTEX_POSITIONS[i]).mul(model);

            int baseIndex = vertexCount;
            vertexBuffer[baseIndex + 0] = tempVertexPos.x;
            vertexBuffer[baseIndex + 1] = tempVertexPos.y;
            vertexBuffer[baseIndex + 2] = tempVertexPos.z; // Complete Z positioning injected into rendering pipeline
            vertexBuffer[baseIndex + 3] = plain ? LOCAL_VERTEX_POSITIONS[i].x * width  : LOCAL_UV_COORDS[i].x;
            vertexBuffer[baseIndex + 4] = plain ? LOCAL_VERTEX_POSITIONS[i].y * height : LOCAL_UV_COORDS[i].y;
            vertexBuffer[baseIndex + 5] = sprite.color.x;
            vertexBuffer[baseIndex + 6] = sprite.color.y;
            vertexBuffer[baseIndex + 7] = sprite.color.z;
            vertexBuffer[baseIndex + 8] = sprite.color.w;
            vertexBuffer[baseIndex + 9] = textureIndex;

            vertexCount += VERTEX_SIZE_FLOATS;
        }

        indexCount += INDICES_PER_QUAD;
    }

    private static float length(float x, float y, float z) { return (float) Math.sqrt(x * x + y * y + z * z); }

    /** Deletes the batch pipelines, their shader and the batch's mesh. */
    public static void cleanup() {
        Logger.info(Logger.System.RENDERER, "Deallocating internal Batch Renderer pipeline elements...");
        if (orderedPipeline != null) orderedPipeline.cleanup();
        if (depthPipeline   != null) depthPipeline.cleanup();
        if (sceneUniforms   != null) sceneUniforms.cleanup();
        if (batchShader != null) 
            batchShader.cleanup();
        if (batchMesh != null)
            batchMesh.cleanup();
    }

    /**
     * Returns the batch slot a texture occupies, reserving the next free slot the first
     * time the texture is seen in this batch. If every slot is taken, the current batch is
     * drawn first and the texture gets slot 0 of a new one. Used by the {@code draw}
     * methods; public for code that writes its own vertices.
     *
     * <p>Logs a warning the first time a texture larger than the GPU accepts is seen, once
     * per texture for the whole session. The texture is compared by
     * {@link TextureAPI#getID()}.</p>
     *
     * @param texture the texture, or {@code null}
     * @return the slot index as a float (the shader reads it from a vertex), or {@code -1}
     *         for {@code null}, which the shader draws as plain colour
     */
    public static float getOrCreateTextureIndex(TextureAPI texture) {
        if (texture == null) return -1.0f;
        
        // Intercept and evaluate asset metrics before submitting allocation handles
        int textureWidth = texture.getWidth();
        int textureHeight = texture.getHeight();
        int maxHardwareSize = HardwareCapabilities.getMaxTextureSize();

        // Kinda buggy. The log appears multiple times if the texture is too big, but it is not a problem - just a warning (very annoying tho)
        // if (textureWidth > 4096 || textureHeight > 4096) {
        //     Logger.warn(Logger.System.RENDERER, 
        //         "Performance Warning: Texture [ID: %d] payload is heavy (%dx%d px). " +
        //         "Consider utilizing the AEngine optimization pipeline to compress this asset into a native block format.",
        //         texture.getID(), textureWidth, textureHeight
        //     );
        // }

        if ((textureWidth > maxHardwareSize || textureHeight > maxHardwareSize)
                && oversizeReported.add(texture.getID())) {
            Logger.warn(Logger.System.RENDERER, 
                "Hardware Limit: Texture [ID: %d] size (%dx%d px) exceeds maximum GPU capabilities (%dx%d px). This might cause rendering issues.",
                texture.getID(), textureWidth, textureHeight, maxHardwareSize, maxHardwareSize
            );
        }
        
        // Linear cache scan to find already bound hardware asset handles
        for (int i = 0; i < textureSlotIndex; i++) {
            if (textureSlots[i].getID() == texture.getID()) {
                return (float) i;
            }
        }

        // Trigger a pipeline flush if maximum physical texture allocation is reached during execution
        if (textureSlotIndex >= maxTextureSlots) {
            nextBatch();
        }
        
        textureSlots[textureSlotIndex] = texture;
        float index = (float) textureSlotIndex;
        textureSlotIndex++;
        return index;
    }

    static float[] getVertexBuffer() { return vertexBuffer; }
    static int getVertexCount() { return vertexCount; }
    static void setVertexCount(int count) { vertexCount = count; }
    static int getIndexCount() { return indexCount; }
    static void setIndexCount(int count) { indexCount = count; }
}
