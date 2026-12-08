// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.render.vertex;

import net.chimera.render.LightEmission;
import net.chimera.shaderpack.PackMaterialResolver;
import net.chimera.shaderpack.TerrainMaterialPlan;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.vulkanmod.render.vertex.TerrainBufferBuilder;

/** VulkanMod's terrain builder, writing the current block's or fluid's material identity into each vertex. */
public final class ChimeraExtTerrainBuilder extends TerrainBufferBuilder {
    private final PackMaterialResolver materialResolver;
    private final ChimeraExtVertexBuilder extendedVertexBuilder;

    /** One face buffer with its own quad writer and the extended vertex stride. */
    public ChimeraExtTerrainBuilder(int size, PackMaterialResolver materialResolver,
                                    TerrainMaterialPlan materialPlan) {
        this(size, materialResolver, materialPlan == null ? TerrainMaterialPlan.legacy() : materialPlan,
                true);
    }

    private ChimeraExtTerrainBuilder(int size, PackMaterialResolver materialResolver,
                                     TerrainMaterialPlan plan, boolean ignored) {
        this(size, materialResolver, plan, new ChimeraExtVertexBuilder(plan));
    }

    private ChimeraExtTerrainBuilder(int size, PackMaterialResolver materialResolver,
                                     TerrainMaterialPlan plan, ChimeraExtVertexBuilder writer) {
        super(size, plan.stride(), writer);
        this.materialResolver = materialResolver == null ? PackMaterialResolver.empty() : materialResolver;
        this.extendedVertexBuilder = writer;
    }

    /** Called after the host's setBlockAttributes, which passes the state only. */
    public void beginBlock(int localX, int localY, int localZ) {
        extendedVertexBuilder.setBlockPosition(localX, localY, localZ);
    }

    /** Iris's voxelizeLightBlocks quad ({@link ChimeraExtVertexBuilder#lightBlockQuad}). */
    public void lightBlockQuad(BlockState blockState, int localX, int localY, int localZ) {
        ensureCapacity();
        extendedVertexBuilder.lightBlockQuad(getPtr() + getNextElementByte(), materialResolver.resolve(blockState),
                LightEmission.of(blockState), localX, localY, localZ);
        for (int corner = 0; corner < 4; corner++) {
            endVertex();
        }
    }

    public void setBlockAttributes(BlockState blockState) {
        extendedVertexBuilder.setBlockData(materialResolver.resolve(blockState),
                ChimeraExtVertexBuilder.BLOCK_RENDER_TYPE, LightEmission.of(blockState));
    }

    /** As in Iris, the material is the fluid's own block but the light emission is the holding block's. */
    public void setFluidBlockAttributes(BlockState blockState, FluidState fluidState,
                                        int localX, int localY, int localZ) {
        extendedVertexBuilder.setBlockData(materialResolver.resolve(fluidState.createLegacyBlock()),
                ChimeraExtVertexBuilder.FLUID_RENDER_TYPE, LightEmission.of(blockState));
        extendedVertexBuilder.setBlockPosition(localX, localY, localZ);
    }
}
