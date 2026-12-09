package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Generated from the embedded Veil/Sable jars: sends this class's direct LWJGL
 * OpenGL calls to VulkanMod's GL emulation. Calls without a real VulkanMod
 * counterpart are left untouched and still hit the null OpenGL function table.
 * Never verified in a client.
 */
@Mixin(targets = "foundry.veil.impl.client.render.light.VoxelShadowGrid", remap = false)
public abstract class VbVoxelShadowGrid {
    @Redirect(method = "close()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glDeleteBuffers(I)V", require = 0), remap = false)
    private static void veil$close$glDeleteBuffers(int a0) {
        veilbridge.VeilGlShim.glDeleteBuffer(a0);
    }
    @Redirect(method = "close()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glDeleteTextures(I)V", require = 0), remap = false)
    private static void veil$close$glDeleteTextures(int a0) {
        veilbridge.VeilGlShim.glDeleteTextures(a0);
    }
    @Redirect(method = "uploadBuffer(Ljava/nio/ByteBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glPixelStorei(II)V", require = 0), remap = false)
    private static void veil$uploadBuffer$glPixelStorei(int a0, int a1) {
        veilbridge.VeilGlShim.glPixelStorei(a0, a1);
    }
    @Redirect(method = "uploadBuffer(Ljava/nio/ByteBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$uploadBuffer$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
    @Redirect(method = "uploadBuffer(Ljava/nio/ByteBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(ILjava/nio/ByteBuffer;I)V", require = 0), remap = false)
    private static void veil$uploadBuffer$glBufferData(int a0, java.nio.ByteBuffer a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
    @Redirect(method = "uploadBuffer(Ljava/nio/ByteBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$uploadBuffer$glBindTexture(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
    @Redirect(method = "ensureTexture()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glGenTextures()I", require = 0), remap = false)
    private static int veil$ensureTexture$glGenTextures() {
        return veilbridge.VeilGlShim.glGenTexture();
    }
    @Redirect(method = "ensureTexture()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindTexture(II)V", require = 0), remap = false)
    private static void veil$ensureTexture$glBindTexture(int a0, int a1) {
        veilbridge.VeilGlShim.glBindTexture(a0, a1);
    }
    @Redirect(method = "ensureTexture()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glTexParameteri(III)V", require = 0), remap = false)
    private static void veil$ensureTexture$glTexParameteri(int a0, int a1, int a2) {
        veilbridge.VeilGlShim.glTexParameteri(a0, a1, a2);
    }
    @Redirect(method = "ensureTexture()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glGenBuffers()I", require = 0), remap = false)
    private static int veil$ensureTexture$glGenBuffers() {
        return veilbridge.VeilGlShim.glGenBuffer();
    }
    @Redirect(method = "ensureTexture()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$ensureTexture$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
    @Redirect(method = "ensureTexture()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(IJI)V", require = 0), remap = false)
    private static void veil$ensureTexture$glBufferData(int a0, long a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
}
