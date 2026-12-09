package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Generated from the embedded Veil/Sable jars: sends this class's direct LWJGL
 * OpenGL calls to VulkanMod's GL emulation. Calls without a real VulkanMod
 * counterpart are left untouched and still hit the null OpenGL function table.
 * Never verified in a client.
 */
@Mixin(targets = "foundry.veil.api.client.render.texture.CubemapTexture", remap = false)
public abstract class VbCubemapTexture {
    @Redirect(method = "setFilter(ZZ)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL13C;glTexParameteri(III)V", require = 0), remap = false)
    private static void veil$setFilter$glTexParameteri(int a0, int a1, int a2) {
        veilbridge.VeilGlShim.glTexParameteri(a0, a1, a2);
    }
    @Redirect(method = "lambda$bind$0()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL13C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$lambda_bind_0$glBindTexture(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
}
