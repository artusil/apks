package veilbridge.mixin;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL12C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import veilbridge.VeilGlShim;

/** Byte-buffer upload path only; other pixel types are left on the null table. */
@Mixin(value = GL12C.class, remap = false)
public abstract class GL12CMixin {
    @Inject(method = "glTexImage2D(IIIIIIIILjava/nio/ByteBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$texImage2D(int target, int level, int internalFormat, int width, int height,
                                              int border, int format, int type, ByteBuffer pixels, CallbackInfo info) {
        VeilGlShim.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        info.cancel();
    }
}
