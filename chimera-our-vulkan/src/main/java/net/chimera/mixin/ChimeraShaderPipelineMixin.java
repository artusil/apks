// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.chimera.render.shader.ChimeraEntityBridge;
import net.chimera.render.shader.ChimeraSkyBridge;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import org.spongepowered.asm.mixin.Mixin;

/** Replace the target VulkanMod's merged ShaderInstance bindPipeline while a pack draw is active. */
@Mixin(value = ShaderInstance.class, priority = 1100)
public abstract class ChimeraShaderPipelineMixin {
    @WrapMethod(method = "bindPipeline()V", remap = false)
    private void chimera$packPipeline(Operation<Void> original) {
        GraphicsPipeline pack = ChimeraEntityBridge.pipeline();
        if (pack == null) pack = ChimeraSkyBridge.pipeline();
        if (pack == null) {
            original.call();
            return;
        }
        Renderer renderer = Renderer.getInstance();
        renderer.bindGraphicsPipeline(pack);
        VTextureSelector.bindShaderTextures(pack);
        renderer.uploadAndBindUBOs(pack);
    }
}
