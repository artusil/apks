package veilbridge.veil;

import java.lang.reflect.Method;
import org.lwjgl.opengl.GLCapabilities;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * {@code GL.getCapabilities}, overwritten to name its callers.
 *
 * <p>Two walls survive in the 0.7.9 log and both are this method in disguise.
 * Java-form raw GL calls ({@code glGetInteger(int)}, {@code glGetProgrami} and
 * friends) reach {@code checkCapabilities} and throw
 * {@code IllegalStateException: No GLCapabilities instance set} - 0.7.9's log
 * shows one at {@code RenderSystem.finishInitialization} with every caller
 * frame trimmed away. NIO-buffer-form raw calls skip the Java check and enter
 * the {@code ngl*} JNI stubs, which dereference the same missing pointer
 * natively: {@code EXCEPTION_ACCESS_VIOLATION [lwjgl_opengl.dll+0xe1b7]}, the
 * same shape that named {@code nglGetProgramiv} at {@code +0xe5f5} in the
 * 0.7.0 hs_err. The stubs cannot be intercepted from Java, so the Java half of
 * the wall at least gets names: this overwrite logs a fresh stack once per
 * call site before rethrowing.
 *
 * <p>Boot-layer rules hold: {@code GLCapabilities} and the shadowed
 * {@code capabilitiesTLS} field live in the same module as {@code GL} itself
 * ({@code MC-BOOTSTRAP/org.lwjgl.opengl}), {@code Thread},
 * {@code ThreadLocal}, {@code StackTraceElement}, {@code StringBuilder} and
 * {@code IllegalStateException} are {@code java.base}, and the only hop out is
 * {@code Class.forName} plus {@code Method.invoke} through the context class
 * loader into {@code veilbridge.VeilGlDiagnostic}. The throw keeps the exact
 * LWJGL message and the {@code org.lwjgl.system.Checks.CHECKS} gate, so every
 * caller sees what it saw before - plus a name in the log.
 *
 * <p>Reference: LWJGL 3.3.3,
 * {@code modules/lwjgl/opengl/src/main/java/org/lwjgl/opengl/GL.java:225-237} -
 * {@code getCapabilities()} is {@code public static}, reads the private static
 * {@code capabilitiesTLS} thread local and delegates the throw to
 * {@code checkCapabilities}.
 */
@Mixin(targets = "org.lwjgl.opengl.GL", remap = false)
public class VbGlNoCapsProbe {

    @Shadow
    @Final
    private static ThreadLocal<GLCapabilities> capabilitiesTLS;

    /**
     * Same contract as the original: the capabilities of the current thread,
     * or {@code IllegalStateException} naming the missing setup - now logged
     * with the caller's stack first.
     */
    @Overwrite
    public static GLCapabilities getCapabilities() {
        GLCapabilities caps = capabilitiesTLS.get();
        if (org.lwjgl.system.Checks.CHECKS && caps == null) {
            veil$hop();
            throw new IllegalStateException(
                    "No GLCapabilities instance set for the current thread. Possible solutions:\n"
                            + "\ta) Call GL.createCapabilities() after making a context current in the current thread.\n"
                            + "\tb) Call GL.setCapabilities() if a GLCapabilities instance already exists for the current context.");
        }
        //noinspection ConstantConditions
        return caps;
    }

    /**
     * The reflection-only half. Merged into {@code GL}, so it may name nothing
     * outside {@code java.base} and its own module's types - the log call goes
     * through the context class loader. Failure here must never replace the
     * {@code IllegalStateException} the caller is waiting for, so everything
     * is swallowed.
     */
    private static void veil$hop() {
        try {
            StringBuilder sb = new StringBuilder();
            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
            for (int i = 0; i < stack.length && i < 24; i++) {
                sb.append("\n    at ").append(stack[i]);
            }
            Method method = Class.forName("veilbridge.VeilGlDiagnostic", true,
                            Thread.currentThread().getContextClassLoader())
                    .getMethod("noCaps", new Class<?>[]{String.class});
            method.invoke(null, new Object[]{sb.toString()});
        } catch (Throwable ignored) {
        }
    }
}
