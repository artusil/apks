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
@Mixin(targets = "foundry.veil.impl.client.render.framebuffer.AdvancedFboMutableTextureAttachment", remap = false)
public abstract class VbAdvancedFboMutableTextureAttachment {
    @Redirect(method = "attach(Lfoundry/veil/api/client/render/framebuffer/AdvancedFbo;I)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glFramebufferTexture2D(IIIII)V", require = 0), remap = false)
    private static void veil$attach$glFramebufferTexture2D(int a0, int a1, int a2, int a3, int a4) {
        veilbridge.VeilGlShim.glFramebufferTexture2D(a0, a1, a2, a3, a4);
    }
}
