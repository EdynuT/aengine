package com.aengine.graphics.vulkan;

import com.aengine.utils.Logger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkDeviceCreateInfo;
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceLimits;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkQueueFamilyProperties;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.glfw.GLFWVulkan.glfwGetPhysicalDevicePresentationSupport;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME;
import static org.lwjgl.vulkan.VK10.*;

/**
 * The GPU drawn with. Vulkan splits it in two: the <em>physical device</em>, which only answers
 * questions, and the <em>logical device</em> opened on it, which makes everything else. Work
 * reaches the GPU through a <em>queue</em>; queues come in families, each able to do some kinds
 * of work, and one that both draws and presents is all the engine needs.
 */
final class VulkanGpu {

    /** The most texture slots used. Some drivers offer millions, and the sprite shader is written with one case for each. */
    private static final int MOST_TEXTURE_SLOTS = 32;

    /** From the most wanted to the least: a processor pretending to be a GPU is still better than none. */
    private static final List<Integer> PREFERENCE = List.of(
        VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU, VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU,
        VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU, VK_PHYSICAL_DEVICE_TYPE_OTHER, VK_PHYSICAL_DEVICE_TYPE_CPU);

    /**
     * What choosing a GPU looks at.
     *
     * @param name        the GPU's name
     * @param type        a {@code VK_PHYSICAL_DEVICE_TYPE}
     * @param queueFamily a queue family that draws and presents, or -1 if it has none
     * @param swapchain   whether it can make images for a window
     */
    record Candidate(String name, int type, int queueFamily, boolean swapchain) {
        boolean usable() { return queueFamily >= 0 && swapchain; }
    }

    private final VkPhysicalDevice physical;
    private final VkDevice device;
    private final VkQueue queue;
    private final int queueFamily;

    private final String name, vendor, version;
    private final int maxTextureSlots, maxTextureSize, maxRenderTargetSize;
    private final int uniformAlignment, depthFormat;

    /**
     * Chooses a GPU and opens it.
     *
     * @param instance the connection to Vulkan
     * @throws VulkanUnavailable if no GPU can draw into a window
     */
    VulkanGpu(VulkanInstance instance) throws VulkanUnavailable {
        try (MemoryStack stack = stackPush()) {
            List<VkPhysicalDevice> gpus = list(instance.handle(), stack);
            List<Candidate> found = new ArrayList<>();
            for (VkPhysicalDevice gpu : gpus) {
                Candidate candidate = describe(instance.handle(), gpu);
                found.add(candidate);
                Logger.info(Logger.System.RENDERER, "Vulkan GPU found: %s%s.", candidate.name(),
                    candidate.usable() ? "" : " (it cannot draw into a window)");
            }
            int chosen = choose(found);
            if (chosen < 0) throw new VulkanUnavailable("no GPU with a Vulkan driver can draw into a window");

            physical    = gpus.get(chosen);
            queueFamily = found.get(chosen).queueFamily();

            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
            vkGetPhysicalDeviceProperties(physical, properties);
            VkPhysicalDeviceLimits limits = properties.limits();
            int api = properties.apiVersion();
            name    = properties.deviceNameString();
            vendor  = vendorName(properties.vendorID());
            version = "Vulkan " + VK_VERSION_MAJOR(api) + "." + VK_VERSION_MINOR(api) + "." + VK_VERSION_PATCH(api);
            maxTextureSlots     = textureSlots(limits.maxPerStageDescriptorSamplers(), limits.maxPerStageDescriptorSampledImages());
            maxTextureSize      = limits.maxImageDimension2D();
            uniformAlignment    = (int) limits.minUniformBufferOffsetAlignment();
            depthFormat         = depthFormat(stack);
            maxRenderTargetSize = Math.min(limits.maxFramebufferWidth(), limits.maxFramebufferHeight());

            device = open(stack);
            PointerBuffer first = stack.mallocPointer(1);
            vkGetDeviceQueue(device, queueFamily, 0, first);
            queue = new VkQueue(first.get(0), device);
            Logger.info(Logger.System.RENDERER, "Drawing with %s.", name);
        }
    }

    /**
     * Picks the GPU to draw with: a discrete one before an integrated one, and the first of equals.
     *
     * @param found the GPUs, in the driver's order
     * @return the index of the one to use, or -1 if none can draw into a window
     */
    static int choose(List<Candidate> found) {
        int best = -1, bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < found.size(); i++) {
            int rank = PREFERENCE.indexOf(found.get(i).type());
            if (rank < 0) rank = PREFERENCE.size();
            if (found.get(i).usable() && rank < bestRank) {
                best = i;
                bestRank = rank;
            }
        }
        return best;
    }

    /**
     * How many textures one draw may read.
     *
     * @param samplers      the GPU's limit of samplers in a shader, unsigned
     * @param sampledImages its limit of images read through them, unsigned
     * @return the smaller, at most 32
     */
    static int textureSlots(int samplers, int sampledImages) {
        long least = Math.min(Integer.toUnsignedLong(samplers), Integer.toUnsignedLong(sampledImages));
        return (int) Math.min(least, MOST_TEXTURE_SLOTS);
    }

    private static List<VkPhysicalDevice> list(VkInstance instance, MemoryStack stack) {
        // Vulkan lists things in two calls: how many there are, then the list itself.
        IntBuffer count = stack.mallocInt(1);
        Vk.check(vkEnumeratePhysicalDevices(instance, count, null), "counting the GPUs");
        List<VkPhysicalDevice> gpus = new ArrayList<>();
        if (count.get(0) == 0) return gpus;
        PointerBuffer handles = stack.mallocPointer(count.get(0));
        Vk.check(vkEnumeratePhysicalDevices(instance, count, handles), "listing the GPUs");
        for (int i = 0; i < count.get(0); i++) gpus.add(new VkPhysicalDevice(handles.get(i), instance));
        return gpus;
    }

    private static Candidate describe(VkInstance instance, VkPhysicalDevice gpu) {
        try (MemoryStack stack = stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
            vkGetPhysicalDeviceProperties(gpu, properties);

            IntBuffer count = stack.mallocInt(1);
            vkGetPhysicalDeviceQueueFamilyProperties(gpu, count, null);
            VkQueueFamilyProperties.Buffer families = VkQueueFamilyProperties.malloc(count.get(0), stack);
            vkGetPhysicalDeviceQueueFamilyProperties(gpu, count, families);
            int family = -1;
            for (int i = 0; i < families.capacity() && family < 0; i++) {
                boolean draws = (families.get(i).queueFlags() & VK_QUEUE_GRAPHICS_BIT) != 0;
                if (draws && glfwGetPhysicalDevicePresentationSupport(instance, gpu, i)) family = i;
            }

            return new Candidate(properties.deviceNameString(), properties.deviceType(), family, hasSwapchains(gpu));
        }
    }

    private static boolean hasSwapchains(VkPhysicalDevice gpu) {
        try (MemoryStack stack = stackPush()) {
            IntBuffer count = stack.mallocInt(1);
            Vk.check(vkEnumerateDeviceExtensionProperties(gpu, (String) null, count, null), "counting a GPU's extensions");
            // On the heap: a GPU has hundreds, at 260 bytes each, and the stack holds 64 KB.
            VkExtensionProperties.Buffer extensions = VkExtensionProperties.malloc(count.get(0));
            try {
                Vk.check(vkEnumerateDeviceExtensionProperties(gpu, (String) null, count, extensions), "listing a GPU's extensions");
                return extensions.stream().anyMatch(e -> e.extensionNameString().equals(VK_KHR_SWAPCHAIN_EXTENSION_NAME));
            } finally {
                extensions.free();
            }
        }
    }

    /** Every GPU has at least one of these two. The first is what the OpenGL backend uses. */
    private int depthFormat(MemoryStack stack) {
        VkFormatProperties properties = VkFormatProperties.malloc(stack);
        vkGetPhysicalDeviceFormatProperties(physical, VK_FORMAT_X8_D24_UNORM_PACK32, properties);
        boolean usable = (properties.optimalTilingFeatures() & VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT) != 0;
        return usable ? VK_FORMAT_X8_D24_UNORM_PACK32 : VK_FORMAT_D32_SFLOAT;
    }

    private VkDevice open(MemoryStack stack) {
        VkDeviceQueueCreateInfo.Buffer queues = VkDeviceQueueCreateInfo.calloc(1, stack).sType$Default()
            .queueFamilyIndex(queueFamily)
            .pQueuePriorities(stack.floats(1.0f));
        VkDeviceCreateInfo info = VkDeviceCreateInfo.calloc(stack).sType$Default()
            .pQueueCreateInfos(queues)
            .ppEnabledExtensionNames(stack.pointers(stack.UTF8(VK_KHR_SWAPCHAIN_EXTENSION_NAME)));
        PointerBuffer created = stack.mallocPointer(1);
        Vk.check(vkCreateDevice(physical, info, null, created), "opening " + name);
        return new VkDevice(created.get(0), physical, info);
    }

    private static String vendorName(int id) {
        return switch (id) {
            case 0x1002  -> "AMD";
            case 0x10DE  -> "NVIDIA";
            case 0x8086  -> "Intel";
            case 0x13B5  -> "ARM";
            case 0x5143  -> "Qualcomm";
            case 0x10005 -> "Mesa";
            default      -> String.format("vendor 0x%X", id);
        };
    }

    VkPhysicalDevice physical()   { return physical; }
    VkDevice device()             { return device; }
    VkQueue queue()               { return queue; }
    int     queueFamily()         { return queueFamily; }
    String  name()                { return name; }
    String  vendor()              { return vendor; }
    String  version()             { return version; }
    int     maxTextureSlots()     { return maxTextureSlots; }
    int     maxTextureSize()      { return maxTextureSize; }
    int     maxRenderTargetSize() { return maxRenderTargetSize; }
    /** @return what a uniform buffer's offsets must be multiples of */
    int     uniformAlignment()    { return uniformAlignment; }
    /** @return the {@code VK_FORMAT} of depth buffers */
    int     depthFormat()         { return depthFormat; }

    /** Closes the GPU. Everything made on it must be gone. */
    void cleanup() { vkDestroyDevice(device, null); }
}
