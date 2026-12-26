package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 6: DrawUtil, VulkanMod's copy-main-target-to-screen.
 *
 * <p>VulkanMod renders the frame into its main target and then copies it into
 * the swapchain image; the copy entry point is {@code DrawUtil.blitToScreen},
 * which picks {@code fastBlit} or {@code defaultBlit} (the blit_screen
 * pipeline, compiled at 20:10:16 in run 4). If the menu draws fine but the
 * screen keeps showing the stale loading frame, either this copy never runs
 * or it copies the wrong image - counting it per second splits exactly that
 * fork:
 *
 * <ul>
 *   <li>{@code vk.blitToScreen=60} and a blit variant at 60 - copy runs; the
 *       problem is upstream (content) or downstream (present);</li>
 *   <li>{@code vk.blitToScreen=0} in steady state - the wall is named: the
 *       screen copy is skipped, the swapchain gets no new content, and the
 *       driver shows stale/undefined image contents - the pulsing.</li>
 * </ul>
 *
 * <p>All three targets are STATIC methods in the VulkanMod 0.5.5-dev+3.1 class
 * file (verified against the jar), so the handlers are static (0.7.17 lesson).
 */
@Mixin(targets = "net.vulkanmod.vulkan.util.DrawUtil", remap = false)
public abstract class VbDrawUtilProbe {

    @Inject(method = "blitToScreen()V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$blitToScreen(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.blitToScreen");
    }

    @Inject(method = "fastBlit()V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$fastBlit(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.fastBlit");
    }

    @Inject(method = "defaultBlit()V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$flicker$defaultBlit(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.defaultBlit");
    }
}
