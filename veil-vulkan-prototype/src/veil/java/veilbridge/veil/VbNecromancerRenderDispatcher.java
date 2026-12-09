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
@Mixin(targets = "foundry.veil.impl.client.necromancer.render.NecromancerRenderDispatcher", remap = false)
public abstract class VbNecromancerRenderDispatcher {
    @Redirect(method = "delete()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glDeleteBuffers(Ljava/nio/IntBuffer;)V"), require = 0, remap = false)
    private static void veil$delete$glDeleteBuffers(java.nio.IntBuffer a0) {
        veilbridge.VeilGlShim.glDeleteBuffers(a0);
    }
    @Redirect(method = "updateBlockSize(II)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V"), require = 0, remap = false)
    private static void veil$updateBlockSize$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
    @Redirect(method = "updateBlockSize(II)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(IJI)V"), require = 0, remap = false)
    private static void veil$updateBlockSize$glBufferData(int a0, long a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
}
