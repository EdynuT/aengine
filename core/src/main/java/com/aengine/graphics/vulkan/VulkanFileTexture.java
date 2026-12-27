package com.aengine.graphics.vulkan;

import com.aengine.graphics.StreamedImage;
import com.aengine.graphics.StreamedImage.Pixels;
import com.aengine.graphics.TextureAPI;
import com.aengine.graphics.TextureFormat;
import com.aengine.graphics.vulkan.TextureTable.Texture;
import com.aengine.utils.Logger;

/**
 * {@link TextureAPI} on Vulkan for the project's image files, read in the background by a
 * {@link StreamedImage}. Drawn with crisp pixels, and repeated outside its edges.
 *
 * <p>The handle is given at once and stays the same. Behind it is a white pixel until the file is
 * read, then its image, and after a reload the new one: the first {@link #bind} that finds pixels
 * waiting copies them to the GPU.</p>
 */
final class VulkanFileTexture implements TextureAPI {

    private final VulkanDevice owner;
    private final StreamedImage file;
    private final int handle;
    private SampledImage image;   // null while the white pixel stands for it

    VulkanFileTexture(VulkanDevice owner, String virtualPath) {
        this.owner = owner;
        this.handle = owner.textures().add(owner.white());
        this.file = new StreamedImage(virtualPath);
    }

    @Override
    public void bind(int slot) {
        try (Pixels decoded = file.take()) {
            if (decoded != null) upload(decoded);
        }
        owner.draws().texture(slot, handle);
    }

    private void upload(Pixels decoded) {
        int width = decoded.width(), height = decoded.height(), most = owner.gpu().maxTextureSize();
        if (width > most || height > most) {
            Logger.error(Logger.System.ASSET, "Texture %d is %dx%d pixels, and this GPU takes %d at most: it is not shown.", handle, width, height, most);
            return;
        }
        SampledImage old = image;
        image = new SampledImage(owner, width, height, TextureFormat.RGBA8, true, decoded.data());
        owner.textures().replace(handle, new Texture(image.view(), owner.descriptors().pixelated()));
        if (old != null) old.cleanup();
        Logger.info(Logger.System.ASSET, "Texture %d copied to the GPU [%dx%d]", handle, width, height);
    }

    @Override public void reload(String virtualPath) { file.reload(virtualPath); }
    @Override public void unbind()    { owner.draws().forget(handle); }
    @Override public int  getWidth()  { return file.width(); }
    @Override public int  getHeight() { return file.height(); }
    @Override public int  getID()     { return handle; }

    @Override
    public void cleanup() {
        file.dispose();
        owner.draws().forget(handle);
        owner.textures().remove(handle);
        if (image != null) image.cleanup();
    }
}
