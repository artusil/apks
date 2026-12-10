package veilbridge.lwjgl;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Capability-agnostic mirror of VulkanMod's own {@code GL11M}.
 *
 * <p>VulkanMod does not have a GL emulation layer that every caller goes
 * through. It rewrites four specific classes with Mixin - {@code GL11M} on
 * {@code org.lwjgl.opengl.GL11}, {@code GL14M} on {@code GL14}, {@code GL15M}
 * on {@code GL15}, {@code GL30M} on {@code GL30} - and those classes are the
 * ones vanilla Minecraft calls. Veil is written against the newer
 * capability-agnostic aliases ({@code GL11C}, {@code GL12C}, {@code GL30C}, ...),
 * which are separate classes with the same methods. Nothing rewrites them, so
 * every one of those calls falls through to LWJGL's native entry point, finds
 * a null function pointer on a Vulkan window and faults in
 * {@code lwjgl_opengl.dll} with {@code EXCEPTION_ACCESS_VIOLATION} - with no
 * Java stack frame, because the JVM dies inside native code.
 *
 * <p>That is the whole class of crash this file removes: instead of the Java
 * method {@code GL11C.glGenTextures} running its {@code native} body, it runs
 * the emulated body, which for the entry points VulkanMod implements is the
 * same code vanilla executes. This is strictly better than redirecting call
 * sites one by one - it covers every caller at once and it cannot miss an
 * overload.
 *
 * <h2>Why this is safe to apply to LWJGL's own classes</h2>
 *
 * <p>LWJGL modules are ordinary named modules, not Java platform classes, so
 * Mixin's module-layer check passes; VulkanMod already proves it by applying
 * {@code GL11M} to {@code GL11}. The one thing to avoid is a double
 * application: mixing our body into {@code GL11C} while VulkanMod's body is in
 * {@code GL11} is two independent classes, each with one overwrite, so no
 * conflict exists. The bodies are copied from {@code GL11M} at build time and
 * a guard fails the build if they ever disagree.
 *
 * <p>Generated from VulkanMod's mixins by
 * {@code veil-vulkan-prototype/tools/gen_lwjgl_mirrors.py}; do not edit by
 * hand. Methods present here but not in VulkanMod cannot exist - the generator
 * only mirrors methods that VulkanMod actually overwrites.
 */
@Mixin(targets = "org.lwjgl.opengl.GL11C", remap = false)
public abstract class VbGl11C {
    // Bodies are injected by the generator below this marker; each one is a
    // copy of the corresponding VulkanMod GL11M method with @Overwrite.
}
