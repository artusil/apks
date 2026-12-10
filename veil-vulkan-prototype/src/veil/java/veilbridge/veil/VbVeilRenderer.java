package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bridge the window-resize path.
 *
 * Records the stages of {@code VeilRenderer.resize}, {@code endFrame} and
 * {@code free}, because each of them is a multi-step GL pass and the only useful
 * evidence from a client run is "how far did it get". The 0.4.3 crash sat in the
 * dynamic-buffer reallocation; 0.4.4 confirmed the resize completes. Whatever
 * fails next - first-person/bloom rebuild, post-processing end-frame - will now
 * be bracketed by a named line instead of appearing only as a dll offset.
 *
 * <p>The generated guard layer covers the GL calls themselves; this mixin only
 * reports progress, so a missing log line still means a silent skip rather than
 * a failed launch.
 */
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderer", remap = false)
public abstract class VbVeilRenderer {
    @Inject(method = "resize(II)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$resize$head(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.trace("VeilRenderer.resize " + width + "x" + height);
    }

    @Inject(method = "resize(II)V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$resize$return(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.trace("VeilRenderer.resize done " + width + "x" + height);
    }

    @Inject(method = "endFrame()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$endFrame$head(CallbackInfo ci) {
        veilbridge.VeilGlShim.trace("VeilRenderer.endFrame");
    }

    /**
     * Frames after the resize. Since 0.6.5 the log stops at
     * {@code VeilRenderer.resize done} and then goes straight to the native
     * fault, which says the crash is after the resize returned - so the frame
     * loop is the region to watch. Printing each new frame number (and the
     * {@code beginFrame} marker) makes the log show whether the client rendered
     * any frame at all before dying, and how many.
     */
    @Inject(method = "beginFrame()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$beginFrame$head(CallbackInfo ci) {
        veilbridge.VeilGlShim.frame("beginFrame");
    }

    @Inject(method = "endFrame()V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$endFrame$return(CallbackInfo ci) {
        veilbridge.VeilGlShim.trace("VeilRenderer.endFrame done");
    }

    @Inject(method = "free()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$free$head(CallbackInfo ci) {
        veilbridge.VeilGlShim.trace("VeilRenderer.free");
    }
}
