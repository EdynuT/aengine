package com.aengine.graphics.vulkan;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the GPU may still be reading is not destroyed: two frames are in flight. */
class RetiredObjectsTest {

    private final RetiredObjects retired = new RetiredObjects(2);
    private final List<String> destroyed = new ArrayList<>();

    @BeforeEach
    void nothingYet() { retired.started(4); }

    @Test
    void somethingFreedDuringAFrameWaitsForThatFrame() {
        retired.started(5);
        retired.add(5, () -> destroyed.add("x"));
        retired.started(6);
        assertEquals(List.of(), destroyed);
        retired.started(7);
        assertEquals(List.of("x"), destroyed);
        retired.started(8);
        assertEquals(List.of("x"), destroyed);
    }

    @Test
    void somethingFreedBetweenFramesOutlivesTheFrameBefore() {
        retired.add(5, () -> destroyed.add("x"));   // frame 4 was submitted and may use it; 5 is next
        retired.started(5);
        retired.started(6);
        assertEquals(List.of(), destroyed);
        retired.started(7);
        assertEquals(List.of("x"), destroyed);
    }

    @Test
    void theyAreDestroyedInTheOrderTheyWereFreed() {
        for (String name : List.of("a", "b", "c")) retired.add(5, () -> destroyed.add(name));
        retired.add(6, () -> destroyed.add("d"));
        retired.started(7);
        assertEquals(List.of("a", "b", "c"), destroyed);
    }

    @Test
    void closingDestroysWhatIsLeft() {
        retired.add(5, () -> destroyed.add("a"));
        retired.add(6, () -> destroyed.add("b"));
        retired.destroyAll();
        assertEquals(List.of("a", "b"), destroyed);
    }
}
