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
 * Every {@code glBufferSubData} overload, in the only shape the boot layer
 * allows.
 *
 * <p>VulkanMod's {@code GL15M} does not touch {@code glBufferSubData} at all:
 * no overwrite, no reflective forward. A call from a mod reaches the raw LWJGL
 * body, which talks to a GL that is not there. This class closes all eleven
 * overloads of {@code GL15.glBufferSubData} - the {@code ByteBuffer} form, the
 * five NIO buffer forms and the five primitive array forms - and hands them to
 * {@code veilbridge.VeilGlBufferTargets}, which keeps the bytes of the targets
 * VulkanMod refuses (a uniform buffer is {@code 35390}) and writes the pixel
 * targets through VulkanMod's own map.
 *
 * <p>Like {@code VbGlBufferBindingTargets}, these are {@code @Overwrite}
 * methods with reflection-only bodies: {@code GL15} is loaded by the boot layer
 * ({@code MC-BOOTSTRAP/org.lwjgl.opengl@3.3.3+5}), which reads no mod module,
 * so 0.7.8's {@code @Inject} shape died with {@code IllegalAccessError} on
 * {@code CallbackInfo} before any of this could run. {@code GL15M} overwrites
 * nine other {@code GL15} methods and none of these, so there is no competing
 * overwrite to clash with. The bodies reference {@code String}, {@code Class},
 * {@code Method} and {@code RuntimeException} only - all {@code java.base} -
 * and the real work happens in an ordinary mod class reached through the
 * context class loader.
 */
@Mixin(targets = "org.lwjgl.opengl.GL15", remap = false)
public class VbGl15BufferSubData {

    @Overwrite
    public static void glBufferSubData(int target, long offset, ByteBuffer data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, ByteBuffer.class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, ShortBuffer data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, ShortBuffer.class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, IntBuffer data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, IntBuffer.class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, LongBuffer data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, LongBuffer.class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, FloatBuffer data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, FloatBuffer.class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, DoubleBuffer data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, DoubleBuffer.class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, short[] data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, short[].class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, int[] data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, int[].class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, long[] data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, long[].class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, float[] data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, float[].class}, target, offset, data);
    }

    @Overwrite
    public static void glBufferSubData(int target, long offset, double[] data) {
        veil$hop("subData", new Class<?>[]{int.class, long.class, double[].class}, target, offset, data);
    }

    /**
     * The reflection-only half. This method is merged into {@code GL15} along
     * with the overwrites, so it runs in the boot layer too and may reference
     * nothing outside {@code java.base}. Every hop goes through the context
     * class loader, which sees all mod classes.
     */
    private static void veil$hop(String methodName, Class<?>[] signature, Object... args) {
        try {
            Method method = Class.forName("veilbridge.VeilGlBufferTargets", true,
                            Thread.currentThread().getContextClassLoader())
                    .getMethod(methodName, signature);
            method.setAccessible(true);
            method.invoke(null, args);
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL15." + methodName + " bridge failed", t);
        }
    }
}
