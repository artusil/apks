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
 * <p>The census counts each entry and, once per second, prints the caller
 * sample captured by {@link veilbridge.VeilGlShim#census} - so a mod that
 * binds or blits the screen every frame is named in the log by class and
 * method. Method names are read from the VulkanMod 0.5.5-dev+3.1 jar constant
 * pool ({@code bindFramebuffer}, {@code blitFramebuffer}, {@code glBlitFramebuffer},
 * {@code rebindMainTarget}, {@code resetBoundFramebuffer},
 * {@code beginRendering}, {@code framebufferTexture2D}). Every injection is
 * {@code require = 0}: diagnostic only, must never fail a launch.
 */
@Mixin(targets = "net.vulkanmod.gl.VkGlFramebuffer", remap = false)
public abstract class VbVkFramebufferProbe {

    @Inject(method = "bindFramebuffer", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$bindFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.bindFramebuffer");
    }

    @Inject(method = "blitFramebuffer", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$blitFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.blitFramebuffer");
    }

    @Inject(method = "glBlitFramebuffer", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$glBlitFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.glBlitFramebuffer");
    }

    @Inject(method = "rebindMainTarget", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$rebindMainTarget(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.rebindMainTarget");
    }

    @Inject(method = "resetBoundFramebuffer", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$resetBoundFramebuffer(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.resetBoundFramebuffer");
    }

    @Inject(method = "beginRendering", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$beginRendering(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.beginRendering");
    }

    @Inject(method = "framebufferTexture2D", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$framebufferTexture2D(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vkfb.framebufferTexture2D");
    }
}
