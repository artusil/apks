package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 2: VulkanMod's framebuffer traffic, counted per second.
 *
 * <p>VulkanMod's own GL compatibility mixins ({@code GL11M}/{@code GL14M}/
 * {@code GL15M}/{@code GL30M}) forward framebuffer work to
 * {@code net.vulkanmod.gl.VkGlFramebuffer}. Every raw-GL post-processing pass a
 * mod runs against the screen - {@code glBindFramebuffer},
 * {@code glBlitFramebuffer}, a rebind of the main target - lands here, with no
 * log line of its own, which is exactly the blind spot the flicker lives in.
 *
 * <p>0.7.17 shipped this probe with non-static handlers and plain method names
 * and died at launch: {@code bindFramebuffer(II)V} is a STATIC method, so the
 * non-static handler was an {@code InvalidInjectionException} and, with the
 * probe sitting in a {@code required: true} config, a fatal one. Both halves
 * of that mistake are fixed here. The method table below is read from the
 * VulkanMod 0.5.5-dev+3.1 class file itself, one exact descriptor per
 * injection so an overload can never drag in a second, differently-shaped
 * target:
 *
 * <pre>
 *   bindFramebuffer(II)V               STATIC   -> static handler
 *   glBlitFramebuffer(IIIIIIIIII)V     STATIC   -> static handler
 *   resetBoundFramebuffer()V           STATIC   -> static handler
 *   framebufferTexture2D(IIIII)V       STATIC   -> static handler
 *   beginRendering()Z                  instance -> instance handler
 *   createAndBind()V                   instance -> instance handler
 * </pre>
 *
 * ({@code beginRendering} also has a STATIC overload
 * {@code (Lnet/vulkanmod/gl/VkGlFramebuffer;)V}; the descriptor pins the
 * instance one.) The probe now lives in {@code veilbridge.probe.mixins.json}
 * with {@code "required": false}, so a mistake in a probe can never again take
 * the client down - the worst case is a missing census line.
 */
@Mixin(targets = "net.vulkanmod.gl.VkGlFramebuffer", remap = false)
public abstract class VbVkFramebufferProbe {

    @Inject(method = "bindFramebuffer(II)V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$bindFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.bindFramebuffer");
    }

    @Inject(method = "glBlitFramebuffer(IIIIIIIIII)V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$glBlitFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.glBlitFramebuffer");
    }

    @Inject(method = "resetBoundFramebuffer()V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$resetBoundFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.resetBoundFramebuffer");
    }

    @Inject(method = "framebufferTexture2D(IIIII)V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$framebufferTexture2D(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.framebufferTexture2D");
    }

    @Inject(method = "beginRendering()Z", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$beginRendering(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.beginRendering");
    }

    @Inject(method = "createAndBind()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$createAndBind(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.createAndBind");
    }
}
