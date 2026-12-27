package com.aengine.graphics.vulkan;

import com.aengine.utils.Logger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkApplicationInfo;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackDataEXT;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackEXT;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCreateInfoEXT;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkInstanceCreateInfo;
import org.lwjgl.vulkan.VkLayerProperties;

import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.concurrent.atomic.AtomicInteger;

import static org.lwjgl.glfw.GLFWVulkan.glfwGetRequiredInstanceExtensions;
import static org.lwjgl.glfw.GLFWVulkan.glfwVulkanSupported;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.EXTDebugUtils.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * The program's connection to Vulkan itself, before any GPU is chosen.
 *
 * <p>Vulkan checks almost nothing: a wrong call may crash, draw garbage or work here and fail on
 * another GPU. The <em>validation layer</em> sits between the program and the driver and checks
 * every call. It is slow, so it is on only with {@code -Daengine.vulkan.validation=true}, and it
 * comes with the Vulkan SDK or the system's packages, not with the driver.</p>
 */
final class VulkanInstance {

    private static final String VALIDATION = "VK_LAYER_KHRONOS_validation";

    private final VkInstance handle;
    private final AtomicInteger problems = new AtomicInteger();   // drivers may report from their own threads

    private VkDebugUtilsMessengerCallbackEXT listener;
    private long messenger = VK_NULL_HANDLE;

    /**
     * Connects to Vulkan. GLFW must be initialised.
     *
     * @throws VulkanUnavailable if there is no driver, or it cannot show images in a window
     */
    VulkanInstance() throws VulkanUnavailable {
        // Asked first: without Vulkan's loader, which comes with the drivers, merely using one of
        // LWJGL's Vulkan classes fails.
        if (!glfwVulkanSupported()) throw new VulkanUnavailable("Vulkan is not installed");

        try (MemoryStack stack = stackPush()) {
            PointerBuffer forWindows = glfwGetRequiredInstanceExtensions();
            if (forWindows == null) throw new VulkanUnavailable("no Vulkan driver that draws into windows was found");
            boolean validation = Boolean.getBoolean("aengine.vulkan.validation") && validationInstalled(stack);

            PointerBuffer extensions = stack.mallocPointer(forWindows.remaining() + 1).put(forWindows);
            if (validation) extensions.put(stack.UTF8(VK_EXT_DEBUG_UTILS_EXTENSION_NAME));

            VkInstanceCreateInfo info = VkInstanceCreateInfo.calloc(stack).sType$Default()
                .pApplicationInfo(VkApplicationInfo.calloc(stack).sType$Default()
                    .pEngineName(stack.UTF8("AEngine"))
                    // The version we keep to, not the newest the driver has: the validation
                    // layer then reports anything a 1.0 driver would not understand.
                    .apiVersion(VK_API_VERSION_1_0))
                .ppEnabledExtensionNames(extensions.flip());
            VkDebugUtilsMessengerCreateInfoEXT listening = null;
            if (validation) {
                listening = listening(stack);
                info.ppEnabledLayerNames(stack.pointers(stack.UTF8(VALIDATION)))
                    .pNext(listening.address());   // covers creating and destroying the instance too
            }

            PointerBuffer created = stack.mallocPointer(1);
            int result = vkCreateInstance(info, null, created);
            if (result != VK_SUCCESS) {
                if (listener != null) listener.free();
                throw new VulkanUnavailable("the driver did not start (" + Vk.name(result) + ")");
            }
            handle = new VkInstance(created.get(0), info);

            if (validation) {
                LongBuffer id = stack.mallocLong(1);
                Vk.check(vkCreateDebugUtilsMessengerEXT(handle, listening, null, id), "listening to the validation layer");
                messenger = id.get(0);
                Logger.info(Logger.System.RENDERER, "Vulkan's validation layer is on: every call is checked.");
            }
        }
    }

    private static boolean validationInstalled(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        vkEnumerateInstanceLayerProperties(count, null);
        VkLayerProperties.Buffer layers = VkLayerProperties.malloc(count.get(0), stack);
        vkEnumerateInstanceLayerProperties(count, layers);
        boolean layer = layers.stream().anyMatch(l -> l.layerNameString().equals(VALIDATION));

        boolean messages = false;
        if (layer) {
            vkEnumerateInstanceExtensionProperties(VALIDATION, count, null);
            VkExtensionProperties.Buffer own = VkExtensionProperties.malloc(count.get(0), stack);
            vkEnumerateInstanceExtensionProperties(VALIDATION, count, own);
            messages = own.stream().anyMatch(e -> e.extensionNameString().equals(VK_EXT_DEBUG_UTILS_EXTENSION_NAME));
        }
        if (!layer || !messages) {
            Logger.warn(Logger.System.RENDERER, "Vulkan's validation layer was asked for and is not installed;"
                + " it comes with the Vulkan SDK. Nothing is checked.");
        }
        return layer && messages;
    }

    private VkDebugUtilsMessengerCreateInfoEXT listening(MemoryStack stack) {
        listener = VkDebugUtilsMessengerCallbackEXT.create((severity, types, data, user) -> {
            String message = VkDebugUtilsMessengerCallbackDataEXT.create(data).pMessageString();
            problems.incrementAndGet();
            if ((severity & VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT) != 0) {
                Logger.error(Logger.System.RENDERER, "Vulkan validation: %s", message);
            } else {
                Logger.warn(Logger.System.RENDERER, "Vulkan validation: %s", message);
            }
            return VK_FALSE;   // go on with the call that was wrong, as without the layer
        });
        return VkDebugUtilsMessengerCreateInfoEXT.calloc(stack).sType$Default()
            .messageSeverity(VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
            .messageType(VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT
                | VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT)
            .pfnUserCallback(listener);
    }

    VkInstance handle() { return handle; }

    /** @return whether the validation layer is checking the calls */
    boolean validated() { return listener != null; }

    /** @return how many warnings and errors the validation layer has given; right after {@link #cleanup} too */
    int problems() { return problems.get(); }

    /** Ends the connection. Everything made from it must be gone. */
    void cleanup() {
        if (messenger != VK_NULL_HANDLE) vkDestroyDebugUtilsMessengerEXT(handle, messenger, null);
        vkDestroyInstance(handle, null);
        if (listener != null) listener.free();   // last: destroying the instance reports what was left behind
    }
}
