// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.chimera.render.shader.ChimeraTerrainPipelines;
import net.chimera.render.vertex.SeparateAoColor;
import net.vulkanmod.render.chunk.build.frapi.helper.ColorHelper;
import net.vulkanmod.render.chunk.build.frapi.render.AbstractBlockRenderContext;
import net.vulkanmod.render.chunk.build.renderer.BlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Store unshaded block tint in RGB and light-pipeline brightness in alpha for separateAo packs. */
@Mixin(value = AbstractBlockRenderContext.class, remap = false)
public abstract class ChimeraBlockSeparateAoMixin {
    @Redirect(method = "shadeQuad", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/render/chunk/build/frapi/helper/ColorHelper;multiplyRGB(IF)I"), require = 2)
    private int chimera$separateAo(int argb, float brightness) {
        if ((Object) this instanceof BlockRenderer && ChimeraTerrainPipelines.separateAoActive()) {
            return SeparateAoColor.argb(argb, brightness);
        }
        return ColorHelper.multiplyRGB(argb, brightness);
    }
}
