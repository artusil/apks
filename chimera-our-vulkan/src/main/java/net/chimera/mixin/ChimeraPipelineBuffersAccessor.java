// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import java.util.List;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.descriptor.UBO;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = Pipeline.class, remap = false)
public interface ChimeraPipelineBuffersAccessor {
    @Accessor("buffers")
    List<UBO> chimera$getBuffers();
}
