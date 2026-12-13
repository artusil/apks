package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code glBindBufferBase}, the indexed bind a uniform block uses.
 *
 * <p>Separate from {@link VbGlBufferTargets} only because the entry point lives
 * on a different LWJGL class: Mixin resolves {@code targets} to one class and
 * every injector must be declared on it, so {@code GL30.glBindBufferBase} cannot
 * ride along with the {@code GL15} bind. VulkanMod has no method for it at all -
 * {@code GL30M} overwrites framebuffer and renderbuffer entry points and stops
 * there - so the call reaches a native body that dereferences a null function
 * table. Answering it here records the binding and keeps the data local, which is
 * what {@link veilbridge.VeilGlBufferTargets} already does for the plain bind.
 */
@Mixin(targets = "org.lwjgl.opengl.GL30", priority = 1001, remap = false)
public abstract class VbGlBufferBindingTargets {

    @Inject(method = "glBindBufferBase(III)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$bindBufferBase(int target, int index, int buffer, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlShim.crumb("GL30.glBindBufferBase(" + target + ", " + index + ", "
                    + buffer + ")");
            veilbridge.VeilGlBufferTargets.bindBase(target, index, buffer);
            ci.cancel();
        }
    }

    @Inject(method = "glBindBufferRange(IIIJJ)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$bindBufferRange(int target, int index, int buffer, long offset, long size,
                                             CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlShim.crumb("GL30.glBindBufferRange(" + target + ", " + index + ", "
                    + buffer + ", " + offset + ", " + size + ")");
            veilbridge.VeilGlBufferTargets.bindBase(target, index, buffer);
            ci.cancel();
        }
    }
}
