package com.aengine.graphics;

import com.aengine.utils.FileSystem;
import com.aengine.utils.Logger;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * An image file of the project, read and decoded in the background. The backends' file textures are
 * made of one of these, which has the pixels, and of an image on the GPU.
 *
 * <p>A worker thread reads the file into RGBA pixels in native memory: {@code .atex} files are used
 * as stored; other formats go through stb_image, flipped so the first row is the bottom one. The
 * render thread asks for them with {@link #take()}, once per draw. A file that is missing or broken
 * is logged and gives nothing, until a {@link #reload} finds a good one.</p>
 *
 * <p>The pixels pass between the worker, the render thread and the asset watcher's thread under this
 * object's lock, so those of a decode that ends after {@link #dispose()}, or that a reload replaces
 * before anyone took them, are freed.</p>
 */
public final class StreamedImage {

    private static final int ATEX_MAGIC = 0x41544558;   // "ATEX"
    private static final int ATEX_HEADER = 20;          // magic, version, width, height, channels

    /** Reads files. Its threads are daemons, so they never keep the program from ending. */
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(4, task -> {
        Thread worker = new Thread(task);
        worker.setDaemon(true);
        worker.setName("AEngine-AssetWorker-" + worker.threadId());
        return worker;
    });

    /**
     * A decoded image, to be closed once it was copied.
     *
     * @param data   four bytes per pixel, RGBA, the bottom row first
     * @param width  in pixels
     * @param height in pixels
     * @param free   gives the native memory back
     */
    public record Pixels(ByteBuffer data, int width, int height, Runnable free) implements AutoCloseable {
        @Override public void close() { free.run(); }
    }

    private volatile int width = 1, height = 1;

    /** Decoded and not taken yet. Written under the lock; read without it by {@link #take()}. */
    private volatile Pixels waiting;

    private boolean loading = true, disposed;   // under the lock

    /**
     * Starts reading a file.
     *
     * @param virtualPath virtual path of the image, resolved through {@link FileSystem#resolve(String)}
     */
    public StreamedImage(String virtualPath) {
        Logger.debug(Logger.System.ASSET, "Queuing async texture stream: %s", virtualPath);
        WORKERS.execute(() -> load(virtualPath));
    }

    /** @return the last decoded image's width in pixels; 1 before the first */
    public int width() { return width; }

    /** @return the last decoded image's height in pixels; 1 before the first */
    public int height() { return height; }

    /** @return whether a worker still has to read the file, or is reading it */
    synchronized boolean loading() { return loading; }

    /**
     * Gives what was decoded since the last call. Cheap when there is nothing, which is nearly always.
     *
     * @return the pixels, for the caller to close, or {@code null}
     */
    public Pixels take() {
        if (waiting == null) return null;
        synchronized (this) {
            Pixels taken = waiting;
            waiting = null;
            return taken;
        }
    }

    /**
     * Reads the file again. Ignored while it is being read, as image editors save twice.
     *
     * @param virtualPath the file; normally the same as before
     */
    public void reload(String virtualPath) {
        synchronized (this) {
            if (disposed || loading) return;
            dropWaiting();
            loading = true;
        }
        Logger.info(Logger.System.ASSET, "Hot-Reload Signal caught. Re-streaming asset: %s", virtualPath);
        WORKERS.execute(() -> load(virtualPath));
    }

    /** Frees what nobody took. A decode still running frees its own pixels when it ends. */
    public synchronized void dispose() {
        disposed = true;
        dropWaiting();
    }

    private void dropWaiting() {
        if (waiting != null) waiting.close();
        waiting = null;
    }

    private void load(String virtualPath) {
        Pixels decoded = null;
        try {
            decoded = decode(virtualPath);
        } catch (Exception e) {
            Logger.error(Logger.System.ASSET, e, "Could not read the image %s", virtualPath);
        }
        synchronized (this) {
            loading = false;
            if (decoded == null) return;
            if (disposed) {
                decoded.close();
                return;
            }
            width  = decoded.width();
            height = decoded.height();
            waiting = decoded;
        }
    }

    /** @return the file's pixels, or {@code null} if it has none, which is logged */
    private static Pixels decode(String virtualPath) throws Exception {
        File file = FileSystem.resolve(virtualPath);
        if (!file.exists()) {
            Logger.error(Logger.System.ASSET, "Resource lookup failed for path target: %s", file.getAbsolutePath());
            return null;
        }
        ByteBuffer content = FileSystem.ioResourceToBuffer(virtualPath, 0);
        if (!virtualPath.toLowerCase().endsWith(".atex")) return decodeCompressed(virtualPath, content);

        Pixels pixels = readAtex(virtualPath, content);
        if (pixels == null) MemoryUtil.memFree(content);
        return pixels;
    }

    /** The baker's format: a header, then the pixels just as the GPU takes them. */
    private static Pixels readAtex(String virtualPath, ByteBuffer content) {
        if (content.remaining() < ATEX_HEADER || content.getInt(0) != ATEX_MAGIC) {
            Logger.error(Logger.System.ASSET, "Corrupted .atex file (Magic Number mismatch): %s", virtualPath);
            return null;
        }
        int width = content.getInt(8), height = content.getInt(12);
        int stored = content.remaining() - ATEX_HEADER;
        if (width <= 0 || height <= 0 || (long) width * height > stored / 4) {
            Logger.error(Logger.System.ASSET, "Corrupted .atex file: %s says it is %dx%d, and has %d bytes of pixels",
                virtualPath, width, height, stored);
            return null;
        }
        return new Pixels(content.slice(ATEX_HEADER, width * height * 4), width, height, () -> MemoryUtil.memFree(content));
    }

    /** PNG, JPG and what else stb_image knows. Frees {@code content}. */
    private static Pixels decodeCompressed(String virtualPath, ByteBuffer content) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1), height = stack.mallocInt(1), channels = stack.mallocInt(1);
            STBImage.stbi_set_flip_vertically_on_load(true);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(content, width, height, channels, 4);
            if (pixels == null) {
                Logger.error(Logger.System.ASSET, "Failed to decode legacy image data: %s. Reason: %s", virtualPath, STBImage.stbi_failure_reason());
                return null;
            }
            return new Pixels(pixels, width.get(0), height.get(0), () -> STBImage.stbi_image_free(pixels));
        } finally {
            MemoryUtil.memFree(content);
        }
    }
}
