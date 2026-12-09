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
@Mixin(targets = "foundry.veil.api.quasar.particle.RenderStyle", remap = false)
public abstract class VbRenderStyle {
    @Redirect(method = "render(Ljava/util/List;Lnet/minecraft/client/Camera;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(IJI)V"), require = 0, remap = false)
    private static void veil$render$glBufferData(int a0, long a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
}
