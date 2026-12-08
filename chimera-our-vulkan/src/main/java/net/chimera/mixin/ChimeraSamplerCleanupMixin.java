// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import net.chimera.render.PackSamplerCache;
import net.vulkanmod.vulkan.texture.SamplerManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SamplerManager.class, remap = false)
public abstract class ChimeraSamplerCleanupMixin {
    @Inject(method = "cleanUp()V", at = @At("HEAD"), remap = false)
    private static void chimera$cleanSamplers(CallbackInfo ci) {
        PackSamplerCache.cleanUp();
    }
}
