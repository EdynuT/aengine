package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.BlockCursor.Place;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Where streamed data goes, in blocks of 256 bytes. */
class BlockCursorTest {

    private final BlockCursor cursor = new BlockCursor(256);

    @Test
    void piecesStartAtTheirAlignment() {
        assertEquals(new Place(0, 0, 256), cursor.next(10, 4));
        assertEquals(new Place(0, 64, 256), cursor.next(4, 64));
        assertEquals(new Place(0, 68, 256), cursor.next(4, 4));
    }

    @Test
    void aFullBlockIsFollowedByAnother() {
        assertEquals(new Place(0, 0, 256), cursor.next(200, 4));
        assertEquals(new Place(1, 0, 256), cursor.next(100, 4));
        assertEquals(new Place(1, 100, 256), cursor.next(156, 4));
        assertEquals(new Place(2, 0, 256), cursor.next(1, 4));
    }

    @Test
    void aPieceLargerThanABlockGetsItsOwn() {
        cursor.next(10, 4);
        assertEquals(new Place(1, 0, 1000), cursor.next(1000, 4));
        assertEquals(new Place(2, 0, 256), cursor.next(10, 4));
    }

    @Test
    void aNewFrameStartsAtTheFirstBlockAndKeepsTheirSizes() {
        cursor.next(200, 4);
        cursor.next(1000, 4);
        cursor.reset();
        assertEquals(new Place(0, 0, 256), cursor.next(200, 4));
        assertEquals(new Place(1, 0, 1000), cursor.next(100, 4));
        assertEquals(new Place(1, 100, 1000), cursor.next(900, 4));
    }

    @Test
    void aBlockTooSmallForThePieceIsPassedOver() {
        cursor.next(200, 4);
        cursor.next(200, 4);   // two blocks of 256
        cursor.reset();
        cursor.next(200, 4);
        assertEquals(new Place(2, 0, 1000), cursor.next(1000, 4));
    }
}
