package veilbridge.veil;

import java.nio.IntBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The stencil format VulkanMod refuses, answered before VulkanMod sees it.
 *
 * <p>0.7.5 got all the way through {@code Minecraft.<init>}, the shader compile
 * and the resize chain, then died on the first ponder-driven UI target:
 *
 * <pre>
 *   java.lang.IllegalStateException: Unexpected format: 36013
 *     net.vulkanmod.gl.GlUtil.vulkanFormat(GlUtil.java:94)
 *     net.vulkanmod.gl.VkGlTexture.updateParams(VkGlTexture.java:298)
 *     net.vulkanmod.gl.VkGlTexture.texImage2D(VkGlTexture.java:98)
 *     com.mojang.blaze3d.platform.GlStateManager._texImage2D(GlStateManager.java:2759)
 *     com.mojang.blaze3d.pipeline.RenderTarget.createBuffers(RenderTarget.java:110)
 *     com.mojang.blaze3d.pipeline.RenderTarget.enableStencil(RenderTarget.java:284)
 *     net.createmod.catnip.platform.NeoForgeClientHooksHelper.enableStencilBuffer
 *     net.createmod.catnip.gui.UIRenderHelper$CustomRenderTarget.create
 * </pre>
 *
 * <p>{@code 36013} is {@code GL_DEPTH32F_STENCIL8}. {@code GlUtil.vulkanFormat}
 * has a lookup table per argument and {@code 36013} appears in none of them, so
 * it throws instead of returning a default - unwinding the vanilla path, and the
 * crash handler then hits a second, native fault in {@code lwjgl_opengl.dll}
 * while resizing. Nothing in the bridge could catch this: VulkanMod rewrites
 * {@code GL11.glTexImage2D} itself, so the guard layer has no call site to sit
 * on, and the caller is vanilla {@code RenderTarget}, not a Veil class the
 * transformer visits.
 *
 * <p>VulkanMod's own {@code GlStateManager._texImage2D} is an {@code @Overwrite},
 * which means a {@code @Redirect} on its body targets a method that will not
 * exist after the host applies. Injecting on the vanilla method by name and
 * cancelling before VulkanMod's body runs works in either order: the injector
 * binds to the signature, and the signature survives the overwrite.
 *
 * <p>Depth-stencil attachments are answered as {@code GL_DEPTH_COMPONENT} /
 * {@code GL_FLOAT}, a pair VulkanMod maps to the swapchain's default depth
 * format. The target stays complete, the render pass keeps the depth attachment
 * it expects, and only the stencil is lost - which this backend never had.
 */
@Mixin(targets = "com.mojang.blaze3d.platform.GlStateManager", remap = false)
public abstract class VbGlStateManagerTexImage2D {

    @Inject(method = "_texImage2D(IIIIIIIILjava/nio/IntBuffer;)V", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private static void veil$texImage2DDepth(int target, int level, int internalFormat,
                                             int width, int height, int border, int format,
                                             int type, IntBuffer pixels, CallbackInfo ci) {
        if (veilbridge.VeilGlShim.substituteUnmappableTexImage("GlStateManager._texImage2D",
                target, level, internalFormat, width, height, border, format, type)) {
            ci.cancel();
        }
    }
}
