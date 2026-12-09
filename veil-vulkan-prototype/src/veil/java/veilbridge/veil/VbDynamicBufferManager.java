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
@Mixin(targets = "foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager", remap = false)
public abstract class VbDynamicBufferManager {
    @Redirect(method = "<init>(II)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL12C;glGenTextures(Ljava/nio/IntBuffer;)V", require = 0), remap = false)
    private static void veil$_init_$glGenTextures(java.nio.IntBuffer a0) {
        veilbridge.VeilGlShim.glGenTextures(a0);
    }
    @Redirect(method = "free()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL12C;glDeleteTextures(Ljava/nio/IntBuffer;)V", require = 0), remap = false)
    private static void veil$free$glDeleteTextures(java.nio.IntBuffer a0) {
        veilbridge.VeilGlShim.glDeleteTextures(a0);
    }
}
