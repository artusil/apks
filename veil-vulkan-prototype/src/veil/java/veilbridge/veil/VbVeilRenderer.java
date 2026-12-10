package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bridge the window-resize path.
 *
 * The client log from 0.4.3 dies in {@code GlUtil.vulkanFormat} with
 * {@code Unexpected type: 5125} while reallocating Veil's dynamic buffers.
 * The immediate cause is fixed in {@link VbDynamicBuffer} (both the {@code init}
 * and the {@code resize} uploads are now redirected). This mixin records the
 * resize itself, so the next log says exactly how far it got if anything later
 * in the same pass fails — that path also frees and rebuilds the first-person
 * and bloom framebuffers, which the bridge does not emulate yet.
 */
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderer", remap = false)
public abstract class VbVeilRenderer {
    @Inject(method = "resize(II)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$resize$head(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.trace("VeilRenderer.resize " + width + "x" + height);
    }
}
