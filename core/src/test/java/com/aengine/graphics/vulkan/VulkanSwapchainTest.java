package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.VulkanSwapchain.Format;
import com.aengine.graphics.vulkan.VulkanSwapchain.Size;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.aengine.graphics.vulkan.VulkanSwapchain.chooseFormat;
import static com.aengine.graphics.vulkan.VulkanSwapchain.chooseImageCount;
import static com.aengine.graphics.vulkan.VulkanSwapchain.chooseSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.vulkan.KHRSurface.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR;
import static org.lwjgl.vulkan.VK10.*;

/** What the window's images are made like, from what drivers answer; no GPU needed. */
class VulkanSwapchainTest {

    private static Format srgb(int format) { return new Format(format, VK_COLOR_SPACE_SRGB_NONLINEAR_KHR); }

    @Test
    void aFormatWithoutSrgbConversionIsPreferred() {
        assertEquals(srgb(VK_FORMAT_B8G8R8A8_UNORM),
            chooseFormat(List.of(srgb(VK_FORMAT_B8G8R8A8_SRGB), srgb(VK_FORMAT_B8G8R8A8_UNORM))));
        assertEquals(srgb(VK_FORMAT_R8G8B8A8_UNORM),
            chooseFormat(List.of(srgb(VK_FORMAT_R8G8B8A8_SRGB), srgb(VK_FORMAT_R8G8B8A8_UNORM))));
        assertEquals(srgb(VK_FORMAT_R5G6B5_UNORM_PACK16),
            chooseFormat(List.of(srgb(VK_FORMAT_R5G6B5_UNORM_PACK16))), "the first, when neither is offered");
    }

    @Test
    void aWideColourSpaceIsNotTakenForItsFormat() {
        Format wide = new Format(VK_FORMAT_B8G8R8A8_UNORM, 1000104001);
        assertEquals(srgb(VK_FORMAT_R8G8B8A8_UNORM), chooseFormat(List.of(wide, srgb(VK_FORMAT_R8G8B8A8_UNORM))));
    }

    @Test
    void undefinedMeansAnyFormat() {
        assertEquals(srgb(VK_FORMAT_B8G8R8A8_UNORM), chooseFormat(List.of(srgb(VK_FORMAT_UNDEFINED))));
    }

    @Test
    void theWindowDecidesTheSizeWhenTheSurfaceDoesNot() {
        assertEquals(new Size(1280, 720),
            chooseSize(new Size(-1, -1), new Size(1, 1), new Size(16384, 16384), new Size(1280, 720)));
        assertEquals(new Size(4096, 720),
            chooseSize(new Size(-1, -1), new Size(1, 1), new Size(4096, 4096), new Size(5000, 720)), "within its limits");
    }

    @Test
    void otherwiseTheSurfaceDoes() {
        assertEquals(new Size(800, 600),
            chooseSize(new Size(800, 600), new Size(1, 1), new Size(4096, 4096), new Size(1280, 720)));
    }

    @Test
    void aMinimisedWindowHasNoSize() {
        assertTrue(chooseSize(new Size(-1, -1), new Size(1, 1), new Size(4096, 4096), new Size(0, 0)).empty());
        assertTrue(chooseSize(new Size(0, 0), new Size(0, 0), new Size(0, 0), new Size(1280, 720)).empty());
        assertFalse(new Size(1, 1).empty());
    }

    @Test
    void oneImageMoreThanTheLeastWithinTheLimit() {
        assertEquals(3, chooseImageCount(2, 0), "0 is no limit");
        assertEquals(4, chooseImageCount(3, 8));
        assertEquals(2, chooseImageCount(2, 2));
    }
}
