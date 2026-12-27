package com.aengine.graphics.vulkan;

import com.aengine.graphics.vulkan.VulkanGpu.Candidate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.vulkan.VK10.VK_PHYSICAL_DEVICE_TYPE_CPU;
import static org.lwjgl.vulkan.VK10.VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU;
import static org.lwjgl.vulkan.VK10.VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU;

/** Which GPU is taken, and the limits reported for it; no GPU needed. */
class VulkanGpuTest {

    private static final int DISCRETE   = VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU;
    private static final int INTEGRATED = VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU;
    private static final int CPU        = VK_PHYSICAL_DEVICE_TYPE_CPU;

    private static Candidate gpu(int type, int queueFamily, boolean swapchain) {
        return new Candidate("gpu", type, queueFamily, swapchain);
    }

    @Test
    void aDiscreteGpuIsPreferredWhateverTheOrder() {
        assertEquals(1, VulkanGpu.choose(List.of(gpu(INTEGRATED, 0, true), gpu(DISCRETE, 0, true))));
        assertEquals(0, VulkanGpu.choose(List.of(gpu(DISCRETE, 0, true), gpu(INTEGRATED, 0, true))));
        assertEquals(0, VulkanGpu.choose(List.of(gpu(DISCRETE, 0, true), gpu(DISCRETE, 0, true))), "the first of equals");
    }

    @Test
    void aGpuThatCannotPresentIsNotChosen() {
        assertEquals(1, VulkanGpu.choose(List.of(gpu(DISCRETE, -1, true), gpu(CPU, 0, true))));
        assertEquals(-1, VulkanGpu.choose(List.of(gpu(DISCRETE, 0, false))));
        assertEquals(-1, VulkanGpu.choose(List.of()));
    }

    @Test
    void textureSlotsAreCapped() {
        assertEquals(32, VulkanGpu.textureSlots(8_388_606, 8_388_606));
        assertEquals(16, VulkanGpu.textureSlots(16, 128));
        assertEquals(32, VulkanGpu.textureSlots(-1, -1), "unsigned: the largest number there is");
    }
}
