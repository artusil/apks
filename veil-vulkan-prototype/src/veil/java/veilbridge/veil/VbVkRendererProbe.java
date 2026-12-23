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
 * {@code submitFrame}, every {@code recreateSwapChain} and every
 * {@code resizeDisplay} of VulkanMod's {@code Renderer}, and the census line
 * printed once per second by {@link veilbridge.VeilGlShim#census} names the
 * loop directly: a swapchain recreate per frame, or a resizeDisplay per
 * frame, shows up as a count equal to the frame count.
 *
 * <p>Method names are read from the VulkanMod 0.5.5-dev+3.1 jar constant pool
 * and from the run-3 crash stack
 * ({@code Renderer.beginFrame(Renderer.java:207)},
 * {@code Renderer.recreateSwapChain(Renderer.java:530)}). Every injection is
 * {@code require = 0}: this is a pure diagnostic layer and a renamed method
 * must degrade to silence, never to a failed launch.
 */
@Mixin(targets = "net.vulkanmod.vulkan.Renderer", remap = false)
public abstract class VbVkRendererProbe {

    @Inject(method = "beginFrame", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$beginFrame(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.beginFrame");
    }

    @Inject(method = "endFrame", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$endFrame(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.endFrame");
    }

    @Inject(method = "submitFrame", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$submitFrame(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.submitFrame");
    }

    @Inject(method = "recreateSwapChain", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$recreateSwapChain(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.recreateSwapChain");
    }

    @Inject(method = "resizeDisplay", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$resizeDisplay(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.resizeDisplay");
    }
}
