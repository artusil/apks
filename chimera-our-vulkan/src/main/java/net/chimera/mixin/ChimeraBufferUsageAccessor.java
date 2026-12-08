// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a UniformBuffer-compatible storage buffer select its usage before allocation. */
@Mixin(value = Buffer.class, remap = false)
public interface ChimeraBufferUsageAccessor {
    @Mutable
    @Accessor("usage")
    void chimera$setUsage(int usage);
}
