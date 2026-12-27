package com.aengine.graphics.vulkan;

import com.aengine.graphics.PipelineAPI;
import com.aengine.graphics.UniformData;
import com.aengine.graphics.vulkan.GlslTranslator.Sampler;
import com.aengine.graphics.vulkan.TextureTable.Texture;
import com.aengine.graphics.vulkan.VulkanStream.Slice;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Records draws. The engine says one thing at a time, as OpenGL likes it: this pipeline, this
 * colour, this texture. They are remembered here, and a draw puts into the command buffer what
 * changed since the one before.
 */
final class VulkanDraws {

    /** What a slot holds until something is bound to it. 0 is not that: it is the engine saying "none". */
    private static final int NOTHING = -1;
    private static final int BOTH_STAGES = VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT;

    private final VulkanDevice owner;

    /** Where commands go, or {@code null} in a pass over a window that has no image to draw into. */
    private VkCommandBuffer commands;
    private PassKind kind;   // null outside a pass
    private int width, height;

    private VulkanPipeline pipeline;
    private final ByteBuffer push = MemoryUtil.memAlloc(PipelineAPI.MAX_PUSH_BYTES);
    private Slice scene;
    private int sceneBytes;
    private final int[] textures;   // the handle in each slot
    private Scissor whole, clip;

    /** What the command buffer has already been told, so it is not told again. */
    private boolean pipelineBound, pushed;
    private Slice sceneBound;
    private VulkanShader texturesBound;
    private final Texture[] imagesBound;
    private Scissor scissorSet;
    private long vertexBuffer, vertexOffset, indexBuffer, indexOffset;

    /** The last set 0 made: it serves for as long as the buffer, the size and the frame stay. */
    private long sceneSet;
    private Slice sceneSetFor;
    private int sceneSetBytes;

    VulkanDraws(VulkanDevice owner) {
        this.owner = owner;
        this.textures = new int[owner.gpu().maxTextureSlots()];
        this.imagesBound = new Texture[textures.length];
    }

    /**
     * Starts drawing into something. No texture is bound: one left from another pass could be the
     * very image drawn into now, which Vulkan does not allow a shader to be given.
     *
     * @param kind     what kind of pass it is
     * @param commands where the commands go, the render pass being begun there; or {@code null} to
     *                 drop every draw, when the window has no image
     * @param width    the size drawn into, in pixels
     * @param height   the same
     */
    void passStarted(PassKind kind, VkCommandBuffer commands, int width, int height) {
        this.kind = kind;
        this.commands = commands;
        this.width = width;
        this.height = height;
        whole = clip = new Scissor(0, 0, width, height);
        scissorSet = null;
        Arrays.fill(textures, NOTHING);
        pipeline = null;
        pipelineBound = pushed = false;
        sceneBound = null;
        texturesBound = null;
        vertexBuffer = indexBuffer = VK_NULL_HANDLE;
        if (commands == null) return;
        try (MemoryStack stack = stackPush()) {
            vkCmdSetViewport(commands, 0, VkViewport.calloc(1, stack).width(width).height(height).maxDepth(1.0f));
        }
    }

    /** @return whether the pass has something to draw into */
    boolean recording() { return commands != null; }

    void passEnded() {
        kind = null;
        commands = null;
    }

    void bind(VulkanPipeline next) {
        if (kind == null) throw new IllegalStateException("A pipeline is bound inside a pass, and none is started.");
        if (pipeline == next) return;
        pipeline = next;
        pipelineBound = false;
    }

    void push(UniformData data) {
        push.clear().put(data.bytes()).flip();
        pushed = false;
    }

    /** Uses these scene values from here on. */
    void scene(Slice values, int bytes) {
        scene = values;
        sceneBytes = bytes;
    }

    void texture(int slot, int handle) {
        if (kind == null) throw new IllegalStateException("A texture is bound inside a pass, and none is started.");
        textures[slot] = handle;
    }

    /** Takes a texture out of every slot it is bound to. */
    void forget(int handle) {
        for (int slot = 0; slot < textures.length; slot++) {
            if (textures[slot] == handle) textures[slot] = 0;
        }
    }

    /** Limits what the pipelines that ask for it draw, from here to the end of the pass. */
    void scissor(int x, int y, int width, int height) {
        if (kind == null) throw new IllegalStateException("The scissor is set inside a pass, and none is started.");
        clip = Scissor.of(x, y, width, height, this.width, this.height, kind);
    }

    /**
     * Draws triangles with what was set.
     *
     * @param vertices     the buffer the vertices are in
     * @param verticesFrom where they start, in bytes
     * @param indices      the buffer the indices are in
     * @param indicesFrom  where they start, in bytes
     * @param first        the first index to draw, counted from there
     * @param count        how many indices to draw
     */
    void draw(long vertices, long verticesFrom, long indices, long indicesFrom, int first, int count) {
        if (kind == null)     throw new IllegalStateException("Drawing happens inside a pass, and none is started.");
        if (pipeline == null) throw new IllegalStateException("No pipeline was bound in this pass.");
        if (commands == null) return;

        if (!pipelineBound) {
            vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline.handle(kind));
            pipelineBound = true;
        }
        setScissor(pipeline.scissor() ? clip : whole);
        VulkanShader shader = pipeline.shader();
        if (!pushed && push.hasRemaining()) vkCmdPushConstants(commands, shader.pipelineLayout(), BOTH_STAGES, 0, push);
        pushed = true;
        if (shader.program().usesScene())           bindScene(shader);
        if (!shader.program().samplers().isEmpty()) bindTextures(shader);
        try (MemoryStack stack = stackPush()) {
            if (vertexBuffer != vertices || vertexOffset != verticesFrom) {
                vkCmdBindVertexBuffers(commands, 0, stack.longs(vertexBuffer = vertices), stack.longs(vertexOffset = verticesFrom));
            }
        }
        if (indexBuffer != indices || indexOffset != indicesFrom) {
            vkCmdBindIndexBuffer(commands, indexBuffer = indices, indexOffset = indicesFrom, VK_INDEX_TYPE_UINT32);
        }
        vkCmdDrawIndexed(commands, count, 1, first, 0, 0);
    }

    private void setScissor(Scissor wanted) {
        if (wanted.equals(scissorSet)) return;
        try (MemoryStack stack = stackPush()) {
            VkRect2D.Buffer area = VkRect2D.calloc(1, stack);
            area.offset().set(wanted.x(), wanted.y());
            area.extent().set(wanted.width(), wanted.height());
            vkCmdSetScissor(commands, 0, area);
        }
        scissorSet = wanted;
    }

    private void bindScene(VulkanShader shader) {
        if (scene == null || scene.frame() != owner.frames().number()) {
            throw new IllegalStateException("The scene's block was not uploaded in this frame: its values last until the frame ends.");
        }
        if (scene == sceneBound) return;
        if (sceneSetFor == null || sceneSetFor.frame() != scene.frame() || sceneSetFor.buffer() != scene.buffer() || sceneSetBytes != sceneBytes) {
            sceneSet = owner.descriptors().scene(scene.buffer(), sceneBytes);
            sceneSetFor = scene;
            sceneSetBytes = sceneBytes;
        }
        try (MemoryStack stack = stackPush()) {
            vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, shader.pipelineLayout(), 0,
                stack.longs(sceneSet), stack.ints(scene.offset()));
        }
        sceneBound = scene;
    }

    private void bindTextures(VulkanShader shader) {
        // The images are compared, not their handles: a texture made after another was freed may
        // have been given its handle.
        boolean changed = shader != texturesBound;
        for (Sampler sampler : shader.program().samplers()) {
            for (int slot = sampler.binding(); slot < sampler.binding() + sampler.count(); slot++) {
                Texture image = image(sampler, slot);
                changed |= imagesBound[slot] != image;
                imagesBound[slot] = image;
            }
        }
        if (!changed) return;
        try (MemoryStack stack = stackPush()) {
            vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, shader.pipelineLayout(), 1,
                stack.longs(owner.descriptors().textures(shader, imagesBound)), null);
        }
        texturesBound = shader;
    }

    /**
     * Finds what a slot holds. Vulkan wants an image in every place a shader could read, even if it
     * will not: where the interface draws shapes and binds none, and in what the sprites leave free
     * of their array. Those places get a white one.
     */
    private Texture image(Sampler sampler, int slot) {
        if (textures[slot] > 0) return owner.textures().get(textures[slot]);
        if (textures[slot] == 0 || sampler.count() > 1) return owner.white();
        throw new IllegalStateException("'" + sampler.name() + "' reads texture slot " + slot + ", and nothing was bound there in this pass.");
    }

    void cleanup() { MemoryUtil.memFree(push); }
}
