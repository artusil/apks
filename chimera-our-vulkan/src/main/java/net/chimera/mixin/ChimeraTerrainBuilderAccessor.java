// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.vulkanmod.render.vertex.TerrainBuilder;
import net.vulkanmod.render.vertex.TerrainBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access to the actual fork's face buffers; the array itself remains owned by TerrainBuilder. */
@Mixin(value = TerrainBuilder.class, remap = false)
public interface ChimeraTerrainBuilderAccessor {
    @Accessor("bufferBuilders")
    TerrainBufferBuilder[] chimera$faceBuffers();
}
