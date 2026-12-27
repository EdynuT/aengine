package com.aengine.graphics.vulkan;

import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK10.*;

/** Reads what Vulkan's functions return: nothing is thrown for a failure unless someone looks. */
final class Vk {

    private Vk() {}

    /**
     * Throws if a call failed. Positive results are not failures: they say how it went, and the
     * few calls that give one look at it themselves.
     *
     * @param result what the call returned
     * @param doing  what it was doing, as in "creating the swapchain"
     * @throws IllegalStateException for a negative result
     */
    static void check(int result, String doing) {
        if (result < 0) throw new IllegalStateException("Vulkan failed " + doing + ": " + name(result) + ".");
    }

    /** @return a result's name in the specification, or its number when it is not one we meet */
    static String name(int result) {
        return switch (result) {
            case VK_SUCCESS                        -> "VK_SUCCESS";
            case VK_NOT_READY                      -> "VK_NOT_READY";
            case VK_TIMEOUT                        -> "VK_TIMEOUT";
            case VK_SUBOPTIMAL_KHR                 -> "VK_SUBOPTIMAL_KHR";
            case VK_ERROR_OUT_OF_HOST_MEMORY       -> "VK_ERROR_OUT_OF_HOST_MEMORY";
            case VK_ERROR_OUT_OF_DEVICE_MEMORY     -> "VK_ERROR_OUT_OF_DEVICE_MEMORY";
            case VK_ERROR_INITIALIZATION_FAILED    -> "VK_ERROR_INITIALIZATION_FAILED";
            case VK_ERROR_DEVICE_LOST              -> "VK_ERROR_DEVICE_LOST";
            case VK_ERROR_LAYER_NOT_PRESENT        -> "VK_ERROR_LAYER_NOT_PRESENT";
            case VK_ERROR_EXTENSION_NOT_PRESENT    -> "VK_ERROR_EXTENSION_NOT_PRESENT";
            case VK_ERROR_FEATURE_NOT_PRESENT      -> "VK_ERROR_FEATURE_NOT_PRESENT";
            case VK_ERROR_INCOMPATIBLE_DRIVER      -> "VK_ERROR_INCOMPATIBLE_DRIVER";
            case VK_ERROR_SURFACE_LOST_KHR         -> "VK_ERROR_SURFACE_LOST_KHR";
            case VK_ERROR_NATIVE_WINDOW_IN_USE_KHR -> "VK_ERROR_NATIVE_WINDOW_IN_USE_KHR";
            case VK_ERROR_OUT_OF_DATE_KHR          -> "VK_ERROR_OUT_OF_DATE_KHR";
            default                                -> "result " + result;
        };
    }
}
