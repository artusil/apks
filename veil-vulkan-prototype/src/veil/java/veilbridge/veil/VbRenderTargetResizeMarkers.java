package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Brackets the vanilla {@code RenderTarget.resize}, the step that runs right
 * after Veil's own resize listener.
 *
 * <p>Veil's resize path is short and fully traced as of 0.6.8:
 * {@code GameRenderer.resize} {@code TAIL} -> {@code VeilRenderSystem.resize}
 * -> {@code VeilRenderer.resize}, which is a pure delegate to
 * {@code FramebufferManager.resizeFramebuffers} plus the two
 * {@code ...FirstPersonRenderer.free()} / {@code VeilBloomRenderer.free()} calls.
 * The 0.6.8 log shows every one of those steps and then dies in
 * {@code lwjgl_opengl.dll+0xe5f5} with the same instruction pointer offset as
 * 0.6.4 through 0.6.7.
 *
 * <p>So the fault is not inside Veil's resize body: it is in the vanilla work
 * that follows it, which allocates the new main target, re-creates its
 * attachments and blits the old contents. None of those steps prints anything,
 * because they are vanilla and VulkanMod, not the bridge - and the bridge only
 * ever logged the call sites it itself owns.
 *
 * <p>These markers are the missing link: a HEAD and a RETURN line on the vanilla
 * method, each with the Java caller, so the log either ends inside the method
 * (and the next build can bracket it further) or shows it returned and names
 * what ran next.
 */
@Mixin(targets = "com.mojang.blaze3d.pipeline.RenderTarget", remap = false)
public abstract class VbRenderTargetResizeMarkers {

    @Inject(method = "resize(II)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$mark$resize$head(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.caller("RenderTarget.resize head " + width + "x" + height);
    }

    @Inject(method = "resize(II)V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$mark$resize$return(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.now("RenderTarget.resize returned " + width + "x" + height);
    }

    @Inject(method = "createBuffers(IIZ)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$mark$createBuffers(int width, int height, boolean clear, CallbackInfo ci) {
        veilbridge.VeilGlShim.census("rt.createBuffers");
        veilbridge.VeilGlShim.caller("RenderTarget.createBuffers " + width + "x" + height);
    }

    @Inject(method = "createBuffers(IIZ)V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$mark$createBuffersReturn(int width, int height, boolean clear, CallbackInfo ci) {
        veilbridge.VeilGlShim.now("RenderTarget.createBuffers returned");
    }
}
