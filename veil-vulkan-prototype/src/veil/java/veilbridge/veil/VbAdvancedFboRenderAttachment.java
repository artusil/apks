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
@Mixin(targets = "foundry.veil.api.client.render.framebuffer.AdvancedFboRenderAttachment", remap = false)
public abstract class VbAdvancedFboRenderAttachment {
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30;glRenderbufferStorage(IIII)V"), require = 0, remap = false)
    private static void veil$create$glRenderbufferStorage(int a0, int a1, int a2, int a3) {
        veilbridge.VeilGlShim.glRenderbufferStorage(a0, a1, a2, a3);
    }
    @Redirect(method = "attach(Lfoundry/veil/api/client/render/framebuffer/AdvancedFbo;I)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30;glFramebufferRenderbuffer(IIII)V"), require = 0, remap = false)
    private static void veil$attach$glFramebufferRenderbuffer(int a0, int a1, int a2, int a3) {
        veilbridge.VeilGlShim.glFramebufferRenderbuffer(a0, a1, a2, a3);
    }
    @Redirect(method = "getId()I", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30;glGenRenderbuffers()I"), require = 0, remap = false)
    private static int veil$getId$glGenRenderbuffers() {
        return veilbridge.VeilGlShim.glGenRenderbuffer();
    }
    @Redirect(method = "lambda$unbindAttachment$1()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30;glBindRenderbuffer(II)V"), require = 0, remap = false)
    private static void veil$lambda_unbindAttachment_1$glBindRenderbuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindRenderbuffer(a0, a1);
    }
    @Redirect(method = "lambda$bindAttachment$0()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30;glBindRenderbuffer(II)V"), require = 0, remap = false)
    private static void veil$lambda_bindAttachment_0$glBindRenderbuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindRenderbuffer(a0, a1);
    }
}
