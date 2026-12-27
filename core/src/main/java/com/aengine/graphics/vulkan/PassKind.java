package com.aengine.graphics.vulkan;

import static org.lwjgl.vulkan.VK10.VK_FRONT_FACE_CLOCKWISE;
import static org.lwjgl.vulkan.VK10.VK_FRONT_FACE_COUNTER_CLOCKWISE;

/**
 * What a pass draws into. A Vulkan pipeline is made for one kind of pass, and the two differ in
 * which way is up.
 *
 * <p>OpenGL's Y points up and Vulkan's down. An image is drawn as it is, which puts its bottom row
 * first in memory: where OpenGL has it too, so what samples it finds the same picture. The window
 * is shown to a person, so there Y is turned over. Turning it over also turns every triangle
 * around, so which order of vertices is the front changes with it.</p>
 */
enum PassKind {

    /** Into a {@link VulkanFrameBuffer}: colour and depth, the bottom row first. */
    IMAGE(1.0f, VK_FRONT_FACE_CLOCKWISE, true),

    /** Into the window: colour alone, the top row first. */
    WINDOW(-1.0f, VK_FRONT_FACE_COUNTER_CLOCKWISE, false);

    /** What Y is multiplied by at the end of the vertex shader. */
    final float up;
    /** The {@code VK_FRONT_FACE} that is the engine's front, counter-clockwise with Y up. */
    final int frontFace;
    /** Whether there is a depth buffer. */
    final boolean depth;

    PassKind(float up, int frontFace, boolean depth) {
        this.up = up;
        this.frontFace = frontFace;
        this.depth = depth;
    }
}
