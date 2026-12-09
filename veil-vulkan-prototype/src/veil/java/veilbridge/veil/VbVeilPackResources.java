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
@Mixin(targets = "foundry.veil.impl.resource.VeilPackResources", remap = false)
public abstract class VbVeilPackResources {
    @Redirect(method = "loadIcon(Lcom/mojang/blaze3d/platform/NativeImage;Z)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glGenTextures()I", require = 0), remap = false)
    private static int veil$loadIcon$glGenTextures() {
        return veilbridge.VeilGlShim.glGenTexture();
    }
    @Redirect(method = "loadIcon(Lcom/mojang/blaze3d/platform/NativeImage;Z)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glTexParameteri(III)V", require = 0), remap = false)
    private static void veil$loadIcon$glTexParameteri(int a0, int a1, int a2) {
        veilbridge.VeilGlShim.glTexParameteri(a0, a1, a2);
    }
    @Redirect(method = "free()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glDeleteTextures(I)V", require = 0), remap = false)
    private static void veil$free$glDeleteTextures(int a0) {
        veilbridge.VeilGlShim.glDeleteTextures(a0);
    }
}
