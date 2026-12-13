package veilbridge;

import java.util.LinkedHashMap;
import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

/**
 * Rewrites Veil's direct LWJGL OpenGL calls to {@link VeilGlShim} so they reach
 * VulkanMod's GL emulation. Only the entry points listed here are rewritten,
 * each keeping its descriptor, and the rewrite is limited to the target class
 * names selected by the caller; everything else is left alone and will still hit
 * the null OpenGL function table.
 *
 * <p>Two callers, two modes:
 * <ul>
 *   <li>{@link VeilGlBridge} (ModLauncher {@code ILaunchPluginService}, service file
 *       in {@code META-INF/services}) rewrites every GL call in a class whose name
 *       starts with Veil's or Sable's package;</li>
 *   <li>{@link VbVeilGuardPlugin#postApply} calls {@link #rewriteMerged} to reach the
 *       handlers a mixin merged in, which Mixin's selectors structurally refuse to
 *       select - see {@link #transform(ClassNode)}.</li>
 * </ul>
 */
public final class VeilGlRedirectTransformer {
    private static final String SHIM = "veilbridge/VeilGlShim";

    private static final Map<String, String> REDIRECTS = new LinkedHashMap<>();
    private static String key(String name, String descriptor) { return name + descriptor; }
    private static void put(String name, String descriptor) {
        // Descriptor is unchanged: the shim deliberately keeps GL signatures.
        REDIRECTS.put(key(name, descriptor), name);
    }
    static {
        put("glGenTextures", "(Ljava/nio/IntBuffer;)V");
        put("glBindTexture", "(II)V");
        put("glDeleteTextures", "(Ljava/nio/IntBuffer;)V");
        put("glTexParameteri", "(III)V");
        put("glTexImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V");
        put("glGenFramebuffers", "(Ljava/nio/IntBuffer;)V");
        put("glBindFramebuffer", "(II)V");
        put("glFramebufferTexture2D", "(IIIII)V");
        put("glCheckFramebufferStatus", "(I)I");
        put("glDeleteFramebuffers", "(Ljava/nio/IntBuffer;)V");
        put("glGenBuffers", "(Ljava/nio/IntBuffer;)V");
        put("glBindBuffer", "(II)V");
        put("glBufferData", "(ILjava/nio/ByteBuffer;I)V");
        put("glMapBuffer", "(II)Ljava/nio/ByteBuffer;");
        put("glDeleteBuffers", "(Ljava/nio/IntBuffer;)V");
        put("glCreateProgram", "()I");
        put("glUseProgram", "(I)V");
        put("glGetProgrami", "(II)I");
        put("glGetActiveUniform", "(IIILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Ljava/lang/String;");
        // Shader compile family. Veil's recompile path compiles and links its own
        // program; VulkanMod has no emulation for any of it, so every one of these
        // was still a native LWJGL call waiting for the path to be taken.
        put("glCreateShader", "(I)I");
        put("glCompileShader", "(I)V");
        put("glGetShaderi", "(II)I");
        put("glGetShaderInfoLog", "(I)Ljava/lang/String;");
        put("glGetProgramInfoLog", "(I)Ljava/lang/String;");
        put("glAttachShader", "(II)V");
        put("glLinkProgram", "(I)V");
        put("glBindAttribLocation", "(IILjava/lang/CharSequence;)V");
        put("glDeleteShader", "(I)V");
        put("glDeleteProgram", "(I)V");
    }

    private final java.util.function.Predicate<String> selected;
    private final boolean mergedOnly;

    /** The predicate receives internal class names (slash form). */
    public VeilGlRedirectTransformer(java.util.function.Predicate<String> selected) {
        this(selected, false);
    }

    /**
     * @param mergedOnly when true, only methods another mixin merged in are
     *                   rewritten. The launch plugin wants every GL call in a Veil
     *                   class; {@link #rewriteMerged(ClassNode)} wants only the
     *                   handlers Mixin's selectors cannot reach.
     */
    public VeilGlRedirectTransformer(java.util.function.Predicate<String> selected, boolean mergedOnly) {
        this.selected = java.util.Objects.requireNonNull(selected);
        this.mergedOnly = mergedOnly;
    }

    public record Result(int rewritten, int untouchedGlCalls, Map<String, Integer> untouchedByName) {}

    /**
     * Rewrites the GL calls that Veil's mixins <em>copied into another class</em>.
     *
     * <p>This exists because Mixin's own selectors structurally cannot reach those
     * methods. {@code TargetSelectors.findRootTargets} skips any candidate with a
     * {@code @MixinMerged} annotation unless the selector allows at most one match
     * ({@code maxCount <= 1}); a regex selector always allows
     * {@code Integer.MAX_VALUE} ({@code MemberMatcher.getMaxMatchCount}), so the
     * {@code !isMixinMethod} branch is always taken and every merged handler is
     * filtered out. That is what 0.7.0's `require = 1` reported as "could not find
     * any targets", and why 0.7.1's `require = 0` guards matched nothing at all
     * while `postApply` showed the handler sitting in the class.
     *
     * <p>Transformers see the class where the selectors cannot help, so the guard
     * is not a selector anymore: when {@code mergedOnly} is set, only methods
     * carrying {@code @MixinMerged} are rewritten, which is exactly the set Mixin
     * refused to select. Vanilla methods are left alone - the ordinary guards
     * already cover those, and rewriting them twice would route VulkanMod's own
     * calls through the shim.
     */
    public Result transform(ClassNode node) {
        if (!selected.test(node.name)) return new Result(0, 0, Map.of());
        int rewritten = 0, untouched = 0;
        Map<String, Integer> byName = new java.util.TreeMap<>();
        for (var method : node.methods) {
            if (method.instructions == null) continue;
            if (mergedOnly && !isMergedHandler(method)) continue;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)) continue;
                if (!call.owner.startsWith("org/lwjgl/opengl/")) continue;
                String target = REDIRECTS.get(key(call.name, call.desc));
                if (target == null) {
                    untouched++;
                    byName.merge(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name, 1, Integer::sum);
                    continue;
                }
                // Owner only. The descriptor is identical - the shim keeps GL's
                // own signatures - so every stack shape stays valid, but the
                // invocation becomes INVOKESTATIC of another class and the
                // opcode has to follow, or the verifier rejects the method.
                call.owner = SHIM;
                call.setOpcode(Opcodes.INVOKESTATIC);
                call.itf = false;
                call.name = target;
                rewritten++;
            }
        }
        return new Result(rewritten, untouched, byName);
    }

    /**
     * True for a method another mixin merged into this class.
     *
     * <p>Mixin marks every merged method with a visible
     * {@code @MixinMerged(mixin=, priority=, sessionId=)} annotation and keeps it
     * in the class file. Handlers an injector added are merged members too, which
     * is why the Veil handler this targets shows up in {@code postApply} under its
     * decorated name while remaining unselectable by any name selector.
     */
    private static boolean isMergedHandler(org.objectweb.asm.tree.MethodNode method) {
        if (method.visibleAnnotations == null) return false;
        for (var annotation : method.visibleAnnotations) {
            if (!MIXIN_MERGED.equals(annotation.desc)) continue;
            // Only handlers copied in from Veil or Sable. VulkanMod merges its own
            // handlers into these same classes (`handler$dhj000$vulkanmod$create`),
            // and VulkanMod deliberately keeps the LWJGL calls it already emulates -
            // routing those through the shim would forward a call that was already
            // going somewhere that works.
            if (annotation.values == null) return false;
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if (!"mixin".equals(annotation.values.get(i))) continue;
                Object value = annotation.values.get(i + 1);
                if (!(value instanceof String mixin)) return false;
                for (String prefix : OWNER_PREFIXES) {
                    if (mixin.startsWith(prefix)) return true;
                }
                return false;
            }
        }
        return false;
    }

    /** Mixin classes whose merged handlers this bridge is responsible for. */
    private static final String[] OWNER_PREFIXES = {
            "foundry.veil.", "dev.ryanhcode.sable."
    };

    private static final String MIXIN_MERGED =
            "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    /**
     * Rewrites the merged methods of {@code node} in place, without a class-name
     * predicate. Called from {@code VbVeilGuardPlugin.postApply}, which is the one
     * point in Mixin's pipeline where the merged handlers are guaranteed to exist:
     * the launch-plugin route depends on whether ModLauncher hands the class over
     * before or after Mixin's own transformation, and that ordering is not
     * something this bridge controls.
     *
     * <p>Idempotent: a rewritten call already points at the shim, so a second pass
     * over the same class finds no {@code org/lwjgl/opengl/} owner and does
     * nothing. That is what makes it safe to run both routes.
     */
    public static Result rewriteMerged(ClassNode node) {
        return new VeilGlRedirectTransformer(name -> true, true).transform(node);
    }

    /**
     * Rewrites Veil's {@code Program.getId()} calls inside merged handlers so a
     * shader program VulkanMod never created answers instead of throwing.
     *
     * <p>Separate from {@link #transform(ClassNode)} on purpose: this is not a GL
     * entry point, it is a mojang interface call whose result Veil uses as a debug
     * label and a cache key. Folding it into {@code REDIRECTS} would make
     * {@link #covers(String, String)} lie about what that table means and would
     * let the launch-plugin route rewrite every {@code getId()} in a Veil class.
     */
    public static int rewriteProgramIdCalls(ClassNode node) {
        int rewritten = 0;
        for (var method : node.methods) {
            if (method.instructions == null) continue;
            if (!isVeilCode(method)) continue;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)) continue;
                // Veil's recompile handler treats the two Program fields as if
                // VulkanMod had filled them. It reads their id, writes an id back
                // after compiling, and reads their name for debug labels and for
                // the IOException it throws when a compile fails. All four are
                // null under VulkanMod, which keeps GraphicsPipeline objects and
                // redirects ProgramManager.getOrCreate to null.
                //
                // Owner matters less than the shape here: getId()/setId() are
                // declared by Veil's @Mixin accessor interface, not by Program, so
                // 0.7.3's `Program.getId` matcher answered nothing (the log said
                // `program ids answered=0`). Any Veil accessor interface is
                // accepted, which also survives a package rename in a Veil update.
                if ("getId".equals(call.name) && "()I".equals(call.desc) && isProgramOwner(call.owner)) {
                    retarget(call, "programId", "(Ljava/lang/Object;)I");
                    rewritten++;
                } else if ("setId".equals(call.name) && "(I)V".equals(call.desc) && isProgramOwner(call.owner)) {
                    retarget(call, "programSetId", "(Ljava/lang/Object;I)V");
                    rewritten++;
                } else if ("getName".equals(call.name) && "()Ljava/lang/String;".equals(call.desc)
                        && PROGRAM.equals(call.owner)) {
                    // getName really is declared on Program; there is no Veil
                    // accessor for it, so the owner check stays exact.
                    retarget(call, "programName", "(Ljava/lang/Object;)Ljava/lang/String;");
                    rewritten++;
                } else if ("getId".equals(call.name) && "()I".equals(call.desc)) {
                    // Belt and braces: a getId() whose owner is none of the shapes
                    // above is still a program id read in Veil's recompile code -
                    // that is the only no-arg int getId() in this path. Rewriting
                    // it by name alone means the crash class cannot come back
                    // through a Veil update that renames the accessor package.
                    retarget(call, "programId", "(Ljava/lang/Object;)I");
                    rewritten++;
                }
            }
        }
        return rewritten;
    }

    /**
     * Whether this method is Veil's code inside a vanilla class: either a merged
     * handler ({@code @MixinMerged}) or one of the private helpers Veil merges
     * alongside it, which keep the {@code veil$} prefix. The second form is not an
     * injection handler but is where the recompile path actually calls
     * {@code getId}/{@code setId}, so it has to be included.
     */
    private static boolean isVeilCode(org.objectweb.asm.tree.MethodNode method) {
        if (isMergedHandler(method)) return true;
        return method.name != null && method.name.startsWith("veil$");
    }

    /**
     * Whether {@code owner} is a type whose {@code getId()}/{@code setId(int)} is
     * the shader program id Veil is after.
     */
    private static boolean isProgramOwner(String owner) {
        if (owner == null) return false;
        return PROGRAM.equals(owner)
                || PROGRAM_ACCESSOR.equals(owner)
                // Every Veil accessor interface lives under this prefix; nothing
                // else in a merged target declares a no-arg int getId().
                || owner.startsWith("foundry/veil/mixin/");
    }

    /**
     * Turns an instance call into a static shim call. The stack already holds the
     * reference the call was made on, and the preceding {@code checkcast} accepts
     * null - which is the case that has to survive - so only the invocation
     * changes: owner, name, descriptor and opcode.
     */
    private static void retarget(MethodInsnNode call, String name, String desc) {
        call.owner = SHIM;
        call.name = name;
        call.desc = desc;
        call.setOpcode(Opcodes.INVOKESTATIC);
        call.itf = false;
    }

    /** {@code com.mojang.blaze3d.shaders.Program}, the type Veil introspects. */
    private static final String PROGRAM = "com/mojang/blaze3d/shaders/Program";

    /**
     * Veil's {@code @Mixin interface} over {@code Program}. This is the owner the
     * merged handler actually invokes, because the mixin is what declares
     * {@code getId()} for the target class - {@code Program} only has it in the
     * interface it implements.
     */
    private static final String PROGRAM_ACCESSOR =
            "foundry/veil/mixin/shader_recompile/accessor/ShaderRecompileProgramAccessor";

    public static boolean covers(String name, String descriptor) {
        return REDIRECTS.containsKey(key(name, descriptor));
    }
    public static int redirectCount() { return REDIRECTS.size(); }
    /** Opcode sanity for the transformer caller; all rewrites are plain invokes. */
    public static int requiredOpcodes() { return Opcodes.INVOKESTATIC; }
}
