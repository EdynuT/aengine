package com.aengine.graphics.vulkan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SampledImageTest {

    @Test
    void levelsGoDownToOnePixel() {
        assertEquals(1,  SampledImage.levels(1, 1));
        assertEquals(9,  SampledImage.levels(256, 256));
        assertEquals(7,  SampledImage.levels(100, 60));
        assertEquals(10, SampledImage.levels(1, 512));
    }
}
