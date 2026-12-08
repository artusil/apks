// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.render.vertex;

import net.chimera.mixin.ChimeraTerrainBuilderAccessor;
import net.chimera.shaderpack.PackMaterialResolver;
import net.chimera.shaderpack.TerrainMaterialPlan;
import net.minecraft.world.level.block.state.BlockState;
import net.vulkanmod.render.vertex.TerrainBuilder;
import net.vulkanmod.render.vertex.TerrainBufferBuilder;

/** Section builder matching the target VulkanMod's per-facing buffer architecture. */
public final class ChimeraTerrainBuilder extends TerrainBuilder {
    public ChimeraTerrainBuilder(int size, PackMaterialResolver resolver, TerrainMaterialPlan plan) {
        super(size);
        TerrainBufferBuilder[] faces = ((ChimeraTerrainBuilderAccessor) (Object) this).chimera$faceBuffers();
        TerrainBufferBuilder[] replacements = new TerrainBufferBuilder[faces.length];
        int made = 0;
        try {
            // The host splits the budget across facings. Never construct a zero-byte buffer.
            int faceSize = Math.max(1, size / faces.length);
            for (; made < replacements.length; made++)
                replacements[made] = new ChimeraExtTerrainBuilder(faceSize, resolver, plan);
        } catch (RuntimeException | Error failure) {
            for (int i = 0; i < made; i++) replacements[i].free();
            super.free();
            throw failure;
        }
        for (int i = 0; i < faces.length; i++) {
            faces[i].free();
            faces[i] = replacements[i];
        }
    }

    @Override
    public void setBlockAttributes(BlockState state) {
        for (TerrainBufferBuilder buffer : ((ChimeraTerrainBuilderAccessor) (Object) this).chimera$faceBuffers())
            ((ChimeraExtTerrainBuilder) buffer).setBlockAttributes(state);
    }
}
