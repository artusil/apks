package veilbridge.veil;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The instancing divisor of GL33 - the last call of the 0.7.12 mesh-setup
 * family. Part of the same raw-GL sequence that held {@code glCreateShader}
 * (0.7.9 wall) and VAO generation (0.7.11 wall, {@code +0xfbdd}); Flywheel
 * and gcr both use instanced draws. {@code GL33 extends GL32} and delegates
 * to {@code GL33C}, and the native lives here, so this is the class every
 * forward already reaches. The body forwards to
 * {@code veilbridge.VeilGlVertexArrayTargets.invoke}; the hop is the 0.7.9
 * recipe exactly.
 *
 * <p>Descriptors are copied from LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL33C.java}
 * (line 681) and pinned by {@code guard_overwrites.py} against the same
 * release's {@code lwjgl-opengl-3.3.3.jar} at build time.
 */
@Mixin(targets = "org.lwjgl.opengl.GL33C", remap = false)
public class VbGlVertexAttribDivisor {

    private static Method veil$method;

    /** {@code glVertexAttribDivisor(int index, int divisor)}. */
    @Overwrite
    public static void glVertexAttribDivisor(int index, int divisor) {
        veil$hop("glVertexAttribDivisor", new Object[]{index, divisor});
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
            throw new RuntimeException("[veil-gl-bridge] GL33C." + methodName + " bridge failed", t);
        }
    }
}
