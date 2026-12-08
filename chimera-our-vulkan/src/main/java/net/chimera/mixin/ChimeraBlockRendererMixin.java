// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.chimera.render.vertex.ChimeraExtTerrainBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.vulkanmod.render.chunk.build.renderer.BlockRenderer;
import net.vulkanmod.render.chunk.build.light.data.QuadLightData;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.model.quad.ModelQuadView;
import net.vulkanmod.render.vertex.TerrainBuilder;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Propagate the block position to each face buffer of the actual selected terrain builder. */
@Mixin(value = BlockRenderer.class, remap = false)
public abstract class ChimeraBlockRendererMixin {
    @Unique private int chimera$blockX;
    @Unique private int chimera$blockY;
    @Unique private int chimera$blockZ;

    @Inject(method = "renderBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lorg/joml/Vector3f;)V", at = @At("HEAD"), remap = false)
    private void chimera$rememberBlock(BlockState state, BlockPos pos, Vector3f offset, CallbackInfo ci) {
        chimera$blockX = pos.getX() & 15;
        chimera$blockY = pos.getY() & 15;
        chimera$blockZ = pos.getZ() & 15;
    }

    @Inject(method = "bufferQuad(Lnet/vulkanmod/render/vertex/TerrainBuilder;Lorg/joml/Vector3f;Lnet/vulkanmod/render/model/quad/ModelQuadView;Lnet/vulkanmod/render/chunk/build/light/data/QuadLightData;)V", at = @At("HEAD"), remap = false)
    private void chimera$beginBlock(TerrainBuilder builder, Vector3f offset, ModelQuadView quad,
                                    QuadLightData light, CallbackInfo ci) {
        for (int face = 0; face < QuadFacing.COUNT; face++) {
            if (builder.getBufferBuilder(face) instanceof ChimeraExtTerrainBuilder extended) {
                extended.beginBlock(chimera$blockX, chimera$blockY, chimera$blockZ);
            }
        }
    }
}
