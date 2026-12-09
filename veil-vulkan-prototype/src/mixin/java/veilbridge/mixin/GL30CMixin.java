package veilbridge.mixin;

import java.nio.IntBuffer;
import org.lwjgl.opengl.GL30C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import veilbridge.VeilGlShim;

/** Framebuffer objects and program binding on VulkanMod's shared registry. */
@Mixin(value = GL30C.class, remap = false)
public abstract class GL30CMixin {
    @Inject(method = "glGenFramebuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$genFramebuffers(IntBuffer ids, CallbackInfo info) { VeilGlShim.glGenFramebuffers(ids); info.cancel(); }
    @Inject(method = "glBindFramebuffer(II)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$bindFramebuffer(int target, int framebuffer, CallbackInfo info) { VeilGlShim.glBindFramebuffer(target, framebuffer); info.cancel(); }
    @Inject(method = "glFramebufferTexture2D(IIIII)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$framebufferTexture2D(int target, int attachment, int textureTarget, int texture,
                                                        int level, CallbackInfo info) {
        VeilGlShim.glFramebufferTexture2D(target, attachment, textureTarget, texture, level);
        info.cancel();
    }
    @Inject(method = "glCheckFramebufferStatus(I)I", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$checkFramebufferStatus(int target, CallbackInfoReturnable<Integer> info) {
        info.setReturnValue(VeilGlShim.glCheckFramebufferStatus(target));
    }
    @Inject(method = "glDeleteFramebuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$deleteFramebuffers(IntBuffer ids, CallbackInfo info) { VeilGlShim.glDeleteFramebuffers(ids); info.cancel(); }
    @Inject(method = "glUseProgram(I)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$useProgram(int program, CallbackInfo info) { VeilGlShim.glUseProgram(program); info.cancel(); }
}
