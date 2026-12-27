package com.aengine.graphics.vulkan;

/** This machine cannot use the Vulkan backend; the message says why, and another backend may be tried. */
public final class VulkanUnavailable extends Exception {

    /** @param why the reason, as a clause: "there is no driver" */
    VulkanUnavailable(String why) { super(why); }
}
