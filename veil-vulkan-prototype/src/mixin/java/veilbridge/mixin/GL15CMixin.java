package veilbridge.mixin;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL15C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import veilbridge.VeilGlShim;

/** Buffer generation, binding, data upload and mapping. */
@Mixin(value = GL15C.class, remap = false)
public abstract class GL15CMixin {
    @Inject(method = "glGenBuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$genBuffers(IntBuffer ids, CallbackInfo info) { VeilGlShim.glGenBuffers(ids); info.cancel(); }
    @Inject(method = "glBindBuffer(II)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$bindBuffer(int target, int buffer, CallbackInfo info) { VeilGlShim.glBindBuffer(target, buffer); info.cancel(); }
    @Inject(method = "glBufferData(ILjava/nio/ByteBuffer;I)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$bufferData(int target, ByteBuffer data, int usage, CallbackInfo info) { VeilGlShim.glBufferData(target, data, usage); info.cancel(); }
    @Inject(method = "glBufferData(IJI)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$bufferDataSize(int target, long size, int usage, CallbackInfo info) { VeilGlShim.glBufferData(target, size, usage); info.cancel(); }
    @Inject(method = "glMapBuffer(II)Ljava/nio/ByteBuffer;", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$mapBuffer(int target, int access, CallbackInfoReturnable<ByteBuffer> info) {
        info.setReturnValue(VeilGlShim.glMapBuffer(target, access));
    }
    @Inject(method = "glDeleteBuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$deleteBuffers(IntBuffer ids, CallbackInfo info) { VeilGlShim.glDeleteBuffers(ids); info.cancel(); }
}
