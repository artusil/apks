package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prints the name of every Veil GL entry point in the resize tail, immediately
 * before it runs.
 *
 * <p>The generated guard layer already records every guarded call - but only the
 * calls it guards, and only where a guard was applied. The last two client logs
 * end one call short of the fault, because {@code crumb} suppresses a repeat of
 * the previous call and the faulting call is usually that repeat.
 *
 * <p>These markers are unconditional: they are not guards, they change nothing
 * about the call, and they fire even for a call that is executed natively. If the
 * JVM dies in native code, the last line printed is the entry point that was
 * about to run.
 *
 * <p>Scope is deliberately the post-resize rebuild - framebuffers, post
 * processing, dynamic buffers - because that is the window the client has died in
 * since 0.6.4. Each marker sits on the Veil class that owns the call, so a missing
 * target is a no-op ({@code require = 0}).
 */
@Mixin(targets = "foundry.veil.api.client.render.framebuffer.FramebufferManager", remap = false)
public abstract class VbVeilGlEntryMarkers {

    @Inject(method = "resizeFramebuffers(II)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$mark$resizeFramebuffers(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.census("veil.resizeFramebuffers");
        veilbridge.VeilGlShim.now("FramebufferManager.resizeFramebuffers " + width + "x" + height);
    }
}
