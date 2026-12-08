// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.vulkan.VK10.*;

class PackSamplerCacheTest {
    @Test void mapsFiltersWrapAndComparison() {
        assertEquals(VK_FILTER_NEAREST, PackSamplerCache.minFilter(GL_NEAREST_MIPMAP_LINEAR));
        assertEquals(VK_FILTER_LINEAR, PackSamplerCache.minFilter(GL_LINEAR_MIPMAP_NEAREST));
        assertEquals(VK_SAMPLER_MIPMAP_MODE_LINEAR, PackSamplerCache.mipFilter(GL_NEAREST_MIPMAP_LINEAR));
        assertEquals(VK_SAMPLER_MIPMAP_MODE_NEAREST, PackSamplerCache.mipFilter(GL_LINEAR_MIPMAP_NEAREST));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE, PackSamplerCache.wrap(GL_CLAMP_TO_EDGE));
        assertEquals(VK_SAMPLER_ADDRESS_MODE_REPEAT, PackSamplerCache.wrap(GL_REPEAT));
        assertEquals(VK_COMPARE_OP_LESS_OR_EQUAL, PackSamplerCache.compare(GL_LEQUAL));
        assertThrows(IllegalArgumentException.class, () -> PackSamplerCache.magFilter(GL_LINEAR_MIPMAP_LINEAR));
        assertThrows(IllegalArgumentException.class, () -> PackSamplerCache.wrap(-1));
    }
}
