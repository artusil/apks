package veilbridge.veil;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The attribute-pointer surface of GL20, in the only shape the boot layer
 * allows.
 *
 * <p>Part of the 0.7.12 mesh-setup family: after the 0.7.11 run cleared
 * {@code glCreateShader} (the program layer) it died one call further along
 * the same setup, at the VAO generation stub {@code +0xfbdd}. Attribute
 * pointers are the calls that follow VAO generation in every raw-GL mesh
 * loader. {@code GL20 extends GL15} and delegates to {@code GL20C}, and the
 * natives live here, so this is the class every forward already reaches.
 * Every body forwards to
 * {@code veilbridge.VeilGlVertexArrayTargets.invoke} - per-slot pointer state
 * records on the bound VAO. The hop is the 0.7.9 recipe exactly.
 *
 * <p>Descriptors are copied from LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL20C.java}
 * and pinned by {@code guard_overwrites.py} against the same release's
 * {@code lwjgl-opengl-3.3.3.jar} at build time.
 *
 * <p>The hop helper and its cached field carry unique names
 * ({@code veil$hopAttr}/{@code veil$methodAttr}) because this mixin and
 * {@code VbGl20ProgramSurface} merge into the same target class GL20C -
 * 0.7.12's log showed Mixin skipping the second copy of {@code veil$hop} as
 * an overwrite conflict and silently routing attribute calls into the
 * program layer.
 */
@Mixin(targets = "org.lwjgl.opengl.GL20C", remap = false)
public class VbGlVertexAttribSurface {

    private static Method veil$methodAttr;

    /** {@code glEnableVertexAttribArray(int index)}. */
    @Overwrite
    public static void glEnableVertexAttribArray(int index) {
        veil$hopAttr("glEnableVertexAttribArray", new Object[]{index});
    }

    /** {@code glDisableVertexAttribArray(int index)}. */
    @Overwrite
    public static void glDisableVertexAttribArray(int index) {
        veil$hopAttr("glDisableVertexAttribArray", new Object[]{index});
    }

    /** {@code glVertexAttribPointer(int, int, int, boolean, int, ByteBuffer)}. */
    @Overwrite
    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, ByteBuffer pointer) {
        veil$hopAttr("glVertexAttribPointer", new Object[]{index, size, type, normalized, stride, pointer});
    }

    /** {@code glVertexAttribPointer(int, int, int, boolean, int, long)}. */
    @Overwrite
    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long pointer) {
        veil$hopAttr("glVertexAttribPointer", new Object[]{index, size, type, normalized, stride, Long.valueOf(pointer)});
    }

    /** {@code glVertexAttribPointer(int, int, int, boolean, int, ShortBuffer)}. */
    @Overwrite
    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, ShortBuffer pointer) {
        veil$hopAttr("glVertexAttribPointer", new Object[]{index, size, type, normalized, stride, pointer});
    }

    /** {@code glVertexAttribPointer(int, int, int, boolean, int, IntBuffer)}. */
    @Overwrite
    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, IntBuffer pointer) {
        veil$hopAttr("glVertexAttribPointer", new Object[]{index, size, type, normalized, stride, pointer});
    }

    /** {@code glVertexAttribPointer(int, int, int, boolean, int, FloatBuffer)}. */
    @Overwrite
    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, FloatBuffer pointer) {
        veil$hopAttr("glVertexAttribPointer", new Object[]{index, size, type, normalized, stride, pointer});
    }

    private static Object veil$hopAttr(String methodName, Object... args) {
        try {
            if (veil$methodAttr == null) {
                veil$methodAttr = Class.forName("veilbridge.VeilGlVertexArrayTargets", true,
                                Thread.currentThread().getContextClassLoader())
                        .getMethod("invoke", new Class<?>[]{String.class, Object[].class});
            }
            return veil$methodAttr.invoke(null, new Object[]{methodName, args});
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL20C." + methodName + " bridge failed", t);
        }
    }
}
