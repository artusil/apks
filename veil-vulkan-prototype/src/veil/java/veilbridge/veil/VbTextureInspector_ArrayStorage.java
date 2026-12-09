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
@Mixin(targets = "foundry.veil.impl.client.editor.TextureInspector$ArrayStorage", remap = false)
public abstract class VbTextureInspector_ArrayStorage {
    @Redirect(method = "render(IIII)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glDeleteTextures([I)V", require = 0), remap = false)
    private static void veil$render$glDeleteTextures(int[] a0) {
        veilbridge.VeilGlShim.glDeleteTextures(a0);
    }
    @Redirect(method = "render(IIII)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$render$glBindTexture(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
    @Redirect(method = "free()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glDeleteTextures([I)V", require = 0), remap = false)
    private static void veil$free$glDeleteTextures(int[] a0) {
        veilbridge.VeilGlShim.glDeleteTextures(a0);
    }
}
