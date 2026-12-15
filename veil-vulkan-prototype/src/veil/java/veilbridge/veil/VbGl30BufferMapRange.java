package veilbridge.veil;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The ranged buffer map of GL30, in the only shape the boot layer allows.
 *
 * <p>Part of the 0.7.13 upload family: after the 0.7.12 run cleared VAO
 * generation the crash moved to the buffer upload stub
 * ({@code +0xdf5c} = {@code GL15C.nglBufferData}), and {@code glMapBufferRange}
 * is the modern mapping form every upload sequence can reach next. The bodies
 * forward to {@code veilbridge.VeilGlBufferTargets.mapRange/flushMapped} -
 * the same store {@code VbGl15BufferDataSurface} feeds.
 *
 * <p>The hop helper carries a unique name ({@code veil$hopMap}) because this
 * mixin and {@code VbGlVertexArraySurface} merge into the same target class
 * {@code GL30C} - 0.7.12's log showed Mixin skipping a duplicate
 * {@code veil$hop} as an overwrite conflict. Descriptors are copied from
 * LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL30C.java}
 * and pinned by {@code guard_overwrites.py} against the same release's
 * {@code lwjgl-opengl-3.3.3.jar} at build time.
 */
@Mixin(targets = "org.lwjgl.opengl.GL30C", remap = false)
public class VbGl30BufferMapRange {

    /** {@code glMapBufferRange(int target, long offset, long length, int access)}. */
    @Overwrite
    public static ByteBuffer glMapBufferRange(int target, long offset, long length, int access) {
        return (ByteBuffer) veil$hopMap("mapRange",
                new Class<?>[]{int.class, long.class, long.class, int.class}, target, offset, length, access);
    }

    /** {@code glMapBufferRange(int target, long offset, long length, int access, ByteBuffer old_buffer)}. */
    @Overwrite
    public static ByteBuffer glMapBufferRange(int target, long offset, long length, int access, ByteBuffer oldBuffer) {
        return (ByteBuffer) veil$hopMap("mapRange",
                new Class<?>[]{int.class, long.class, long.class, int.class, ByteBuffer.class},
                target, offset, length, access, oldBuffer);
    }

    /** {@code glFlushMappedBufferRange(int target, long offset, long length)}. */
    @Overwrite
    public static void glFlushMappedBufferRange(int target, long offset, long length) {
        veil$hopMap("flushMapped", new Class<?>[]{int.class, long.class, long.class}, target, offset, length);
    }

    /**
     * The reflection-only half. This method is merged into {@code GL30C} along
     * with the overwrites, so it runs in the boot layer too and may reference
     * nothing outside {@code java.base}. Every hop goes through the context
     * class loader, which sees all mod classes.
     */
    private static Object veil$hopMap(String methodName, Class<?>[] signature, Object... args) {
        try {
            Method method = Class.forName("veilbridge.VeilGlBufferTargets", true,
                            Thread.currentThread().getContextClassLoader())
                    .getMethod(methodName, signature);
            method.setAccessible(true);
            return method.invoke(null, args);
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL30C." + methodName + " bridge failed", t);
        }
    }
}
