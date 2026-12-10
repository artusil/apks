package veilbridge;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Applies the guards over Veil's own mixins only when the Veil side is present.
 *
 * <p>Veil does not only call OpenGL from its own classes - its mixins copy GL
 * code into vanilla classes (`RenderTarget.clear`, `VertexBuffer.draw`,
 * `ShaderInstance.updateLocations`, ...). Mixin refuses a mixin on a mixin, so
 * {@code veilbridge.guard} cannot reach those 73 calls from the Veil side. The
 * guards in {@code foundry.veil.guard} sit on the same <em>vanilla</em> class
 * instead, where by then the copied handler exists.
 *
 * <p>Two things make that work without duplicating Mixin's own machinery:
 *
 * <ol>
 *   <li>the generated guard declares {@code priority = <Veil mixin priority> + 1}
 *       on its {@code @Mixin}, which is what puts the guard's {@code INJECT_PREPARE}
 *       after Veil's under {@code MixinInfo.compareTo} (ascending). Ordering alone
 *       was never the missing piece, though: 0.7.1 printed the guard's own 27
 *       handlers <em>and</em> {@code handler$znj000$veil$updateLocations} in the same
 *       {@code postApply} line, so the handler was there and the selector still did
 *       not pick it. See {@link VeilGlRedirectTransformer#rewriteMerged} for the
 *       rule that blocked it - {@code TargetSelectors.findRootTargets} discards
 *       every {@code @MixinMerged} candidate when the selector may match more than
 *       one method, and a regex selector always may.</li>
 *   <li>this plugin keeps a guard out of targets whose Veil mixin was disabled by
 *       Veil's own config plugin - the sodium/vanilla split, iris, and three
 *       performance conflicts - where there is nothing to protect and every
 *       handler would be a no-op against a class that never had the call.</li>
 * </ol>
 *
 * <p>Every handler degrades to a logged skip rather than a throw, so a guard that
 * lands on a target shape it did not expect is harmless.
 */
public final class VbVeilGuardPlugin implements IMixinConfigPlugin {

    private static final String OWN_PACKAGE = "foundry.veil.guard.";

    /**
     * Guards whose Veil mixin is absent or disabled: they are refused, because a
     * mixin that injects nothing is only log noise, and on the sodium-only classes
     * the target may not exist at all. Empty today; kept as the seam a future
     * target list needs, and as the place the 0.6.x log will show a refusal.
     */
    private static final Set<String> REFUSED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !REFUSED.contains(mixinClassName) && ownsGuard(mixinClassName);
    }

    private static boolean ownsGuard(String mixinClassName) {
        return mixinClassName.startsWith(OWN_PACKAGE);
    }

    /**
     * Runs for the guard through Mixin's own pipeline. The guard's handlers are
     * plain {@code @Redirect}s, so Mixin resolves them here - against a target that
     * already contains the Veil handler, because of the priority set in the
     * generated annotation. This method only reports: a guard that finds no
     * injection point is silent by design ({@code require = 0}), and a guard that
     * does find one is worth a line in the log, because it is the first time the
     * bridge reaches those call sites.
     */
    /**
     * Runs before any merge, so it can only report what is about to happen - the
     * target class at this point contains no Veil handler yet, for any mixin.
     * 0.7.0 printed its "guard merged after Veil's mixin" line from here and it
     * therefore never fired, while the `require = 1` failure it was supposed to
     * explain came from the pass that follows. Diagnostics belong in `postApply`.
     */
    @Override
    public void preApply(String targetClassName, ClassNode targetClass,
                         String mixinClassName, IMixinInfo mixinInfo) {
        if (ownsGuard(mixinClassName) && requiresInjection(mixinClassName)) {
            System.out.println("[veil_gl_bridge] guard " + mixinClassName + " applying to "
                    + targetClassName + " (required injection, target must already carry Veil's handler)");
        }
    }

    /**
     * Mixins whose handlers were promoted to {@code require = 1} by the generator,
     * i.e. the sites whose silent miss already cost a crash report.
     */
    /** Targets already handed to {@link VeilGlRedirectTransformer#rewriteMerged}. */
    private static final Set<String> REWRITTEN =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Running total of program-id call sites answered, per target class. */
    private static final java.util.Map<String, Integer> PROGRAM_IDS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static final Set<String> REQUIRED = Set.of(
            "foundry.veil.guard.VbGuard_foundry_veil_mixin_shader_client_ShaderInstanceMixin");

    private static boolean requiresInjection(String mixinClassName) {
        return REQUIRED.contains(mixinClassName);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    /**
     * Runs after every pass, so this is the first moment the merged class can be
     * inspected - `preApply` sees the class before any merge and cannot describe
     * what a guard was applied to. 0.7.0 put its diagnostics there and they were
     * structurally unable to fire; worse, its `require = 1` turned a selector miss
     * into a bootstrap crash that told the user nothing they could act on.
     *
     * <p>So this prints the facts instead of a verdict: which callback handlers
     * the target class actually carries after merging, and whether this guard's
     * own handlers are among them. That answers "did Veil's handler get here, and
     * what is it called" from the log, without another build spent guessing.
     */
    @Override
    public void postApply(String targetClassName, ClassNode targetClass,
                          String mixinClassName, IMixinInfo mixinInfo) {
        if (!ownsGuard(mixinClassName)) {
            return;
        }
        StringBuilder veilHandlers = new StringBuilder();
        int guardHandlers = 0;
        for (org.objectweb.asm.tree.MethodNode method : targetClass.methods) {
            boolean isGuardHandler = method.name.contains("$guard$");
            if (isGuardHandler) {
                guardHandlers++;
            } else if (method.desc.contains("org/spongepowered/asm/mixin/injection/callback/")) {
                // A callback handler another mixin merged into this class. Its name
                // is whatever Mixin decorated it to, which is the fact the guard's
                // selector has to match.
                if (veilHandlers.length() > 0) {
                    veilHandlers.append(", ");
                }
                veilHandlers.append(method.name);
            }
        }
        // The one place the merged handlers provably exist. The generated
        // @Redirect guards cannot reach them no matter what selector they use:
        // TargetSelectors.findRootTargets drops every @MixinMerged candidate when
        // the selector allows more than one match, and a regex selector always
        // does. So the calls are rewritten here instead, in the methods that
        // carry @MixinMerged - see VeilGlRedirectTransformer.rewriteMerged.
        // Twenty-seven guards sit on ShaderInstance, so `postApply` runs that many
        // times for one class. The rewrite is idempotent, but running it once and
        // reporting one number keeps the log honest.
        VeilGlRedirectTransformer.Result merged;
        if (REWRITTEN.add(targetClassName)) {
            merged = VeilGlRedirectTransformer.rewriteMerged(targetClass);
        } else {
            merged = new VeilGlRedirectTransformer.Result(0, 0, java.util.Map.of());
        }
        // Unlike the GL rewrite, this one must run on every postApply: the guards
        // are ordered after Veil's own mixins, so the last guard to land on
        // ShaderInstance is the first one that can see the recompile handler, and
        // 0.7.3 skipped the pass on exactly that call - the log printed
        // `program ids answered=0` for both lines and the number was never
        // computed for the class at all. The rewrite is naturally idempotent
        // (a rewritten call no longer names a Program owner), so re-running it is
        // free, and the reported number is the running total per target.
        int programIds = PROGRAM_IDS.merge(targetClassName,
                VeilGlRedirectTransformer.rewriteProgramIdCalls(targetClass), Integer::sum);
        System.out.println("[veil_gl_bridge] guard applied: " + mixinClassName + " -> "
                + targetClassName + " | this guard's handlers=" + guardHandlers
                + " | merged GL calls rewritten=" + merged.rewritten()
                + " | program ids answered=" + programIds
                + " | callback handlers in target: "
                + (veilHandlers.length() == 0 ? "(none)" : veilHandlers));
    }
}
