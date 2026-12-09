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
@Mixin(targets = "foundry.veil.api.client.util.TextureDownloader", remap = false)
public abstract class VbTextureDownloader {
    @Redirect(method = "save(Ljava/lang/String;Ljava/nio/file/Path;IZ)Ljava/util/concurrent/CompletableFuture;", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$save$glBindTexture(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
}
