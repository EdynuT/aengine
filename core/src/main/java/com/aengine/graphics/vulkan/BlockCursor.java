package com.aengine.graphics.vulkan;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds room for pieces of data, one after another, in blocks of memory. When a piece does not fit
 * the rest of a block it goes to the next, and blocks are added as they are needed: a frame that
 * draws more than expected costs memory, not an error.
 */
final class BlockCursor {

    /**
     * Where a piece goes.
     *
     * @param block     the block's index; one more than the last seen is a new block
     * @param offset    where in the block, in bytes
     * @param blockSize the block's size, in bytes
     */
    record Place(int block, int offset, int blockSize) {}

    private final int usualSize;
    private final List<Integer> sizes = new ArrayList<>();
    private int block, used;

    /** @param blockSize the size of a block, in bytes; one piece larger than it gets a block of its own size */
    BlockCursor(int blockSize) { this.usualSize = blockSize; }

    /**
     * Takes room for a piece.
     *
     * @param bytes     its size
     * @param alignment what its offset must be a multiple of
     * @return where it goes
     */
    Place next(int bytes, int alignment) {
        int offset = (used + alignment - 1) / alignment * alignment;
        while (block < sizes.size() && offset + bytes > sizes.get(block)) {
            block++;
            offset = 0;
        }
        if (block == sizes.size()) sizes.add(Math.max(bytes, usualSize));
        used = offset + bytes;
        return new Place(block, offset, sizes.get(block));
    }

    /** Starts over at the first block. The blocks stay. */
    void reset() { block = used = 0; }
}
