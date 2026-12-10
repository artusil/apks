package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What runs between {@code VeilRenderer.resize} and the first frame, with the
 * names of the steps it takes.
 *
 * <p>0.6.6, 0.6.7 and 0.6.8 all end the same way: {@code VeilRenderer.resize done
 * 925x530}, then {@code EXCEPTION_ACCESS_VIOLATION} in {@code lwjgl_opengl.dll}
 * at {@code +0xe5f5} - the same offset in every run - with no further line. The
 * rest of the resize tail is Veil's own rebuild: the framebuffer manager, the
 * post-processing stack, the dynamic buffers. None of them can print a line
 * unless something asks them to, and the guard layer's own crumb suppresses
 * repeats, which is exactly what the faulting call usually is.
 *
 * <p>So the rebuild is driven from here through {@link veilbridge.VeilGlShim},
 * which prints each step before it calls it and never calls {@code toString()} on
 * a Veil object: a marker must not be the thing that throws.
 */
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderer", remap = false)
public abstract class VbVeilResizeTail {

    @Inject(method = "resize(II)V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$resize$tail(int width, int height, CallbackInfo ci) {
        veilbridge.VeilGlShim.resizeTail(width, height);
    }
}
