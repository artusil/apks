package veilbridge.veil;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The raw entry half of the GL15 buffer family, in the only shape the boot
 * layer allows.
 *
 * <p>0.7.14's test closed the shader family and the game ran to
 * {@code Stopping!} for the first time. The shutdown then died one family
 * earlier than the picture looked: the CI offset probe names {@code +0xdeed}
 * as {@code Java_org_lwjgl_opengl_GL15C_nglDeleteBuffers__IJ} - the buffer
 * delete stub, reached while the client tears its buffers down.
 *
 * <p>The mechanism is the one 0.7.14 found, and the class-file evidence is
 * exact: {@code GL15M}'s constant pool names {@code org.lwjgl.opengl.GL15},
 * not {@code GL15C}. VulkanMod patches the compat class, whose gl forms
 * delegate into {@code GL15C}; anything that calls {@code GL15C} itself - as
 * this client does - lands on the JNI stubs with no capabilities behind them.
 * The gl convenience overloads on both classes funnel into those stubs, so
 * sealing the natives seals the family above them:
 * {@code glBindBuffer} (the one native-direct left in the family) and the
 * eight {@code ngl} twins - {@code nglGenBuffers}, {@code nglDeleteBuffers},
 * {@code nglBufferData}, {@code nglBufferSubData}, {@code nglGetBufferSubData},
 * {@code nglMapBuffer}, {@code nglGetBufferParameteriv},
 * {@code nglGetBufferPointerv} (9 overwrites). {@code glIsBuffer} and
 * {@code glUnmapBuffer}, the other two native directs, are already sealed by
 * {@code VbGl15BufferDataSurface} since 0.7.12.
 *
 * <p>The bodies forward to {@code veilbridge.VeilGlBufferTargets}, whose raw
 * handlers wrap the caller's pointers ({@code memIntBuffer}/{@code memByteBuffer})
 * and terminate in the same stored-copy store every gl call since 0.7.12 has
 * used - {@link net.vulkanmod.gl.VkGlBuffer} for the pixel targets, local
 * copies for the rest. The handlers never call back into {@code GL15C}, so a
 * raw twin cannot recurse into itself through a gl form.
 *
 * <p>The hop helper carries a unique name ({@code veil$hopRaw}): two mixins
 * merging into one target class must not share helper names - 0.7.12's log
 * showed Mixin skipping the second copy of a shared name as an overwrite
 * conflict. Descriptors are copied from LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL15C.java}
 * and pinned by {@code guard_overwrites.py} against the same release's
 * {@code lwjgl-opengl-3.3.3.jar} at build time.
 */
@Mixin(targets = "org.lwjgl.opengl.GL15C", remap = false)
public class VbGl15BufferRawSurface {

    /** {@code glBindBuffer(int target, int buffer)} - the family's native-direct bind. */
    @Overwrite
    public static void glBindBuffer(int target, int buffer) {
        veil$hopRaw("bind", new Class<?>[]{int.class, int.class}, target, buffer);
    }

    /**
     * {@code nglDeleteBuffers(int n, long buffers)} - the shutdown wall of
     * 0.7.14's test at {@code +0xdeed}.
     */
    @Overwrite
    public static void nglDeleteBuffers(int n, long buffers) {
        veil$hopRaw("delete", new Class<?>[]{int.class, long.class}, n, buffers);
    }

    /** {@code nglGenBuffers(int n, long buffers)}. */
    @Overwrite
    public static void nglGenBuffers(int n, long buffers) {
        veil$hopRaw("gen", new Class<?>[]{int.class, long.class}, n, buffers);
    }

    /** {@code nglBufferData(int target, long size, long data, int usage)}. */
    @Overwrite
    public static void nglBufferData(int target, long size, long data, int usage) {
        veil$hopRaw("dataRaw",
                new Class<?>[]{int.class, long.class, long.class, int.class}, target, size, data, usage);
    }

    /** {@code nglBufferSubData(int target, long offset, long size, long data)}. */
    @Overwrite
    public static void nglBufferSubData(int target, long offset, long size, long data) {
        veil$hopRaw("subDataRaw",
                new Class<?>[]{int.class, long.class, long.class, long.class}, target, offset, size, data);
    }

    /** {@code nglGetBufferSubData(int target, long offset, long size, long data)}. */
    @Overwrite
    public static void nglGetBufferSubData(int target, long offset, long size, long data) {
        veil$hopRaw("getSubData",
                new Class<?>[]{int.class, long.class, long.class, long.class}, target, offset, size, data);
    }

    /** {@code nglMapBuffer(int target, int access)} - the window's address. */
    @Overwrite
    public static long nglMapBuffer(int target, int access) {
        return ((Long) veil$hopRaw("mapAddress", new Class<?>[]{int.class, int.class}, target, access)).longValue();
    }

    /** {@code nglGetBufferParameteriv(int target, int pname, long params)}. */
    @Overwrite
    public static void nglGetBufferParameteriv(int target, int pname, long params) {
        veil$hopRaw("bufferParameter", new Class<?>[]{int.class, int.class, long.class}, target, pname, params);
    }

    /** {@code nglGetBufferPointerv(int target, int pname, long params)}. */
    @Overwrite
    public static void nglGetBufferPointerv(int target, int pname, long params) {
        veil$hopRaw("bufferPointer", new Class<?>[]{int.class, int.class, long.class}, target, pname, params);
    }

    /**
     * The reflection-only half. This method is merged into {@code GL15C} along
     * with the overwrites, so it runs in the boot layer too and may reference
     * nothing outside {@code java.base}. Every hop goes through the context
     * class loader, which sees all mod classes.
     */
    private static Object veil$hopRaw(String methodName, Class<?>[] signature, Object... args) {
        try {
            Method method = Class.forName("veilbridge.VeilGlBufferTargets", true,
                            Thread.currentThread().getContextClassLoader())
                    .getMethod(methodName, signature);
            method.setAccessible(true);
            return method.invoke(null, args);
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL15C." + methodName + " raw bridge failed", t);
        }
    }
}
