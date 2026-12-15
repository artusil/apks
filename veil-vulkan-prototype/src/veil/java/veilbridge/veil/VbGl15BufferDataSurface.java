package veilbridge.veil;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.ShortBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The buffer upload surface of GL15, in the only shape the boot layer allows.
 *
 * <p>0.7.12's run cleared the VAO wall and died one call further along the
 * same raw-GL mesh setup: the CI offset probe names {@code +0xdf5c} as
 * {@code Java_org_lwjgl_opengl_GL15C_nglBufferData__IJJI} - the buffer upload
 * stub, reached right after gcr binds its fresh VAO. VulkanMod's {@code GL15M}
 * covers generation and binding but the raw {@code glBufferData} path falls
 * straight through to the JNI stub.
 *
 * <p>This class closes the whole upload family at the class every forward
 * already reaches - the natives live in {@code GL15C} and both {@code GL15}
 * and {@code GL15C} callers end here: {@code glBufferData} x12,
 * {@code glBufferSubData} x11, {@code glMapBuffer} x3, {@code glUnmapBuffer}
 * and {@code glIsBuffer} (28 overwrites). The bodies forward to
 * {@code veilbridge.VeilGlBufferTargets} - the same state layer
 * {@code VbGl15BufferSubData} feeds from {@code GL15}, so uploads, partial
 * writes and maps all land in one store: local copies for every target
 * VulkanMod refuses, VulkanMod's own map for the pixel targets.
 *
 * <p>The hop helper carries a unique name ({@code veil$hopUpload}): two
 * mixins merging into one target class must not share helper names - 0.7.12's
 * log showed Mixin skipping the second copy of {@code veil$hop} as an
 * overwrite conflict. Descriptors are copied from LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL15C.java}
 * and pinned by {@code guard_overwrites.py} against the same release's
 * {@code lwjgl-opengl-3.3.3.jar} at build time.
 */
@Mixin(targets = "org.lwjgl.opengl.GL15C", remap = false)
public class VbGl15BufferDataSurface {

    /** {@code glBufferData(int target, long size, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, long size, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, long.class, int.class}, target, size, usage);
    }

    /** {@code glBufferData(int target, ByteBuffer data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, ByteBuffer data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, ByteBuffer.class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, ShortBuffer data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, ShortBuffer data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, ShortBuffer.class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, IntBuffer data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, IntBuffer data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, IntBuffer.class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, LongBuffer data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, LongBuffer data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, LongBuffer.class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, FloatBuffer data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, FloatBuffer data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, FloatBuffer.class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, DoubleBuffer data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, DoubleBuffer data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, DoubleBuffer.class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, short[] data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, short[] data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, short[].class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, int[] data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, int[] data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, int[].class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, long[] data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, long[] data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, long[].class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, float[] data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, float[] data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, float[].class, int.class}, target, data, usage);
    }

    /** {@code glBufferData(int target, double[] data, int usage)}. */
    @Overwrite
    public static void glBufferData(int target, double[] data, int usage) {
        veil$hopUpload("data", new Class<?>[]{int.class, double[].class, int.class}, target, data, usage);
    }

    /** {@code glBufferSubData(int target, long offset, ByteBuffer data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, ByteBuffer data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, ByteBuffer.class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, ShortBuffer data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, ShortBuffer data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, ShortBuffer.class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, IntBuffer data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, IntBuffer data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, IntBuffer.class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, LongBuffer data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, LongBuffer data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, LongBuffer.class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, FloatBuffer data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, FloatBuffer data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, FloatBuffer.class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, DoubleBuffer data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, DoubleBuffer data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, DoubleBuffer.class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, short[] data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, short[] data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, short[].class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, int[] data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, int[] data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, int[].class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, long[] data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, long[] data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, long[].class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, float[] data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, float[] data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, float[].class}, target, offset, data);
    }

    /** {@code glBufferSubData(int target, long offset, double[] data)}. */
    @Overwrite
    public static void glBufferSubData(int target, long offset, double[] data) {
        veil$hopUpload("subData", new Class<?>[]{int.class, long.class, double[].class}, target, offset, data);
    }

    /** {@code glMapBuffer(int target, int access)}. */
    @Overwrite
    public static ByteBuffer glMapBuffer(int target, int access) {
        return (ByteBuffer) veil$hopUpload("map", new Class<?>[]{int.class, int.class}, target, access);
    }

    /** {@code glMapBuffer(int target, int access, ByteBuffer old_buffer)}. */
    @Overwrite
    public static ByteBuffer glMapBuffer(int target, int access, ByteBuffer oldBuffer) {
        return (ByteBuffer) veil$hopUpload("map",
                new Class<?>[]{int.class, int.class, ByteBuffer.class}, target, access, oldBuffer);
    }

    /** {@code glMapBuffer(int target, int access, long length, ByteBuffer old_buffer)}. */
    @Overwrite
    public static ByteBuffer glMapBuffer(int target, int access, long length, ByteBuffer oldBuffer) {
        return (ByteBuffer) veil$hopUpload("map",
                new Class<?>[]{int.class, int.class, long.class, ByteBuffer.class}, target, access, length, oldBuffer);
    }

    /** {@code glUnmapBuffer(int target)}. */
    @Overwrite
    public static boolean glUnmapBuffer(int target) {
        return ((Boolean) veil$hopUpload("unmap", new Class<?>[]{int.class}, target)).booleanValue();
    }

    /** {@code glIsBuffer(int buffer)}. */
    @Overwrite
    public static boolean glIsBuffer(int buffer) {
        return ((Boolean) veil$hopUpload("isBuffer", new Class<?>[]{int.class}, buffer)).booleanValue();
    }

    /**
     * The reflection-only half. This method is merged into {@code GL15C} along
     * with the overwrites, so it runs in the boot layer too and may reference
     * nothing outside {@code java.base}. Every hop goes through the context
     * class loader, which sees all mod classes.
     */
    private static Object veil$hopUpload(String methodName, Class<?>[] signature, Object... args) {
        try {
            Method method = Class.forName("veilbridge.VeilGlBufferTargets", true,
                            Thread.currentThread().getContextClassLoader())
                    .getMethod(methodName, signature);
            method.setAccessible(true);
            return method.invoke(null, args);
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL15C." + methodName + " bridge failed", t);
        }
    }
}
