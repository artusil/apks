package veilbridge;

import java.util.List;

/**
 * Reflection entry points that VulkanMod does not emulate, paired with the
 * software stand-in in {@link VeilProgramReflection}. Descriptors differ from
 * the shim, so a transformer must build adapters instead of renaming calls;
 * nothing consumes this table yet.
 */
public final class VeilGlReflectionMap {
    private VeilGlReflectionMap() {}
    public record Entry(String owner, String name, String descriptor, String note) {}
    public static final List<Entry> ENTRIES = List.of(
        new Entry("org/lwjgl/opengl/GL20C", "glCreateShader", "(I)I", "integer shader ids from VeilProgramReflection"),
        new Entry("org/lwjgl/opengl/GL20C", "glShaderSource", "(ILjava/lang/CharSequence;)V", "source text only, not uploaded"),
        new Entry("org/lwjgl/opengl/GL20C", "glCompileShader", "(I)V", "structural parse, no compiler"),
        new Entry("org/lwjgl/opengl/GL20C", "glAttachShader", "(II)V", "registry only"),
        new Entry("org/lwjgl/opengl/GL20C", "glLinkProgram", "(I)V", "merges uniforms, no linker"),
        new Entry("org/lwjgl/opengl/GL20C", "glGetProgrami", "(II)I", "supported pnames only"),
        new Entry("org/lwjgl/opengl/GL20C", "glGetShaderi", "(II)I", "supported pnames only"),
        new Entry("org/lwjgl/opengl/GL20C", "glGetActiveUniform", "(IILjava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V", "needs a buffer-writing adapter"),
        new Entry("org/lwjgl/opengl/GL20C", "glGetUniformLocation", "(ILjava/lang/CharSequence;)I", "by name"),
        new Entry("org/lwjgl/opengl/GL20C", "glGetAttribLocation", "(ILjava/lang/CharSequence;)I", "always -1 until a real linker exists"),
        new Entry("org/lwjgl/opengl/GL20C", "glIsProgram", "(I)Z", "registry only"),
        new Entry("org/lwjgl/opengl/ARBProgramInterfaceQuery", "glGetProgramResourceiv", "(IIIILjava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;)V", "no implementation; must fail closed")
    );
}
