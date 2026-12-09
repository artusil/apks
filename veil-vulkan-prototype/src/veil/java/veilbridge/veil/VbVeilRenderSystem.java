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
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderSystem", remap = false)
public abstract class VbVeilRenderSystem {
    @Redirect(method = "createTextures(I)I", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL43C;glGenTextures()I"), require = 0, remap = false)
    private static int veil$createTextures$glGenTextures() {
        return veilbridge.VeilGlShim.glGenTexture();
    }
    @Redirect(method = "createTextures(I[I)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL43C;glGenTextures([I)V"), require = 0, remap = false)
    private static void veil$createTextures$glGenTextures_2(int[] a0) {
        veilbridge.VeilGlShim.glGenTextures(a0);
    }
    @Redirect(method = "createTextures(ILjava/nio/IntBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL43C;glGenTextures(Ljava/nio/IntBuffer;)V"), require = 0, remap = false)
    private static void veil$createTextures$glGenTextures_3(java.nio.IntBuffer a0) {
        veilbridge.VeilGlShim.glGenTextures(a0);
    }
}
