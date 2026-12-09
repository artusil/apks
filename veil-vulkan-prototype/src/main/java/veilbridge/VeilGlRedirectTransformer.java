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
 * the null OpenGL function table. No loader registers this class, it has never
 * been run, and rewriting references to LWJGL (a library layer) may not be
 * permitted by the target loader at all.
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
    }

    private final java.util.function.Predicate<String> selected;

    /** The predicate receives internal class names (slash form). */
    public VeilGlRedirectTransformer(java.util.function.Predicate<String> selected) {
        this.selected = java.util.Objects.requireNonNull(selected);
    }

    public record Result(int rewritten, int untouchedGlCalls, Map<String, Integer> untouchedByName) {}

    public Result transform(ClassNode node) {
        if (!selected.test(node.name)) return new Result(0, 0, Map.of());
        int rewritten = 0, untouched = 0;
        Map<String, Integer> byName = new java.util.TreeMap<>();
        for (var method : node.methods) {
            if (method.instructions == null) continue;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)) continue;
                if (!call.owner.startsWith("org/lwjgl/opengl/")) continue;
                String target = REDIRECTS.get(key(call.name, call.desc));
                if (target == null) {
                    untouched++;
                    byName.merge(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name, 1, Integer::sum);
                    continue;
                }
                call.owner = SHIM;
                rewritten++;
            }
        }
        return new Result(rewritten, untouched, byName);
    }

    public static boolean covers(String name, String descriptor) {
        return REDIRECTS.containsKey(key(name, descriptor));
    }
    public static int redirectCount() { return REDIRECTS.size(); }
    /** Opcode sanity for the transformer caller; all rewrites are plain invokes. */
    public static int requiredOpcodes() { return Opcodes.INVOKESTATIC; }
}
