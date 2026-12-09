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
@Mixin(targets = "foundry.veil.api.client.render.framebuffer.AdvancedFboTextureAttachment", remap = false)
public abstract class VbAdvancedFboTextureAttachment {
    @Redirect(method = "setFilter(ZZ)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glTexParameteri(III)V"), require = 0, remap = false)
    private static void veil$setFilter$glTexParameteri(int a0, int a1, int a2) {
        veilbridge.VeilGlShim.glTexParameteri(a0, a1, a2);
    }
    @Redirect(method = "attach(Lfoundry/veil/api/client/render/framebuffer/AdvancedFbo;I)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glFramebufferTexture2D(IIIII)V"), require = 0, remap = false)
    private static void veil$attach$glFramebufferTexture2D(int a0, int a1, int a2, int a3, int a4) {
        veilbridge.VeilGlShim.glFramebufferTexture2D(a0, a1, a2, a3, a4);
    }
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glTexParameteri(III)V"), require = 0, remap = false)
    private static void veil$create$glTexParameteri(int a0, int a1, int a2) {
        veilbridge.VeilGlShim.glTexParameteri(a0, a1, a2);
    }
    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glTexImage2D(IIIIIIIILjava/nio/ByteBuffer;)V"), require = 0, remap = false)
    private static void veil$create$glTexImage2D(int a0, int a1, int a2, int a3, int a4, int a5, int a6, int a7, java.nio.ByteBuffer a8) {
        veilbridge.VeilGlShim.glTexImage2D(a0, a1, a2, a3, a4, a5, a6, a7, a8);
    }
}
