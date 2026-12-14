package veilbridge.veil;

import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import veilbridge.VeilGlBufferTargets;

/**
 * The buffer routing, moved to the one class where it can legally live.
 *
 * <p>0.7.8 injected into {@code org.lwjgl.opengl.GL15} itself and died on the
 * first call:
 *
 * <pre>
 *   java.lang.IllegalAccessError: class org.lwjgl.opengl.GL15 (in module
 *   org.lwjgl.opengl) cannot access class ...CallbackInfo (in module
 *   org.spongepowered.mixin) because module org.lwjgl.opengl does not read
 *   module org.spongepowered.mixin
 * </pre>
 *
 * <p>{@code GL15} arrives through {@code MC-BOOTSTRAP/org.lwjgl.opengl@3.3.3+5}
 * - the boot layer. A boot module reads no mod module, so the callback class can
 * never be resolved inside it, and no amount of mixin priority changes that.
 * VulkanMod works around the same wall by keeping its {@code GL15M} bodies free
 * of anything but {@code java.base}: every buffer call is forwarded with
 * {@code Class.forName("net.vulkanmod.gl.VkGlBuffer")} plus a reflective
 * {@code Method.invoke}, and only the {@code catch} fallback dares a direct
 * {@code invokestatic} - which is exactly the branch that died with
 * {@code NoClassDefFoundError} in 0.7.7 when the reflective call threw first.
 *
 * <p>So the bridge stops fighting over {@code GL15} and takes the calls where
 * VulkanMod already collects them: {@code GL15M} forwards all nine buffer
 * operations to {@code net.vulkanmod.gl.VkGlBuffer}, an ordinary mod class,
 * where mixin callbacks work normally and the classes are all loaded by the
 * transformer loader. Every handler here routes on the target: the two pixel
 * targets VulkanMod emulates are left alone for its own body, and every other
 * target - a uniform buffer is {@code 35390} - is cancelled before
 * {@code checkTarget} can throw and handed to
 * {@link VeilGlBufferTargets}, which keeps the bytes in Java. The
 * {@code catch}-fallback in {@code GL15M} becomes unreachable, because its
 * reflective call can no longer throw.
 *
 * <p>The delete hook is the one non-cancellable handler: both sides own the id
 * space (VulkanMod hands the ids out), so this layer drops its own state and
 * then lets VulkanMod's delete run - that method accepts every id and never
 * consults a target.
 */
@Mixin(targets = "net.vulkanmod.gl.VkGlBuffer", remap = false)
public class VbVkGlBufferTargets {

    /** {@code glBindBuffer}: a local bind replaces VulkanMod's bind. */
    @Inject(method = "glBindBuffer(II)V", at = @At("HEAD"), cancellable = true)
    private static void veil$bridgeBind(int target, int buffer, CallbackInfo ci) {
        if (VeilGlBufferTargets.handles(target)) {
            VeilGlBufferTargets.bind(target, buffer);
            ci.cancel();
        }
    }

    /** {@code glBufferData} with bytes: the source is copied into local storage. */
    @Inject(method = "glBufferData(ILjava/nio/ByteBuffer;I)V", at = @At("HEAD"), cancellable = true)
    private static void veil$bridgeDataBytes(int target, ByteBuffer data, int usage, CallbackInfo ci) {
        if (VeilGlBufferTargets.handles(target)) {
            VeilGlBufferTargets.data(target, data, usage);
            ci.cancel();
        }
    }

    /** {@code glBufferData} with a size: local storage of that size. */
    @Inject(method = "glBufferData(IJI)V", at = @At("HEAD"), cancellable = true)
    private static void veil$bridgeDataSize(int target, long size, int usage, CallbackInfo ci) {
        if (VeilGlBufferTargets.handles(target)) {
            VeilGlBufferTargets.data(target, size, usage);
            ci.cancel();
        }
    }

    /**
     * {@code glMapBuffer}: {@code GL15M} reaches this method reflectively for
     * both of GL15's map forms (its four-argument form looks up the two-argument
     * one), so a single hook covers both.
     */
    @Inject(method = "glMapBuffer(II)Ljava/nio/ByteBuffer;", at = @At("HEAD"), cancellable = true)
    private static void veil$bridgeMap(int target, int access, CallbackInfoReturnable<ByteBuffer> cir) {
        if (VeilGlBufferTargets.handles(target)) {
            cir.setReturnValue(VeilGlBufferTargets.map(target, access));
        }
    }

    /** {@code glUnmapBuffer}: local buffers are never in flight. */
    @Inject(method = "glUnmapBuffer(I)Z", at = @At("HEAD"), cancellable = true)
    private static void veil$bridgeUnmap(int target, CallbackInfoReturnable<Boolean> cir) {
        if (VeilGlBufferTargets.handles(target)) {
            cir.setReturnValue(VeilGlBufferTargets.unmap(target));
        }
    }

    /**
     * {@code glDeleteBuffers}: drop the local half first - the id may be a
     * uniform buffer VulkanMod never tracked - then let VulkanMod's body run.
     */
    @Inject(method = "glDeleteBuffers(I)V", at = @At("HEAD"))
    private static void veil$bridgeDelete(int id, CallbackInfo ci) {
        VeilGlBufferTargets.dropLocal(id);
    }
}
