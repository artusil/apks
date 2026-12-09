package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Veil allocates its dynamic buffers as integer textures through
 * {@code GlStateManager}, which VulkanMod already forwards to {@code VkGlTexture}.
 * VulkanMod's format switch rejects the integer formats Veil asks for, so the
 * upload is degraded to RGBA8 here. The texture exists afterwards, but integer
 * data is not stored correctly.
 */
@Mixin(targets = "foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager$DynamicBuffer", remap = false)
public abstract class VbDynamicBuffer {
    @Redirect(method = "init(II)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_texImage2D(IIIIIIIILjava/nio/IntBuffer;)V"), remap = false)
    private static void veil$init$texImage2D(int target, int level, int internalFormat, int width, int height,
                                             int border, int format, int type, java.nio.IntBuffer pixels) {
        veilbridge.VeilGlShim.glTexImage2DInt(internalFormat, width, height, format, type, pixels);
    }
}
