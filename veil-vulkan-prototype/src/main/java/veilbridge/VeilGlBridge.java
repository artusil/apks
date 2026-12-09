package veilbridge;

import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ModLauncher 11 launch plugin that rewrites Veil's direct OpenGL calls to the
 * VulkanMod-backed {@link VeilGlShim}. This targets the API actually used by the
 * 1.21.1 stack (NeoForge 21.1 ships FancyModLoader 4.0.45 and ModLauncher 11.0.5;
 * the newer ClassProcessor SPI does not exist here). Nothing registers this
 * class yet, it has never been loaded by ModLauncher, and the open question is
 * whether the launch plugin sees classes from another library layer at all: if
 * Veil arrives as a nested jar class it may be transformed by a different loader,
 * in which case this plugin silently does nothing.
 */
public final class VeilGlBridge implements ILaunchPluginService {
    public static final String MOD_ID = "veil_vulkan_bridge";
    private static final Set<String> PREFIXES = Set.of("foundry.veil.", "dev.ryanhcode.sable.");
    private static final EnumSet<Phase> PHASES = EnumSet.of(Phase.AFTER);
    private static final Map<String, Stats> STATS = new ConcurrentHashMap<>();

    public record Stats(int rewritten, int untouchedGlCalls, Map<String, Integer> untouchedByName) {}

    @Override public String name() { return MOD_ID; }

    @Override
    public EnumSet<Phase> handlesClass(Type classType, boolean isEmpty) {
        if (isEmpty) return EnumSet.noneOf(Phase.class);
        String name = classType.getClassName();
        for (String prefix : PREFIXES) if (name.startsWith(prefix)) return PHASES;
        return EnumSet.noneOf(Phase.class);
    }

    @Override
    public int processClassWithFlags(Phase phase, ClassNode classNode, Type classType, String reason) {
        var result = new VeilGlRedirectTransformer(internal -> true).transform(classNode);
        STATS.put(classNode.name, new Stats(result.rewritten(), result.untouchedGlCalls(), result.untouchedByName()));
        return result.rewritten() > 0 ? ComputeFlags.SIMPLE_REWRITE : ComputeFlags.NO_REWRITE;
    }

    public static Map<String, Stats> stats() { return Map.copyOf(STATS); }
    public static int totalRewritten() { return STATS.values().stream().mapToInt(Stats::rewritten).sum(); }
    public static int totalUntouched() { return STATS.values().stream().mapToInt(Stats::untouchedGlCalls).sum(); }
}
