package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 1: VulkanMod's frame lifecycle, counted per second.
 *
 * <p>The screen flickers with a constant brightness pulse while the window
 * keeps showing the loading screen (user report 2026-12-23; not present
 * before the bridge). The existing log cannot show a per-frame actor, because
 * the breadcrumb log suppresses consecutive repeats - a loop that repeats
 * exactly prints once and then stays silent. This probe counts every
 * {@code beginFrame} (one per rendered frame), every {@code endFrame}, every
 * {@code submitFrame} and every {@code recreateSwapChain} of VulkanMod's
 * {@code Renderer}, and the census line printed once per second by
 * {@link veilbridge.VeilGlShim#census} names the loop directly: a swapchain
 * recreate per frame shows up as a count equal to the frame count.
 *
 * <p>Every target below is an INSTANCE method in the VulkanMod 0.5.5-dev+3.1
 * class file (verified against the jar after 0.7.17 died on a static/instance
 * mismatch in the sibling probe), and every injection carries its exact
 * descriptor so no overload can be dragged in. {@code resizeDisplay} was
 * dropped: {@code Renderer} has no such method - the 0.7.17 plan assumed one
 * from a constant-pool string. The probe lives in
 * {@code veilbridge.probe.mixins.json} with {@code "required": false}: pure
 * diagnostics, a missing line must never become a failed launch.
 */
@Mixin(targets = "net.vulkanmod.vulkan.Renderer", remap = false)
public abstract class VbVkRendererProbe {

    @Inject(method = "beginFrame()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$beginFrame(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.beginFrame");
    }

    @Inject(method = "endFrame()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$endFrame(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.endFrame");
    }

    @Inject(method = "submitFrame()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$submitFrame(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.submitFrame");
    }

    @Inject(method = "recreateSwapChain()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$recreateSwapChain(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.recreateSwapChain");
    }
}
