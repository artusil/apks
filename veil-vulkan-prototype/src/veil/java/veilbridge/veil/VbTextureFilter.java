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
@Mixin(targets = "foundry.veil.api.client.render.texture.TextureFilter", remap = false)
public abstract class VbTextureFilter {
    @Redirect(method = "applyToTextureTarget(I)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL14C;glTexParameteri(III)V", require = 0), remap = false)
    private static void veil$applyToTextureTarget$glTexParameteri(int a0, int a1, int a2) {
        veilbridge.VeilGlShim.glTexParameteri(a0, a1, a2);
    }
}
