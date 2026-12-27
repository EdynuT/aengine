package com.aengine.graphics.vulkan;

import java.util.ArrayDeque;

/**
 * Objects no longer wanted, kept until the GPU is done with them. Freeing something only means the
 * engine will not draw with it again: frames already submitted may still be reading it.
 *
 * <p>Frames are counted. One in the making, or the next one if none is, has a number, and an object
 * is freed with the number of that moment, so no later frame uses it. Starting frame {@code n}
 * waits for frame {@code n - framesInFlight}, and everything freed up to that one can go.</p>
 */
final class RetiredObjects {

    private record Retired(long frame, Runnable destroy) {}

    private final int framesInFlight;
    private final ArrayDeque<Retired> waiting = new ArrayDeque<>();   // in the order they were freed

    /** @param framesInFlight how many frames may be unfinished at a time */
    RetiredObjects(int framesInFlight) { this.framesInFlight = framesInFlight; }

    /**
     * Keeps an object until it can be destroyed.
     *
     * @param frame   the number of the frame in the making, or of the next one
     * @param destroy destroys it
     */
    void add(long frame, Runnable destroy) { waiting.add(new Retired(frame, destroy)); }

    /**
     * Destroys what no frame uses any more.
     *
     * @param frame the number of the frame that starts, once the wait for an earlier one is over
     */
    void started(long frame) {
        while (!waiting.isEmpty() && waiting.peek().frame() <= frame - framesInFlight) waiting.poll().destroy().run();
    }

    /** Destroys everything left. The GPU must be idle. */
    void destroyAll() {
        while (!waiting.isEmpty()) waiting.poll().destroy().run();
    }
}
