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
@Mixin(targets = "foundry.veil.api.client.render.ext.VeilMultiBind$1", remap = false)
public abstract class VbVeilMultiBind_1 {
    @Redirect(method = "bindTextures(ILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$bindTextures$glBindTexture(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
    @Redirect(method = "bindTextures(I[I[I)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$bindTextures$glBindTexture_2(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
}
