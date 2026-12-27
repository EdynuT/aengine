package com.aengine.graphics.vulkan;

import com.aengine.graphics.TextureAPI;
import com.aengine.graphics.TextureFormat;
import com.aengine.graphics.vulkan.TextureTable.Texture;

import java.nio.ByteBuffer;

/**
 * {@link TextureAPI} on Vulkan for pixels the engine made, such as the interface's glyphs. Read
 * smoothly between pixels, and not repeated outside its edges.
 */
final class VulkanMemoryTexture implements TextureAPI {

    private final VulkanDevice owner;
    private final int width, height, handle;
    private final SampledImage image;

    VulkanMemoryTexture(VulkanDevice owner, int width, int height, TextureFormat format, ByteBuffer pixels) {
        this.owner = owner;
        this.width = width;
        this.height = height;
        this.image = new SampledImage(owner, width, height, format, false, pixels);
        this.handle = owner.textures().add(new Texture(image.view(), owner.descriptors().smooth()));
    }

    @Override public void bind(int slot) { owner.draws().texture(slot, handle); }
    @Override public void unbind()       { owner.draws().forget(handle); }
    @Override public int  getWidth()     { return width; }
    @Override public int  getHeight()    { return height; }
    @Override public int  getID()        { return handle; }

    @Override
    public void cleanup() {
        owner.draws().forget(handle);
        owner.textures().remove(handle);
        image.cleanup();
    }
}
