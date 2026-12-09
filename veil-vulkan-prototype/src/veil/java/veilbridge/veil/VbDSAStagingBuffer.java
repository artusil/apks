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
@Mixin(targets = "dev.ryanhcode.sable.sublevel.render.staging.DSAStagingBuffer", remap = false)
public abstract class VbDSAStagingBuffer {
    @Redirect(method = "free()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL45C;glDeleteBuffers(I)V", require = 0), remap = false)
    private static void veil$free$glDeleteBuffers(int a0) {
        veilbridge.VeilGlShim.glDeleteBuffer(a0);
    }
}
