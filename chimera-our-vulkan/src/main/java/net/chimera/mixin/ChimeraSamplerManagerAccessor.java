// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.mixin;

import it.unimi.dsi.fastutil.shorts.Short2LongMap;
import net.vulkanmod.vulkan.texture.SamplerManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;


/**
 * VulkanMod's sampler caches, read to recover how an image's sampler samples (SamplerProfile): a
 * VulkanImage keeps only the Vulkan sampler handle its texture parameters chose.
 */
@Mixin(value = SamplerManager.class, remap = false)
public interface ChimeraSamplerManagerAccessor {
    /** Texture samplers keyed by their flags (low byte) and mip ceiling (high byte). */
    @Accessor("SAMPLERS")
    static Short2LongMap chimera$samplers() {
        throw new AssertionError();
    }

}
