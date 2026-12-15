package veilbridge.veil;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The vertex-array-object surface of GL30, in the only shape the boot layer
 * allows.
 *
 * <p>0.7.11's run died natively at {@code lwjgl_opengl.dll+0xfbdd}; the offset
 * probe names it {@code Java_org_lwjgl_opengl_GL30C_nglGenVertexArrays__IJ}.
 * VulkanMod's GL layer stops at GL11M/GL14M/GL15M/GL30M and covers framebuffer
 * and buffer families only - vertex-array objects are nowhere in it - so raw
 * {@code GL30C.glGenVertexArrays} reaches the JNI stub with no capabilities
 * behind it and dies like every wall before. {@code GL30 extends GL20} and
 * delegates to {@code GL30C}, so overwriting the GL30C entry points covers
 * callers on both aliases. Every body forwards to
 * {@code veilbridge.VeilGlVertexArrayTargets.invoke} - synthetic VAO names,
 * bound-array tracking, and per-array configuration records. The hop is the
 * 0.7.9 recipe exactly: {@code java.base}, this module's own types, and
 * {@code Class.forName} plus {@code Method.invoke} through the context class
 * loader, cached in a static field; failures wrap in {@code RuntimeException}
 * and never fall back to a direct call.
 *
 * <p>Descriptors are copied from LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL30C.java}
 * and pinned by {@code guard_overwrites.py} against the same release's
 * {@code lwjgl-opengl-3.3.3.jar} at build time.
 */
@Mixin(targets = "org.lwjgl.opengl.GL30C", remap = false)
public class VbGlVertexArraySurface {

    private static Method veil$method;

    /** {@code glGenVertexArrays()}. */
    @Overwrite
    public static int glGenVertexArrays() {
        return ((Integer) veil$hop("glGenVertexArrays")).intValue();
    }

    /** {@code glGenVertexArrays(IntBuffer arrays)}. */
    @Overwrite
    public static void glGenVertexArrays(IntBuffer arrays) {
        veil$hop("glGenVertexArrays", new Object[]{arrays});
    }

    /** {@code glGenVertexArrays(int[] arrays)}. */
    @Overwrite
    public static void glGenVertexArrays(int[] arrays) {
        veil$hop("glGenVertexArrays", new Object[]{arrays});
    }

    /** {@code glDeleteVertexArrays(int array)}. */
    @Overwrite
    public static void glDeleteVertexArrays(int array) {
        veil$hop("glDeleteVertexArrays", new Object[]{array});
    }

    /** {@code glDeleteVertexArrays(IntBuffer arrays)}. */
    @Overwrite
    public static void glDeleteVertexArrays(IntBuffer arrays) {
        veil$hop("glDeleteVertexArrays", new Object[]{arrays});
    }

    /** {@code glDeleteVertexArrays(int[] arrays)}. */
    @Overwrite
    public static void glDeleteVertexArrays(int[] arrays) {
        veil$hop("glDeleteVertexArrays", new Object[]{arrays});
    }

    /** {@code glBindVertexArray(int array)}. */
    @Overwrite
    public static void glBindVertexArray(int array) {
        veil$hop("glBindVertexArray", new Object[]{array});
    }

    /** {@code glIsVertexArray(int array)}. */
    @Overwrite
    public static boolean glIsVertexArray(int array) {
        return ((Boolean) veil$hop("glIsVertexArray", new Object[]{array})).booleanValue();
    }

    /** {@code glVertexAttribIPointer(int, int, int, int, ByteBuffer)}. */
    @Overwrite
    public static void glVertexAttribIPointer(int index, int size, int type, int stride, ByteBuffer pointer) {
        veil$hop("glVertexAttribIPointer", new Object[]{index, size, type, stride, pointer});
    }

    /** {@code glVertexAttribIPointer(int, int, int, int, long)}. */
    @Overwrite
    public static void glVertexAttribIPointer(int index, int size, int type, int stride, long pointer) {
        veil$hop("glVertexAttribIPointer", new Object[]{index, size, type, stride, Long.valueOf(pointer)});
    }

    /** {@code glVertexAttribIPointer(int, int, int, int, ShortBuffer)}. */
    @Overwrite
    public static void glVertexAttribIPointer(int index, int size, int type, int stride, ShortBuffer pointer) {
        veil$hop("glVertexAttribIPointer", new Object[]{index, size, type, stride, pointer});
    }

    /** {@code glVertexAttribIPointer(int, int, int, int, IntBuffer)}. */
    @Overwrite
    public static void glVertexAttribIPointer(int index, int size, int type, int stride, IntBuffer pointer) {
        veil$hop("glVertexAttribIPointer", new Object[]{index, size, type, stride, pointer});
    }

    private static Object veil$hop(String methodName, Object... args) {
        try {
            if (veil$method == null) {
                veil$method = Class.forName("veilbridge.VeilGlVertexArrayTargets", true,
                                Thread.currentThread().getContextClassLoader())
                        .getMethod("invoke", new Class<?>[]{String.class, Object[].class});
            }
            return veil$method.invoke(null, new Object[]{methodName, args});
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL30C." + methodName + " bridge failed", t);
        }
    }
}
