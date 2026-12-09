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
@Mixin(targets = "foundry.veil.api.client.render.vertex.VertexArray", remap = false)
public abstract class VbVertexArray {
    @Redirect(method = "upload(ILjava/nio/ByteBuffer;Lfoundry/veil/api/client/render/vertex/VertexArray$DrawUsage;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$upload$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
    @Redirect(method = "upload(ILjava/nio/ByteBuffer;Lfoundry/veil/api/client/render/vertex/VertexArray$DrawUsage;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(ILjava/nio/ByteBuffer;I)V", require = 0), remap = false)
    private static void veil$upload$glBufferData(int a0, java.nio.ByteBuffer a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
    @Redirect(method = "free()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glDeleteBuffers([I)V", require = 0), remap = false)
    private static void veil$free$glDeleteBuffers(int[] a0) {
        veilbridge.VeilGlShim.glDeleteBuffers(a0);
    }
}
