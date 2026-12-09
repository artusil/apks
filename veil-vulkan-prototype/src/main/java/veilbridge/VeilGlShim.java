package veilbridge;

import java.nio.IntBuffer;
import java.util.Objects;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlProgram;
import net.vulkanmod.gl.VkGlTexture;

/**
 * Target of the Veil GL redirect transformer: keeps LWJGL OpenGL method names and
 * descriptors but executes them on VulkanMod's shared GL emulation, so Veil and
 * vanilla use one texture/framebuffer/buffer/program registry. Only entry points
 * documented in docs-port/veil-vulkan-gl-bridge-plan.md are covered; every other
 * call is deliberately left untouched by the transformer rather than faked.
 * Not registered, never executed, and it cannot make Veil render on its own.
 */
public final class VeilGlShim {
    private VeilGlShim() {}

    // ---- textures: org.lwjgl.opengl.GL11C / GL12C -------------------------
    public static void glGenTextures(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, VkGlTexture.genTextureId());
    }
    public static int glGenTexture() { return VkGlTexture.genTextureId(); }
    public static int glGenFramebuffer() { return VkGlFramebuffer.genFramebufferId(); }
    public static int glGenBuffer() { return VkGlBuffer.glGenBuffers(); }
    public static void glGenTextures(int[] ids) { Objects.requireNonNull(ids); for (int i = 0; i < ids.length; i++) ids[i] = VkGlTexture.genTextureId(); }
    public static void glBindTexture(int target, int texture) {
        requireTexture2D(target, "glBindTexture");
        VkGlTexture.bindTexture(texture);
    }
    public static void glDeleteTextures(IntBuffer ids) { VkGlTexture.glDeleteTextures(ids); }
    public static void glDeleteTextures(int[] ids) { Objects.requireNonNull(ids); for (int id : ids) VkGlTexture.glDeleteTextures(id); }
    public static void glDeleteTextures(int id) { VkGlTexture.glDeleteTextures(id); }
    public static void glActiveTexture(int texture) { VkGlTexture.activeTexture(texture); }
    public static void glPixelStorei(int pname, int param) { VkGlTexture.pixelStoreI(pname, param); }
    public static void glTexParameteri(int target, int pname, int param) {
        requireTexture2D(target, "glTexParameteri");
        VkGlTexture.texParameteri(target, pname, param);
    }
    /** Same descriptor as LWJGL's byte-buffer overload; layout is validated on allocation. */
    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height,
                                    int border, int format, int type, java.nio.ByteBuffer pixels) {
        requireTexture2D(target, "glTexImage2D");
        VkGlTexture.texImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
    }

    // ---- framebuffers: GL30C --------------------------------------------
    public static void glGenFramebuffers(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, VkGlFramebuffer.genFramebufferId());
    }
    public static void glBindFramebuffer(int target, int framebuffer) {
        VkGlFramebuffer.bindFramebuffer(target, framebuffer);
    }
    public static void glFramebufferTexture2D(int target, int attachment, int textureTarget,
                                              int texture, int level) {
        VkGlFramebuffer.framebufferTexture2D(target, attachment, textureTarget, texture, level);
    }
    public static int glCheckFramebufferStatus(int target) {
        return VkGlFramebuffer.glCheckFramebufferStatus(target);
    }
    public static void glDeleteFramebuffer(int id) { VkGlFramebuffer.deleteFramebuffer(id); }
    public static void glDeleteFramebuffers(int[] ids) { Objects.requireNonNull(ids); for (int id : ids) VkGlFramebuffer.deleteFramebuffer(id); }
    public static void glDeleteFramebuffers(IntBuffer ids) {
        for (int i = ids.position(); i < ids.limit(); i++) VkGlFramebuffer.deleteFramebuffer(ids.get(i));
    }

    // ---- buffers: GL15C --------------------------------------------------
    public static void glGenBuffers(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, VkGlBuffer.glGenBuffers());
    }
    public static void glBindBuffer(int target, int buffer) { VkGlBuffer.glBindBuffer(target, buffer); }
    public static void glBufferData(int target, java.nio.ByteBuffer data, int usage) {
        VkGlBuffer.glBufferData(target, data, usage);
    }
    public static java.nio.ByteBuffer glMapBuffer(int target, int access) {
        return VkGlBuffer.glMapBuffer(target, access);
    }
    public static void glDeleteBuffers(IntBuffer ids) { VkGlBuffer.glDeleteBuffers(ids); }
    public static void glDeleteBuffer(int id) { VkGlBuffer.glDeleteBuffers(id); }
    public static void glDeleteBuffers(int[] ids) { Objects.requireNonNull(ids); for (int id : ids) VkGlBuffer.glDeleteBuffers(id); }
    public static void glBufferData(int target, long size, int usage) { VkGlBuffer.glBufferData(target, size, usage); }

    // ---- renderbuffers: VulkanMod emulates them next to framebuffers ------
    public static int glGenRenderbuffer() { return net.vulkanmod.gl.VkGlRenderbuffer.genId(); }
    public static void glBindRenderbuffer(int target, int renderbuffer) {
        net.vulkanmod.gl.VkGlRenderbuffer.bindRenderbuffer(target, renderbuffer);
    }
    public static void glRenderbufferStorage(int target, int internalFormat, int width, int height) {
        net.vulkanmod.gl.VkGlRenderbuffer.renderbufferStorage(target, internalFormat, width, height);
    }
    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbufferTarget, int renderbuffer) {
        VkGlFramebuffer.framebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer);
    }
    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1,
                                        int dstX0, int dstY0, int dstX1, int dstY1,
                                        int mask, int filter) {
        VkGlFramebuffer.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }
    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height,
                                       int format, int type, java.nio.ByteBuffer pixels) {
        requireTexture2D(target, "glTexSubImage2D");
        VkGlTexture.texSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
    }
    public static void glActiveTextureUnit(int texture) { VkGlTexture.activeTexture(texture); }

    // ---- programs: GL20C / GL30C ----------------------------------------
    public static int glCreateProgram() { return VkGlProgram.genProgramId(); }
    public static void glUseProgram(int program) { VkGlProgram.glUseProgram(program); }

    /** Fails instead of pretending that a family without emulation exists. */
    public static RuntimeException unsupported(String entry, String family) {
        return new UnsupportedOperationException("VulkanMod has no GL emulation for " + family
            + " (" + entry + "); bridging it requires the layer 2 work");
    }

    private static void requireTexture2D(int target, String entry) {
        // 0x0DE1 is GL_TEXTURE_2D; the constant is inlined so this class does not
        // link against lwjgl-opengl, which is absent on a Vulkan window anyway.
        if (target != 0x0DE1) throw unsupported(entry, "target " + target);
    }
}
