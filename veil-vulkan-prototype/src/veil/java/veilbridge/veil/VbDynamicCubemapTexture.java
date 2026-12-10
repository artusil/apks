package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Veil uploads cube-map faces (sky, reflection and other {@code DynamicCubemapTexture}
 * users) through {@code GlStateManager._texSubImage2D}, which the GL redirect
 * transformer never sees — it only rewrites direct {@code org.lwjgl.opengl} calls.
 * VulkanMod also has no cube-map target in its 2D path, so this route keeps the
 * target intact instead of asserting {@code GL_TEXTURE_2D}.
 *
 * The pixel format is {@code GL_UNSIGNED_BYTE} with the image's own format, which
 * VulkanMod can map, so a real upload happens rather than a degraded allocation.
 * Never confirmed in a client: the 0.4.3 log stops before cube maps are used.
 */
@Mixin(targets = "foundry.veil.api.client.render.texture.DynamicCubemapTexture", remap = false)
public abstract class VbDynamicCubemapTexture {
    @Redirect(method = "upload(Lcom/mojang/blaze3d/platform/NativeImage;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_texSubImage2D(IIIIIIIILjava/nio/ByteBuffer;)V"), remap = false)
    private static void veil$uploadAll$texSubImage2D(int target, int level, int xOffset, int yOffset,
                                                     int width, int height, int format, int type,
                                                     java.nio.ByteBuffer pixels) {
        veilbridge.VeilGlShim.glTexSubImage2DAny(target, level, xOffset, yOffset, width, height, format, type, pixels);
    }

    @Redirect(method = "upload(ILcom/mojang/blaze3d/platform/NativeImage;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_texSubImage2D(IIIIIIIILjava/nio/ByteBuffer;)V"), remap = false)
    private static void veil$uploadFace$texSubImage2D(int target, int level, int xOffset, int yOffset,
                                                      int width, int height, int format, int type,
                                                      java.nio.ByteBuffer pixels) {
        veilbridge.VeilGlShim.glTexSubImage2DAny(target, level, xOffset, yOffset, width, height, format, type, pixels);
    }
}
