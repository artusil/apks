package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks {@code PostProcessingManager.resize} and {@code PostProcessingManager.free}
 * - the two calls the resize tail makes on the post-processing stack.
 *
 * <p>Separate from {@link VbVeilGlEntryMarkers} because that one targets the
 * framebuffer manager; this config's entries are resolved by class name, and a
 * single mixin may only name one target. See {@link VbVeilGlEntryMarkers} for why
 * these markers exist.
 */
@Mixin(targets = "foundry.veil.api.client.render.post.PostProcessingManager", remap = false)
public abstract class VbVeilPostMarkers {

    @Inject(method = "resize(II)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$mark$resize(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.now("PostProcessingManager.resize " + width + "x" + height);
    }

    @Inject(method = "resize(II)V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$mark$resizeReturn(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.now("PostProcessingManager.resize done " + width + "x" + height);
    }
}
