package veilbridge.veil;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * {@code glBindBufferBase} / {@code glBindBufferRange}, in the only shape the
 * boot layer allows.
 *
 * <p>0.7.8 routed these two through an {@code @Inject} on
 * {@code org.lwjgl.opengl.GL30}, and the first call died with
 * {@code IllegalAccessError: ... CallbackInfo ...} - {@code GL30} is a boot
 * module ({@code MC-BOOTSTRAP/org.lwjgl.opengl@3.3.3+5}) and reads no mod
 * module, so a callback class can never be resolved inside it. What survives in
 * that layer is exactly what VulkanMod's {@code GL15M} does: an {@code @Overwrite}
 * whose body names nothing but {@code java.base}, reaches mod code through
 * {@code Class.forName} plus a reflective {@code Method.invoke}, and wraps any
 * failure instead of falling back to a direct call - the direct call in
 * {@code GL15M}'s {@code catch} is the branch that died with
 * {@code NoClassDefFoundError} in 0.7.7.
 *
 * <p>VulkanMod's {@code GL30M} overwrites only the framebuffer, renderbuffer,
 * blit and mipmap methods, so these two have no competing overwrite to clash
 * with. The bodies below reference {@code String}, {@code Class}, {@code Method}
 * and {@code RuntimeException} only - all {@code java.base} - and the real work
 * happens in {@code veilbridge.VeilGlBufferTargets}, an ordinary mod class.
 */
@Mixin(targets = "org.lwjgl.opengl.GL30", remap = false)
public class VbGlBufferBindingTargets {

    /** {@code glBindBufferBase}: recorded in the bridge's binding table. */
    @Overwrite
    public static void glBindBufferBase(int target, int index, int buffer) {
        veil$hop("bindBase", new Class<?>[]{int.class, int.class, int.class}, target, index, buffer);
    }

    /** {@code glBindBufferRange}: recorded like {@code bindBase}. */
    @Overwrite
    public static void glBindBufferRange(int target, int index, int buffer, long offset, long size) {
        veil$hop("bindRange",
                new Class<?>[]{int.class, int.class, int.class, long.class, long.class},
                target, index, buffer, offset, size);
    }

    /**
     * The reflection-only half. This method is merged into {@code GL30} along
     * with the overwrites, so it runs in the boot layer too and may reference
     * nothing outside {@code java.base} - no bridge classes, no arrays of mod
     * types, not even a helper elsewhere in this package. Every hop goes
     * through the context class loader, which sees all mod classes.
     */
    private static void veil$hop(String methodName, Class<?>[] signature, Object... args) {
        try {
            Method method = Class.forName("veilbridge.VeilGlBufferTargets", true,
                            Thread.currentThread().getContextClassLoader())
                    .getMethod(methodName, signature);
            method.setAccessible(true);
            method.invoke(null, args);
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL30." + methodName + " bridge failed", t);
        }
    }
}
