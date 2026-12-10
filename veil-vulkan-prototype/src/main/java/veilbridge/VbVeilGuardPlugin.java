package veilbridge;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Decides when a guard over one of Veil's own mixins may be applied.
 *
 * <p>Veil does not only call OpenGL from its own classes - its mixins copy GL
 * code into vanilla classes (`RenderTarget.clear`, `VertexBuffer.draw`,
 * `ShaderInstance.updateLocations`, ...). Mixin refuses a mixin on a mixin, so
 * {@code veilbridge.guard} cannot reach those 73 calls from the Veil side. The
 * guards in {@code foundry.veil.guard} sit on the same <em>vanilla</em> class
 * instead, where by then the copied handler exists.
 *
 * <p>Being on the same target is also the problem: the guard and the Veil mixin
 * apply to that target at the same time, and Mixin does not re-read the target
 * between them. Injecting the guard while the target is still vanilla would
 * either find no injection point at all or - worse, given {@code require = 0} -
 * silently do nothing. So the guard has to be injected in the window after its
 * Veil mixin was merged, and that window is observable: `MixinApplicatorStandard`
 * merges a mixin's methods first and prepares its injectors afterwards, so during
 * `IMixinInfo.preApply` of the Veil mixin the copied handler is already in the
 * target class.
 *
 * <p>Hence this sequence, which needs no assumption about whether priority runs
 * before or after Mixin's own application:
 *
 * <ol>
 *   <li>the guard is ordered just after the Veil mixin it protects (same target,
 *       priority read from the Veil mixin at configuration time);</li>
 *   <li>its {@code preApply} backfills from {@link VbVeilGuards#OWNER}, writing the
 *       handlers into the target class node directly;</li>
 *   <li>{@link #shouldApplyMixin} then refuses the guard, so Mixin's own pass
 *       cannot apply it a second time, to a target that may no longer match, or at
 *       a moment when the Veil handler is not there yet.</li>
 * </ol>
 *
 * <p>If the ordering assumption is ever wrong, the effect is a degraded guard, not
 * a broken launch: every guard handler degrades to a logged no-op and the call
 * stays as harmless as it was before this layer existed.
 */
public final class VbVeilGuardPlugin implements IMixinConfigPlugin {

    private static final String OWN_PACKAGE = "foundry.veil.guard.";

    /** Guards backfilled into their target and therefore refused by Mixin. */
    private static final Set<String> BACKFILLED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    @Override
    public void onLoad(String mixinPackage) {
    }

    /**
     * The guard has to be merged after the Veil mixin it protects, and Mixin sorts
     * every mixin on a target by this value. Reading the Veil mixin's own priority
     * keeps the two adjacent without assuming what Mixin's default is.
     */
    @Override
    public int getPriority() {
        int priority = Integer.MIN_VALUE + 1;
        for (String mixin : VbVeilGuards.OWNER.values()) {
            priority = Math.max(priority, priorityOf(mixin) + 1);
        }
        return priority == Integer.MIN_VALUE + 1 ? 0 : priority;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    /**
     * Priority of a Veil mixin, read from its {@code @Mixin} annotation without
     * loading the class - Veil's mixins reference targets that are not on this
     * class loader, so resolving the class would be a side effect nobody asked for.
     *
     * @return the declared priority, or 0 when the annotation cannot be read
     */
    static int priorityOf(String mixinClass) {
        try {
            Class<?> type = Class.forName(mixinClass, false,
                    VbVeilGuardPlugin.class.getClassLoader());
            org.spongepowered.asm.mixin.Mixin annotation =
                    type.getAnnotation(org.spongepowered.asm.mixin.Mixin.class);
            return annotation == null ? 0 : annotation.priority();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /** The Veil mixin a guard class protects, or null when it is not ours. */
    private static String ownerOf(String mixinClassName) {
        if (!mixinClassName.startsWith(OWN_PACKAGE)) {
            return null;
        }
        String simple = mixinClassName.substring(OWN_PACKAGE.length());
        return VbVeilGuards.OWNER.get(simple);
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // A guard that was already written into the target must not be applied
        // again by Mixin: at this point the target may have moved past the exact
        // shape the guard was generated for.
        if (BACKFILLED.contains(mixinClassName)) {
            return false;
        }
        return ownerOf(mixinClassName) != null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    /**
     * Runs for the Veil mixin first (higher order, lower priority number) and for
     * its guard afterwards. For the guard, the Veil handler is already merged, so
     * this is the moment the generated redirects can find their injection points.
     */
    @Override
    public void preApply(String targetClassName, ClassNode targetClass,
                         String mixinClassName, IMixinInfo mixinInfo) {
        if (!mixinClassName.startsWith(OWN_PACKAGE)) {
            return;
        }
        try {
            int applied = VbVeilGuardInjector.inject(targetClassName, targetClass, mixinClassName);
            if (applied > 0) {
                BACKFILLED.add(mixinClassName);
            }
            System.out.println("[veil_gl_bridge] guard " + (applied > 0 ? "applied" : "matched nothing")
                    + ": " + mixinClassName + " -> " + targetClassName
                    + " (" + applied + " call site(s))");
        } catch (Throwable error) {
            System.out.println("[veil_gl_bridge] guard skipped: " + mixinClassName
                    + " -> " + targetClassName + ": " + error);
        }
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass,
                          String mixinClassName, IMixinInfo mixinInfo) {
    }
}
