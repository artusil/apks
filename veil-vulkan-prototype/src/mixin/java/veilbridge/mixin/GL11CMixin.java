package veilbridge.mixin;

import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import veilbridge.VeilGlShim;

/**
 * Sends direct LWJGL texture calls to VulkanMod's GL emulation. Targets a
 * library class, which the loader must actually expose to the mixin transformer;
 * unverified for LWJGL on this stack. Every entry cancels the original call,
 * because the original would dereference the null OpenGL function table.
 */
@Mixin(value = GL11C.class, remap = false)
public abstract class GL11CMixin {
    @Inject(method = "glGenTextures(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$genTextures(IntBuffer ids, CallbackInfo info) { VeilGlShim.glGenTextures(ids); info.cancel(); }
    @Inject(method = "glGenTextures([I)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$genTexturesArray(int[] ids, CallbackInfo info) { VeilGlShim.glGenTextures(ids); info.cancel(); }
    @Inject(method = "glBindTexture(II)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$bindTexture(int target, int texture, CallbackInfo info) { VeilGlShim.glBindTexture(target, texture); info.cancel(); }
    @Inject(method = "glDeleteTextures(Ljava/nio/IntBuffer;)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$deleteTextures(IntBuffer ids, CallbackInfo info) { VeilGlShim.glDeleteTextures(ids); info.cancel(); }
    @Inject(method = "glDeleteTextures([I)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$deleteTexturesArray(int[] ids, CallbackInfo info) { VeilGlShim.glDeleteTextures(ids); info.cancel(); }
    @Inject(method = "glDeleteTextures(I)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$deleteTexture(int id, CallbackInfo info) { VeilGlShim.glDeleteTextures(id); info.cancel(); }
    @Inject(method = "glTexParameteri(III)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$texParameteri(int target, int pname, int param, CallbackInfo info) { VeilGlShim.glTexParameteri(target, pname, param); info.cancel(); }
    @Inject(method = "glPixelStorei(II)V", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$pixelStorei(int pname, int param, CallbackInfo info) { VeilGlShim.glPixelStorei(pname, param); info.cancel(); }
}
