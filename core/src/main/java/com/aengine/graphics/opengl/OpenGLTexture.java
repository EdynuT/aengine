package com.aengine.graphics.opengl;

import com.aengine.graphics.StreamedImage;
import com.aengine.graphics.StreamedImage.Pixels;
import com.aengine.graphics.TextureAPI;
import com.aengine.utils.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;

/**
 * OpenGL implementation of {@link TextureAPI} for project image files, loaded in the
 * background. Obtain one through {@link com.aengine.graphics.AssetManager#getTexture(String)}.
 *
 * <p>The constructor, on the GL thread, reserves the texture name; a {@link StreamedImage} reads
 * the file on another. The first {@link #bind(int)} after that uploads the pixels, builds mipmaps
 * and frees them.</p>
 *
 * <p>Until the first upload, {@code bind} binds a shared 1x1 white placeholder, so a sprite
 * shows its own colour rather than whatever texture was last on the slot, and the size reads
 * as 1x1. A file that is missing or cannot be decoded is logged and the texture stays in that
 * state. While a hot reload is decoding, the previous image stays bound. Sampling is
 * nearest-neighbour (crisp pixels) and the texture repeats outside 0..1.</p>
 */
public class OpenGLTexture implements TextureAPI {

    private final int id;
    private final StreamedImage image;

    /** Whether an image has reached the GPU at least once; GL thread only. */
    private boolean hasImage = false;

    /** The shared 1x1 white texture bound while nothing has been uploaded; 0 until first needed. */
    private static int placeholderId = 0;

    /**
     * Reserves the texture on the GPU and queues the file for background loading.
     * Must be called on the GL thread.
     *
     * @param virtualPath virtual path of the image, resolved through
     *                    {@link com.aengine.utils.FileSystem#resolve(String)}
     */
    public OpenGLTexture(String virtualPath) {
        this.id = GL11.glGenTextures();
        this.image = new StreamedImage(virtualPath);
    }

    @Override 
    public void bind(int slot) {
        try (Pixels decoded = image.take()) {
            if (decoded != null) upload(decoded);
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + slot);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, hasImage ? id : placeholder());
    }

    /** Copies decoded pixels to the GPU, the first time the texture is bound after a decode. */
    private void upload(Pixels decoded) {
        int width = decoded.width(), height = decoded.height();
        if (width > 4096 || height > 4096) {
            Logger.warn(Logger.System.ASSET, "Performance Warning: Texture [ID: %d] payload is heavy (%dx%d px). Consider utilizing the AEngine optimization pipeline to compress this asset into a native block format.", id, width, height);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST_MIPMAP_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, decoded.data());
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        hasImage = true;
        Logger.info(Logger.System.ASSET, "Texture JIT VRAM Upload completed. ID: %d [%dx%d]", id, width, height);
    }

    /** The shared white placeholder, created on first use. GL thread only. */
    private static int placeholder() {
        if (placeholderId == 0) {
            placeholderId = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, placeholderId);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            ByteBuffer white = MemoryUtil.memAlloc(4);
            white.put((byte) 0xFF).put((byte) 0xFF).put((byte) 0xFF).put((byte) 0xFF).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, white);
            MemoryUtil.memFree(white);
        }
        return placeholderId;
    }

    /**
     * Reads the file again, in the background. Until the new pixels are uploaded, the previous
     * image stays bound. Ignored while a load is already running.
     *
     * @param virtualPath virtual path to load from; normally the one the texture was created with
     */
    @Override
    public void reload(String virtualPath) { image.reload(virtualPath); }

    @Override 
    public void unbind() { 
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0); 
    }
    
    @Override public int  getWidth()  { return image.width(); }
    @Override public int  getHeight() { return image.height(); }
    @Override public int  getID()     { return id; }
    
    @Override 
    public void cleanup() {
        Logger.info(Logger.System.ASSET, "Releasing hardware storage resource for texture ID: %d", id);
        GL11.glDeleteTextures(id); 
        image.dispose();
    }
}
