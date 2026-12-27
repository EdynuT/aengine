package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.BlockCursor.Place;
import com.aengine.graphics.vulkan.VulkanMemory.VulkanBuffer;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.vulkan.VK10.*;

/**
 * One frame's memory for what is new in every frame: the scene's values, the interface's vertices.
 * The CPU writes straight into it and the GPU reads it there. It is written again only when the
 * GPU has finished the frame, so there is one of these for each frame in flight.
 */
final class VulkanStream {

    private static final int BLOCK = 1 << 20;   // 1 MiB

    /**
     * Data written for one frame.
     *
     * @param buffer the buffer it is in
     * @param offset where in the buffer, in bytes
     * @param frame  the frame's number: in any other, something else is written there
     */
    record Slice(long buffer, int offset, long frame) {}

    private final VulkanMemory memory;
    private final BlockCursor cursor = new BlockCursor(BLOCK);
    private final List<VulkanBuffer> blocks = new ArrayList<>();
    private long frame;

    VulkanStream(VulkanMemory memory) { this.memory = memory; }

    /**
     * Starts over for a new frame. The GPU must have finished the last one that used this.
     *
     * @param number the new frame's number
     */
    void start(long number) {
        cursor.reset();
        frame = number;
    }

    /**
     * Writes data for this frame.
     *
     * @param address   where the data is
     * @param bytes     its size
     * @param alignment what its offset must be a multiple of
     * @return where it is now
     */
    Slice push(long address, int bytes, int alignment) {
        Place place = cursor.next(bytes, alignment);
        if (place.block() == blocks.size()) {
            blocks.add(memory.buffer(place.blockSize(),
                VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT, true));
        }
        VulkanBuffer block = blocks.get(place.block());
        MemoryUtil.memCopy(address, block.address() + place.offset(), bytes);
        return new Slice(block.handle(), place.offset(), frame);
    }

    /** Frees the memory. The GPU must be idle. */
    void cleanup() { blocks.forEach(memory::free); }
}
