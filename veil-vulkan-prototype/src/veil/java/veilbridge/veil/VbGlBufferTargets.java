package veilbridge.veil;

import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The buffer entry points VulkanMod overwrites, answered before its body runs.
 *
 * <p>0.7.7 ended on
 *
 * <pre>
 *   NoClassDefFoundError: net/vulkanmod/gl/VkGlBuffer
 *     at org.lwjgl.opengl.GL15.glBindBuffer(GL15.java:1310)
 *     at com.sheridan.gcr.client.model.BufferedBoneMeshModel.checkOrCreateUBO(:249)
 * </pre>
 *
 * <p>and the class is not missing - {@code net.vulkanmod.gl.VkGlBuffer} is in the
 * jar, identical to the pristine 0.5.5 build, and the bridge links against it.
 * VulkanMod's {@code GL15M} replaces {@code GL15.glBindBuffer} with a reflective
 * call into {@code VkGlBuffer}, wrapped in a {@code catch (Throwable)} whose
 * fallback is a direct {@code invokestatic}. {@code VkGlBuffer.checkTarget}
 * accepts only {@code 35051} and {@code 35052} (pixel pack/unpack), so a uniform
 * buffer bind ({@code GL_UNIFORM_BUFFER}, 35390) throws, the fallback runs, and
 * that branch is resolved against the LWJGL layer of the module graph - which
 * never sees mod classes. Hence "class not found" for a present class, thrown
 * from inside a {@code catch}, with a stack that names the caller and not the
 * refused target. {@link veilbridge.VeilGlBufferTargets} has the full reading.
 *
 * <p>The mixin sits on the LWJGL class, not on a caller, for the same reason the
 * guard layer does: the caller that broke is gcr, an unrelated mod, and the next
 * one will be different. Only the entry point is fixed. {@code @Inject} applies
 * after {@code GL15M}'s {@code @Overwrite}, so the injector binds to the original
 * signature and cancels before VulkanMod's body can reach its fallback.
 *
 * <p>Pixel pack/unpack binds are passed through untouched - VulkanMod does
 * emulate those, and {@code VkGlBuffer} is the only place the bound buffer is
 * tracked for {@code glBufferData} through a pointer.
 */
@Mixin(targets = "org.lwjgl.opengl.GL15", priority = 1001, remap = false)
public abstract class VbGlBufferTargets {

    /** The bind that killed 0.7.7, and every other non-pixel target with it. */
    @Inject(method = "glBindBuffer(II)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$bindBuffer(int target, int buffer, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlShim.crumb("GL15.glBindBuffer(" + target + ", " + buffer + ")");
            veilbridge.VeilGlBufferTargets.bind(target, buffer);
            ci.cancel();
        }
    }

    @Inject(method = "glBufferData(ILjava/nio/ByteBuffer;I)V", at = @At("HEAD"),
            cancellable = true, remap = false)
    private static void veil$bufferData(int target, ByteBuffer data, int usage, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlShim.crumb("GL15.glBufferData(" + target + ", "
                    + (data == null ? 0 : data.remaining()) + "b, " + usage + ")");
            veilbridge.VeilGlBufferTargets.data(target, data, usage);
            ci.cancel();
        }
    }

    @Inject(method = "glBufferData(IJI)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$bufferDataSize(int target, long size, int usage, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlShim.crumb("GL15.glBufferData(" + target + ", " + size + "b, " + usage + ")");
            veilbridge.VeilGlBufferTargets.data(target, size, usage);
            ci.cancel();
        }
    }

    @Inject(method = "glBufferSubData(IJLjava/nio/ByteBuffer;)V", at = @At("HEAD"),
            cancellable = true, remap = false)
    private static void veil$bufferSubData(int target, long offset, ByteBuffer data, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlShim.crumb("GL15.glBufferSubData(" + target + ", " + offset + ")");
            veilbridge.VeilGlBufferTargets.subData(target, offset, data);
            ci.cancel();
        }
    }

    @Inject(method = "glMapBuffer(II)Ljava/nio/ByteBuffer;", at = @At("HEAD"),
            cancellable = true, remap = false)
    private static void veil$mapBuffer(int target, int access, CallbackInfoReturnable<ByteBuffer> cir) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            cir.setReturnValue(veilbridge.VeilGlBufferTargets.map(target, access));
        }
    }

    @Inject(method = "glUnmapBuffer(I)Z", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$unmapBuffer(int target, CallbackInfoReturnable<Boolean> cir) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            cir.setReturnValue(veilbridge.VeilGlBufferTargets.unmap(target));
        }
    }

    /** {@code glMapBuffer} with a recycling buffer: VulkanMod has no such form. */
    @Inject(method = "glMapBuffer(IIJLjava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;", at = @At("HEAD"),
            cancellable = true, remap = false)
    private static void veil$mapBufferReuse(int target, int access, long length,
                                            ByteBuffer oldBuffer, CallbackInfoReturnable<ByteBuffer> cir) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            ByteBuffer stored = veilbridge.VeilGlBufferTargets.map(target, access);
            if (stored == null) {
                cir.setReturnValue(null);
            } else if (oldBuffer != null && oldBuffer.capacity() >= length
                    && length <= stored.remaining()) {
                // The caller offered its own storage; hand that back, filled.
                oldBuffer.clear();
                ByteBuffer src = stored.duplicate();
                src.limit(src.position() + (int) length);
                oldBuffer.put(src);
                oldBuffer.flip();
                cir.setReturnValue(oldBuffer);
            } else {
                cir.setReturnValue(stored);
            }
        }
    }

    /**
     * {@code glBufferSubData} with a primitive array, which is how callers write
     * a uniform block without allocating a buffer first.
     */
    @Inject(method = "glBufferSubData(IJ[I)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$bufferSubDataInts(int target, long offset, int[] data, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlBufferTargets.subData(target, offset, data);
            ci.cancel();
        }
    }

    @Inject(method = "glBufferSubData(IJ[F)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void veil$bufferSubDataFloats(int target, long offset, float[] data, CallbackInfo ci) {
        if (veilbridge.VeilGlBufferTargets.handles(target)) {
            veilbridge.VeilGlBufferTargets.subData(target, offset, data);
            ci.cancel();
        }
    }
}
