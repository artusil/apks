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
@Mixin(targets = "foundry.veil.impl.client.render.framebuffer.LegacyAdvancedFboImpl", remap = false)
public abstract class VbLegacyAdvancedFboImpl {
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glGenFramebuffers()I", require = 0), remap = false)
    private static int veil$create$glGenFramebuffers() {
        return veilbridge.VeilGlShim.glGenFramebuffer();
    }
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glCheckFramebufferStatus(I)I", require = 0), remap = false)
    private static int veil$create$glCheckFramebufferStatus(int a0) {
        return veilbridge.VeilGlShim.glCheckFramebufferStatus(a0);
    }
    @Redirect(method = "resolveToFbo(IIIII)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glBlitFramebuffer(IIIIIIIIII)V", require = 0), remap = false)
    private static void veil$resolveToFbo$glBlitFramebuffer(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, int a8, int a9) {
        veilbridge.VeilGlShim.glBlitFramebuffer(a0, a1, a2, a3, a4, a5, a6, a7, a8, a9);
    }
    @Redirect(method = "resolveToAdvancedFbo(Lfoundry/veil/api/client/render/framebuffer/AdvancedFbo;II)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glBlitFramebuffer(IIIIIIIIII)V", require = 0), remap = false)
    private static void veil$resolveToAdvancedFbo$glBlitFramebuffer(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, int a8, int a9) {
        veilbridge.VeilGlShim.glBlitFramebuffer(a0, a1, a2, a3, a4, a5, a6, a7, a8, a9);
    }
    @Redirect(method = "resolveToRenderTarget(Lcom/mojang/blaze3d/pipeline/RenderTarget;II)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glBlitFramebuffer(IIIIIIIIII)V", require = 0), remap = false)
    private static void veil$resolveToRenderTarget$glBlitFramebuffer(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, int a8, int a9) {
        veilbridge.VeilGlShim.glBlitFramebuffer(a0, a1, a2, a3, a4, a5, a6, a7, a8, a9);
    }
}
