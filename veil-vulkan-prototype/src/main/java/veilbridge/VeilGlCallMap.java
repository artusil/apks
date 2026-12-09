package veilbridge;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Data for a future class transformer that rewrites Veil 4.3.2's direct LWJGL
 * OpenGL references onto VulkanMod's existing GL emulation. Nothing consumes
 * this table; it exists so the mapping can be reviewed and kept in step with the
 * inventory in docs-port/veil-vulkan-gl-bridge-plan.md. Entries are only the
 * calls needed to survive initialization and to share one registry with vanilla;
 * uniform, introspection and DSA families have no emulation target yet.
 */
public final class VeilGlCallMap {
    private VeilGlCallMap() {}

    public record Redirect(String owner, String name, String descriptor,
                           String target, String targetName, String targetDescriptor) {}

    public static final String TEXTURES = "net.vulkanmod.gl.VkGlTexture";
    public static final String FRAMEBUFFERS = "net.vulkanmod.gl.VkGlFramebuffer";
    public static final String BUFFERS = "net.vulkanmod.gl.VkGlBuffer";
    public static final String PROGRAMS = "net.vulkanmod.gl.VkGlProgram";

    private static final List<Redirect> REDIRECTS = List.of(
        new Redirect("org.lwjgl.opengl.GL11C", "glGenTextures", "(Ljava/nio/IntBuffer;)V",
            TEXTURES, "genTextureId", "()I"),
        new Redirect("org.lwjgl.opengl.GL11C", "glBindTexture", "(II)V",
            TEXTURES, "bindTexture", "(I)V"),
        new Redirect("org.lwjgl.opengl.GL11C", "glDeleteTextures", "(Ljava/nio/IntBuffer;)V",
            TEXTURES, "glDeleteTextures", "(Ljava/nio/IntBuffer;)V"),
        new Redirect("org.lwjgl.opengl.GL11C", "glTexParameteri", "(III)V",
            TEXTURES, "texParameteri", "(III)V"),
        new Redirect("org.lwjgl.opengl.GL12C", "glTexImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V",
            TEXTURES, "texImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"),
        new Redirect("org.lwjgl.opengl.GL30C", "glGenFramebuffers", "(Ljava/nio/IntBuffer;)V",
            FRAMEBUFFERS, "genFramebufferId", "()I"),
        new Redirect("org.lwjgl.opengl.GL30C", "glBindFramebuffer", "(II)V",
            FRAMEBUFFERS, "bindFramebuffer", "(II)V"),
        new Redirect("org.lwjgl.opengl.GL30C", "glFramebufferTexture2D", "(IIIII)V",
            FRAMEBUFFERS, "framebufferTexture2D", "(IIIII)V"),
        new Redirect("org.lwjgl.opengl.GL30C", "glCheckFramebufferStatus", "(I)I",
            FRAMEBUFFERS, "glCheckFramebufferStatus", "(I)I"),
        new Redirect("org.lwjgl.opengl.GL15C", "glGenBuffers", "(Ljava/nio/IntBuffer;)V",
            BUFFERS, "glGenBuffers", "()I"),
        new Redirect("org.lwjgl.opengl.GL15C", "glBindBuffer", "(II)V",
            BUFFERS, "glBindBuffer", "(II)V"),
        new Redirect("org.lwjgl.opengl.GL15C", "glBufferData", "(ILjava/nio/ByteBuffer;I)V",
            BUFFERS, "glBufferData", "(ILjava/nio/ByteBuffer;I)V"),
        new Redirect("org.lwjgl.opengl.GL15C", "glMapBuffer", "(II)Ljava/nio/ByteBuffer;",
            BUFFERS, "glMapBuffer", "(II)Ljava/nio/ByteBuffer;"),
        new Redirect("org.lwjgl.opengl.GL20C", "glCreateProgram", "()I",
            PROGRAMS, "genProgramId", "()I"),
        new Redirect("org.lwjgl.opengl.GL30C", "glUseProgram", "(I)V",
            PROGRAMS, "glUseProgram", "(I)V")
    );

    /** Null-argument generation helpers differ in shape and need an adapter, not a plain rename. */
    private static final List<String> NEEDS_ADAPTER = List.of(
        "GL11C.glGetInteger", "GL30C.glGetIntegerv", "GL11C.glIsTexture",
        "GL30C.glGenVertexArrays", "GL30C.glDeleteVertexArrays",
        "GL20C.glGetProgrami", "GL20C.glGetShaderi", "GL20C.glGetActiveUniform",
        "org.lwjgl.opengl.ARBDirectStateAccess", "org.lwjgl.opengl.ARBSeparateShaderObjects"
    );

    public static List<Redirect> redirects() { return REDIRECTS; }
    public static List<String> needsAdapter() { return NEEDS_ADAPTER; }

    /** Fails when a redirect cannot be represented as a straight call replacement. */
    public static void validate() {
        for (Redirect redirect : REDIRECTS) {
            Objects.requireNonNull(redirect.owner());
            if (!redirect.descriptor().equals(redirect.targetDescriptor()))
                throw new IllegalStateException(
                    "Adapter required for " + redirect.owner() + "." + redirect.name());
        }
    }

    public static Map<String, Integer> countsByTarget() {
        var counts = new java.util.TreeMap<String, Integer>();
        for (Redirect redirect : REDIRECTS)
            counts.merge(redirect.target(), 1, Integer::sum);
        return counts;
    }
}
