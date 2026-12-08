// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ImageDescriptor.class, remap = false)
public interface ChimeraImageDescriptorAccessor {
    @Accessor("imageIdx")
    int chimera$imageIndex();
}
