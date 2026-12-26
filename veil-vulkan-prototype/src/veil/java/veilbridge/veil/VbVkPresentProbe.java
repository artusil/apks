package veilbridge.veil;

import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 5: VulkanMod's PRESENT path, the layer run 4 pointed to.
 *
 * <p>Run 4 (0.7.18) proved the frame cycle itself is healthy: beginFrame,
 * endFrame, submitFrame and one Minecraft.runTick fire exactly 60 times per
 * second while the user still sees the stuck, pulsing loading screen. Nothing
 * instrumented does any per-frame work, so the actor lives in the path between
 * "game draws a frame" and "swapchain image hits the screen". Run 4 also showed
 * VulkanMod compiled its menu UI pipelines and the blit_screen shader, and the
 * user confirmed the screen looks exactly as it did in 0.7.13..0.7.15.
 *
 * <p>This probe counts the show path per second and samples the identities
 * that decide WHAT reaches the screen:
 *
 * <ul>
 *   <li>{@code beginRenderPass} - how many Vulkan passes run per frame, and
 *       which {@code boundFramebuffer}/{@code boundRenderPass}/{@code mainPass}
 *       objects they run against (public fields of Renderer, read via
 *       reflection so a renamed field degrades to silence, never a crash);</li>
 *   <li>{@code endRenderPass} - pass bracketing;</li>
 *   <li>{@code beginFrame} head - static swapchain state: {@code imageIndex},
 *       {@code currentFrame}, {@code skipRendering}, {@code swapChainUpdate}.
 *       An imageIndex alternating between two values while the screen is stuck
 *       names an index/content desync; {@code skipRendering=true} names a
 *       renderer that presents without drawing;</li>
 *   <li>{@code submitFrame} tail - the imageIndex actually presented.</li>
 * </ul>
 *
 * <p>Every injection carries its exact descriptor and {@code require = 0},
 * and the probe lives in {@code veilbridge.probe.mixins.json} with
 * {@code "required": false} (0.7.17 lesson): pure diagnostics.
 */
@Mixin(targets = "net.vulkanmod.vulkan.Renderer", remap = false)
public abstract class VbVkPresentProbe {

    @Inject(method = "beginFrame()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$beginFrameVals(CallbackInfo ci) {
        String h = "net.vulkanmod.vulkan.Renderer";
        veilbridge.VeilGlShim.censusValue("imageIndex", veilbridge.VeilGlShim.readField(h, "imageIndex", null));
        veilbridge.VeilGlShim.censusValue("currentFrame", veilbridge.VeilGlShim.readField(h, "currentFrame", null));
        veilbridge.VeilGlShim.censusValue("skipRendering", veilbridge.VeilGlShim.readField(h, "skipRendering", null));
        veilbridge.VeilGlShim.censusValue("swapChainUpdate", veilbridge.VeilGlShim.readField(h, "swapChainUpdate", null));
        veilbridge.VeilGlShim.censusValue("swapChain", veilbridge.VeilGlShim.readField(h, "swapChain", null));
    }

    @Inject(method = "beginRenderPass(Lorg/lwjgl/system/MemoryStack;)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$beginRenderPass(MemoryStack stack, CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.beginRenderPass");
        String h = "net.vulkanmod.vulkan.Renderer";
        veilbridge.VeilGlShim.censusValue("pass.boundFramebuffer", veilbridge.VeilGlShim.readField(h, "boundFramebuffer", this));
        veilbridge.VeilGlShim.censusValue("pass.boundRenderPass", veilbridge.VeilGlShim.readField(h, "boundRenderPass", this));
        veilbridge.VeilGlShim.censusValue("pass.mainPass", veilbridge.VeilGlShim.readField(h, "mainPass", this));
    }

    @Inject(method = "endRenderPass()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$endRenderPass(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.endRenderPass");
    }

    @Inject(method = "submitFrame()V", at = @At("TAIL"), require = 0, remap = false)
    private void veil$flicker$submitFrameTail(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.submitFrameTail");
        veilbridge.VeilGlShim.censusValue("present.imageIndex",
                veilbridge.VeilGlShim.readField("net.vulkanmod.vulkan.Renderer", "imageIndex", null));
    }
}
