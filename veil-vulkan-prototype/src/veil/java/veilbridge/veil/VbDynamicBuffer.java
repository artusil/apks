package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Veil 4.3.2 allocates its five dynamic buffers (albedo, normal, light-uv,
 * light-colour, debug) as integer textures and reallocates them on every window
 * resize. Both uploads go through {@code GlStateManager._texImage2D} with type
 * {@code GL_UNSIGNED_INT} (5125):
 *
 * <pre>
 *   init(int,int)   - once, from DynamicBufferManager's constructor
 *   resize(int,int) - on every VeilRenderer.resize, i.e. every window resize
 * </pre>
 *
 * VulkanMod's {@code GlUtil.vulkanFormat} has no mapping for 5125 and throws
 * {@code IllegalStateException("Unexpected type: 5125")}, which used to kill the
 * client during startup. 0.4.3 covered {@code init} only, so the first resize
 * still crashed; both methods are redirected here.
 *
 * The replacement keeps the texture allocated as RGBA8 so Veil's framebuffers
 * stay complete. The stored values are therefore not integer texels: anything
 * that samples these buffers as integers still needs a real Vulkan path, which
 * is the layer 2 work described in docs-port/veil-vulkan-gl-bridge-plan.md.
 */
@Mixin(targets = "foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager$DynamicBuffer", remap = false)
public abstract class VbDynamicBuffer {
    @Redirect(method = "init(II)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_texImage2D(IIIIIIIILjava/nio/IntBuffer;)V"), remap = false)
    private static void veil$init$texImage2D(int target, int level, int internalFormat, int width, int height,
                                             int border, int format, int type, java.nio.IntBuffer pixels) {
        veilbridge.VeilGlShim.glTexImage2DInt("init", internalFormat, width, height, format, type, pixels);
    }

    @Redirect(method = "resize(II)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;_texImage2D(IIIIIIIILjava/nio/IntBuffer;)V"), remap = false)
    private static void veil$resize$texImage2D(int target, int level, int internalFormat, int width, int height,
                                               int border, int format, int type, java.nio.IntBuffer pixels) {
        veilbridge.VeilGlShim.glTexImage2DInt("resize", internalFormat, width, height, format, type, pixels);
    }
}
