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
@Mixin(targets = "foundry.veil.mixin.pipeline.client.PipelineVertexBufferMixin", remap = false)
public abstract class VbPipelineVertexBufferMixin {
    @Redirect(method = "_veil$drawIndirect(JII)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V"), remap = false)
    private static void veil$_veil_drawIndirect$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
}
