package com.aengine.graphics.vulkan;

import com.aengine.graphics.PipelineAPI;
import com.aengine.graphics.UniformData;
import com.aengine.graphics.vulkan.GlslTranslator.Sampler;
import com.aengine.graphics.vulkan.VulkanStream.Slice;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;

import java.nio.ByteBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Records draws. The engine says one thing at a time, as OpenGL likes it: this pipeline, this
 * colour, this texture. They are remembered here, and a draw puts into the command buffer what
 * changed since the one before.
 */
final class VulkanDraws {

    private static final int BOTH_STAGES = VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT;

    private final VulkanDevice owner;

    /** Where commands go, or {@code null} in a pass over a window that has no image to draw into. */
    private VkCommandBuffer commands;
    private PassKind kind;   // null outside a pass

    private VulkanPipeline pipeline;
    private final ByteBuffer push = MemoryUtil.memAlloc(PipelineAPI.MAX_PUSH_BYTES);
    private Slice scene;
    private int sceneBytes;
    private final int[] textures;

    /** What the command buffer has already been told, so it is not told again. */
    private boolean pipelineBound, pushed;
    private Slice sceneBound;
    private VulkanShader texturesBound;
    private final long[] viewsBound;
    private long vertexBuffer, vertexOffset, indexBuffer, indexOffset;

    /** The last set 0 made: it serves for as long as the buffer, the size and the frame stay. */
    private long sceneSet;
    private Slice sceneSetFor;
    private int sceneSetBytes;

    VulkanDraws(VulkanDevice owner) {
        this.owner = owner;
        this.textures = new int[owner.gpu().maxTextureSlots()];
        this.viewsBound = new long[textures.length];
    }

    /**
     * Starts drawing into something.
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
        pipeline = null;
        pipelineBound = pushed = false;
        sceneBound = null;
        texturesBound = null;
        vertexBuffer = indexBuffer = VK_NULL_HANDLE;
        if (commands == null) return;
        try (MemoryStack stack = stackPush()) {
            vkCmdSetViewport(commands, 0, VkViewport.calloc(1, stack).width(width).height(height).maxDepth(1.0f));
            VkRect2D.Buffer whole = VkRect2D.calloc(1, stack);
            whole.extent().set(width, height);
            vkCmdSetScissor(commands, 0, whole);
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

    void texture(int slot, int handle) { textures[slot] = handle; }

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
                if (textures[slot] == 0) {
                    throw new IllegalStateException("'" + sampler.name() + "' reads texture slot " + slot + ", and nothing was bound there.");
                }
                long view = owner.textures().view(textures[slot]);
                changed |= viewsBound[slot] != view;
                viewsBound[slot] = view;
            }
        }
        if (!changed) return;
        try (MemoryStack stack = stackPush()) {
            vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, shader.pipelineLayout(), 1,
                stack.longs(owner.descriptors().textures(shader, viewsBound)), null);
        }
        texturesBound = shader;
    }

    void cleanup() { MemoryUtil.memFree(push); }
}
