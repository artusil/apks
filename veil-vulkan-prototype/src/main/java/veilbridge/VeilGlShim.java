package veilbridge;

import java.nio.IntBuffer;
import java.util.Objects;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlProgram;
import net.vulkanmod.gl.VkGlTexture;

/**
 * Target of the Veil GL redirect transformer: keeps LWJGL OpenGL method names and
 * descriptors but executes them on VulkanMod's shared GL emulation, so Veil and
 * vanilla use one texture/framebuffer/buffer/program registry. Only entry points
 * documented in docs-port/veil-vulkan-gl-bridge-plan.md are covered; every other
 * call is deliberately left untouched by the transformer rather than faked.
 * Not registered, never executed, and it cannot make Veil render on its own.
 */
public final class VeilGlShim {
    private VeilGlShim() {}

    /** One warning per unsupported call shape, so a log names what Veil wanted. */
    private static final java.util.Set<String> UNSUPPORTED_LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ---- textures: org.lwjgl.opengl.GL11C / GL12C -------------------------
    public static void glGenTextures(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, VkGlTexture.genTextureId());
    }
    public static int glGenTexture() { return VkGlTexture.genTextureId(); }
    public static int glGenFramebuffer() { return VkGlFramebuffer.genFramebufferId(); }
    public static int glGenBuffer() { return VkGlBuffer.glGenBuffers(); }
    public static void glGenTextures(int[] ids) { Objects.requireNonNull(ids); for (int i = 0; i < ids.length; i++) ids[i] = VkGlTexture.genTextureId(); }
    public static void glBindTexture(int target, int texture) {
        requireTexture2D(target, "glBindTexture");
        VkGlTexture.bindTexture(texture);
    }
    public static void glDeleteTextures(IntBuffer ids) { VkGlTexture.glDeleteTextures(ids); }
    public static void glDeleteTextures(int[] ids) { Objects.requireNonNull(ids); for (int id : ids) VkGlTexture.glDeleteTextures(id); }
    public static void glDeleteTextures(int id) { VkGlTexture.glDeleteTextures(id); }
    public static void glDeleteTexture(int id) { VkGlTexture.glDeleteTextures(id); }
    public static void glActiveTexture(int texture) { VkGlTexture.activeTexture(texture); }
    public static void glPixelStorei(int pname, int param) { VkGlTexture.pixelStoreI(pname, param); }
    public static void glTexParameteri(int target, int pname, int param) {
        requireTexture2D(target, "glTexParameteri");
        VkGlTexture.texParameteri(target, pname, param);
    }
    /** Same descriptor as LWJGL's byte-buffer overload; layout is validated on allocation. */
    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height,
                                    int border, int format, int type, java.nio.ByteBuffer pixels) {
        requireTexture2D(target, "glTexImage2D");
        if (!supportedUpload(format, type)) {
            warnUploadOnce("glTexImage2D", internalFormat, format, type, width, height);
            VkGlTexture.texImage2D(target, level, internalFormat, safeW(width), safeH(height), border,
                    GL_RGBA, GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
            return;
        }
        VkGlTexture.texImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
    }

    // ---- framebuffers: GL30C --------------------------------------------
    public static void glGenFramebuffers(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, VkGlFramebuffer.genFramebufferId());
    }
    public static void glBindFramebuffer(int target, int framebuffer) {
        VkGlFramebuffer.bindFramebuffer(target, framebuffer);
    }
    public static void glFramebufferTexture2D(int target, int attachment, int textureTarget,
                                              int texture, int level) {
        VkGlFramebuffer.framebufferTexture2D(target, attachment, textureTarget, texture, level);
    }
    public static int glCheckFramebufferStatus(int target) {
        return VkGlFramebuffer.glCheckFramebufferStatus(target);
    }
    public static void glDeleteFramebuffer(int id) { VkGlFramebuffer.deleteFramebuffer(id); }
    public static void glDeleteFramebuffers(int[] ids) { Objects.requireNonNull(ids); for (int id : ids) VkGlFramebuffer.deleteFramebuffer(id); }
    public static void glDeleteFramebuffers(IntBuffer ids) {
        for (int i = ids.position(); i < ids.limit(); i++) VkGlFramebuffer.deleteFramebuffer(ids.get(i));
    }

    // ---- buffers: GL15C --------------------------------------------------
    //
    // Routed through VeilGlBufferTargets rather than straight into VkGlBuffer,
    // because VkGlBuffer knows two targets (35051 pixel pack, 35052 pixel
    // unpack) and throws for every other one. A uniform buffer is 35390 - see
    // that class for why the throw turned into a NoClassDefFoundError in 0.7.7.
    public static void glGenBuffers(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, VkGlBuffer.glGenBuffers());
    }
    public static void glBindBuffer(int target, int buffer) { VeilGlBufferTargets.bind(target, buffer); }
    public static void glBufferData(int target, java.nio.ByteBuffer data, int usage) {
        VeilGlBufferTargets.data(target, data, usage);
    }
    public static void glBufferSubData(int target, long offset, java.nio.ByteBuffer data) {
        VeilGlBufferTargets.subData(target, offset, data);
    }
    public static void glBindBufferBase(int target, int index, int buffer) {
        VeilGlBufferTargets.bindBase(target, index, buffer);
    }
    public static java.nio.ByteBuffer glMapBuffer(int target, int access) {
        return VeilGlBufferTargets.map(target, access);
    }
    public static boolean glUnmapBuffer(int target) { return VeilGlBufferTargets.unmap(target); }
    public static void glDeleteBuffers(IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = ids.position(); i < ids.limit(); i++) VeilGlBufferTargets.delete(ids.get(i));
    }
    public static void glDeleteBuffer(int id) { VeilGlBufferTargets.delete(id); }
    public static void glDeleteBuffers(int[] ids) { Objects.requireNonNull(ids); for (int id : ids) VeilGlBufferTargets.delete(id); }
    public static void glBufferData(int target, long size, int usage) { VeilGlBufferTargets.data(target, size, usage); }

    // ---- texture upload: VulkanMod only understands a few GL formats -------
    /**
     * VulkanMod's {@code GlUtil.vulkanFormat} switch knows only 6402/6403/6408/
     * 32856/32993/33190/33191/33639/36012 for sized and 6407/6408/6409/33319/
     * 36244/36248/36249 unsized data. Veil asks for integer textures
     * (GL_RGBA32UI and friends, internal 36208..36238) with type GL_UNSIGNED_INT
     * (5125), so the first upload throws {@code Unexpected type: 5125}.
     * Uploading the same bytes as unsigned-normalised bytes keeps the texture
     * allocated and lets init finish; the stored values are then wrong, and any
     * consumer that samples these buffers as integers still needs a real Vulkan
     * path.
     */
    private static final int GL_RGBA = 0x1908;
    private static final int GL_UNSIGNED_BYTE = 0x1401;
    private static final int GL_UNSIGNED_INT = 0x1405;
    private static final int GL_FLOAT = 0x1406;

    private static boolean supportedUpload(int format, int type) {
        if (type != GL_UNSIGNED_BYTE && type != GL_UNSIGNED_INT && type != GL_FLOAT) return false;
        switch (format) {
            case 0x1903: // GL_RED
            case 0x8227: // GL_RG
                return true;
            case 0x1907: // GL_RGB
            case 0x1908: // GL_RGBA
            case 0x80E1: // GL_BGRA
            case 0x8367: // GL_BGR
            case 0x8051: // GL_RGB8
            case 0x8058: // GL_RGBA8
            case 0x8229: // GL_R8
            case 0x822B: // GL_RG8
                return type == GL_UNSIGNED_BYTE;
            default:
                return false;
        }
    }

    private static int clampi(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
    private static int safeW(int w) { return clampi(w, 1, 4096); }
    private static int safeH(int h) { return clampi(h, 1, 4096); }
    private static void warnUploadOnce(String site, int internalFormat, int format, int type, int w, int h) {
        // One line per (call site, format shape): a resize storm must not flood the log.
        if (UNSUPPORTED_LOGGED.add(site + " " + format + "/" + type)) {
            System.out.println("[veil_gl_bridge] " + site + ": texImage2D internal=" + internalFormat
                    + " format=" + format + " type=" + type + " size=" + w + "x" + h
                    + " has no VulkanMod mapping; allocated as RGBA8 (contents not preserved)");
        }
    }

    // ---- renderbuffers: VulkanMod emulates them next to framebuffers ------
    public static int glGenRenderbuffer() { return net.vulkanmod.gl.VkGlRenderbuffer.genId(); }
    public static void glBindRenderbuffer(int target, int renderbuffer) {
        net.vulkanmod.gl.VkGlRenderbuffer.bindRenderbuffer(target, renderbuffer);
    }
    public static void glRenderbufferStorage(int target, int internalFormat, int width, int height) {
        net.vulkanmod.gl.VkGlRenderbuffer.renderbufferStorage(target, internalFormat, width, height);
    }
    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbufferTarget, int renderbuffer) {
        VkGlFramebuffer.framebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer);
    }
    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1,
                                        int dstX0, int dstY0, int dstX1, int dstY1,
                                        int mask, int filter) {
        VkGlFramebuffer.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }
    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height,
                                       int format, int type, java.nio.ByteBuffer pixels) {
        requireTexture2D(target, "glTexSubImage2D");
        VkGlTexture.texSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
    }
    public static void glActiveTextureUnit(int texture) { VkGlTexture.activeTexture(texture); }

    /** Signatures of VulkanMod's own texture entry points, so the bridge can tell
     *  which call shapes it is allowed to degrade. */
    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height,
                                    int border, int format, int type, long pixels) {
        if (!supportedUpload(format, type)) {
            warnUploadOnce("glTexImage2D(long)", internalFormat, format, type, width, height);
            VkGlTexture.texImage2D(target, level, internalFormat, safeW(width), safeH(height), border,
                    GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            return;
        }
        VkGlTexture.texImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
    }

    /**
     * Allocation-only replacement for {@code GlStateManager._texImage2D} with an
     * integer pixel type. Veil uses it for both {@code DynamicBuffer.init} and
     * {@code DynamicBuffer.resize}; VulkanMod rejects type 5125 outright, so the
     * texture is allocated as RGBA8 instead of throwing. The pixel contents cannot
     * be conveyed as unsigned-normalised bytes without a conversion pass, and
     * VulkanMod ignores the null pointer anyway.
     */
    public static void glTexImage2DInt(String site, int internalFormat, int width, int height, int format, int type,
                                       java.nio.IntBuffer pixels) {
        warnUploadOnce(site, internalFormat, format, type, width, height);
        trace(site + " internal=" + internalFormat + " format=" + format + " type=" + type
                + " size=" + width + "x" + height + " pixels=" + describe(pixels));
        VkGlTexture.texImage2D(0, 0, GL_RGBA, safeW(width), safeH(height), 0, GL_RGBA, GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
    }

    // ---- vertex arrays: VulkanMod has no VAO emulation at all -------------
    //
    // `GlStateManagerM._glGenVertexArrays` returns a hard `0` in VulkanMod and
    // `RenderSystemMixin.glGenVertexArrays` is an empty body, so every VAO in the
    // 0.6.4 client was id 0. Veil's own `VertexArray.create` calls GL30C/GL43C
    // directly (once through `ARBDirectStateAccess`) and Sable does the same, so
    // those calls reached the real LWJGL table - 0.6.4's log says
    //   hint: GL43C.glGenVertexArrays has no VulkanMod counterpart ...
    // and then the JVM dies in lwjgl_opengl.dll. The bridge therefore hands out
    // its own VAO ids and answers every VAO call from a table: GL never sees a
    // call and VulkanMod is never handed a zero to overwrite something with.
    private static final java.util.concurrent.atomic.AtomicInteger NEXT_VAO =
            new java.util.concurrent.atomic.AtomicInteger(1);
    private static final ThreadLocal<Integer> BOUND_VAO = ThreadLocal.withInitial(() -> 0);
    private static final java.util.Map<Integer, int[]> VAO_ATTRIBS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<String> VAO_LOGGED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static int newVertexArray() { return NEXT_VAO.getAndIncrement(); }

    private static void fillVertexArrays(java.nio.IntBuffer ids) {
        if (ids == null) return;
        for (int i = ids.position(); i < ids.limit(); i++) ids.put(i, newVertexArray());
    }

    private static void fillVertexArrays(int[] ids) {
        if (ids == null) return;
        for (int i = 0; i < ids.length; i++) ids[i] = newVertexArray();
    }

    public static int glGenVertexArray() { return newVertexArray(); }
    public static void glGenVertexArrays(java.nio.IntBuffer ids) { fillVertexArrays(ids); }
    public static void glGenVertexArrays(int[] ids) { fillVertexArrays(ids); }

    /** GL keeps the VAO in the context; here it is a thread-local, which is the
     *  same granularity, because the render thread owns the context. */
    public static void glBindVertexArray(int array) { BOUND_VAO.set(array); }

    public static int glGetBoundVertexArray() { return BOUND_VAO.get(); }

    public static void glDeleteVertexArrays(int array) {
        VAO_ATTRIBS.remove(array);
        if (BOUND_VAO.get() == array) BOUND_VAO.set(0);
    }

    public static void glDeleteVertexArrays(java.nio.IntBuffer ids) {
        if (ids == null) return;
        for (int i = ids.position(); i < ids.limit(); i++) glDeleteVertexArrays(ids.get(i));
    }

    public static void glDeleteVertexArrays(int[] ids) {
        if (ids == null) return;
        for (int id : ids) glDeleteVertexArrays(id);
    }

    private static int[] slots() {
        return VAO_ATTRIBS.computeIfAbsent(BOUND_VAO.get(), k -> new int[16]);
    }

    /**
     * Records one vertex-attribute definition. VulkanMod draws from its own fixed
     * vertex format, so the attributes are not forwarded anywhere; keeping them
     * per VAO means the ids handed out above stay meaningful and the call no
     * longer reaches LWJGL.
     */
    public static void glVertexAttribPointer(int index, int size, int type, boolean normalised,
                                             int stride, long pointer) {
        defineAttribute(index, size, type, normalised, stride);
    }

    public static void glEnableVertexAttribArray(int index) { setAttributeEnabled(index, true); }
    public static void glDisableVertexAttribArray(int index) { setAttributeEnabled(index, false); }

    private static void defineAttribute(int index, int size, int type, boolean normalised, int stride) {
        int[] s = slots();
        if (index < 0 || index >= s.length) return;
        s[index] = (size & 0xF) | ((type & 0xFFF) << 4) | (normalised ? 1 << 16 : 0)
                | (Math.min(Math.max(stride, 0), 0xFF) << 17) | (s[index] & (1 << 25));
    }

    private static void setAttributeEnabled(int index, boolean on) {
        int[] s = slots();
        if (index < 0 || index >= s.length) return;
        s[index] = on ? (s[index] | (1 << 25)) : (s[index] & ~(1 << 25));
    }

    // ---- vertex attributes through direct state access -------------------
    //
    // Veil's `DSAVertexAttribBindingBuilder` logs a shader-pipeline vertex layout
    // this way. On a Vulkan window the layout that matters is the one VulkanMod
    // was compiled with, so these calls record and skip; they cannot be forwarded
    // because `ARBDirectStateAccess` has no counterpart in VulkanMod at all.
    /** Reuses the breadcrumb ring buffer, so a native crash names the DSA call too. */
    private static void dsaCrumb(String what) { crumb(what); }

    private static void dsaVertexArray(String entry) {
        dsaCrumb("DSA." + entry);
        if (VAO_LOGGED.add(entry)) {
            System.out.println("[veil_gl_bridge] hint: " + entry
                    + " has no VulkanMod counterpart; recorded and skipped");
        }
    }

    public static void glEnableVertexArrayAttrib(int array, int index) {
        dsaVertexArray("glEnableVertexArrayAttrib");
        setAttributeEnabled(index, true);
    }

    public static void glDisableVertexArrayAttrib(int array, int index) {
        dsaVertexArray("glDisableVertexArrayAttrib");
        setAttributeEnabled(index, false);
    }

    public static void glVertexArrayAttribFormat(int array, int index, int size, int type,
                                                 boolean normalised, int relativeOffset) {
        dsaVertexArray("glVertexArrayAttribFormat");
        defineAttribute(index, size, type, normalised, relativeOffset);
    }

    public static void glVertexArrayAttribIFormat(int array, int index, int size, int type,
                                                  int relativeOffset) {
        dsaVertexArray("glVertexArrayAttribIFormat");
        defineAttribute(index, size, type, false, relativeOffset);
    }

    public static void glVertexArrayAttribLFormat(int array, int index, int size, int type,
                                                  int relativeOffset) {
        dsaVertexArray("glVertexArrayAttribLFormat");
        defineAttribute(index, size, type, false, relativeOffset);
    }

    public static void glVertexArrayAttribBinding(int array, int index, int bindingIndex) {
        dsaVertexArray("glVertexArrayAttribBinding");
    }

    public static void glVertexArrayVertexBuffer(int array, int bindingIndex, int buffer, long offset,
                                                 int stride) {
        dsaVertexArray("glVertexArrayVertexBuffer");
    }

    public static void glVertexArrayBindingDivisor(int array, int bindingIndex, int divisor) {
        dsaVertexArray("glVertexArrayBindingDivisor");
    }

    public static void glVertexArrayElementBuffer(int array, int buffer) {
        dsaVertexArray("glVertexArrayElementBuffer");
    }

    // ---- buffers through direct state access: Sable's DSAStagingBuffer ----
    //
    // Sable stages sub-level geometry in persistently mapped buffers built with
    // `glNamedBufferStorage` + `nglMapNamedBufferRange` + fences. VulkanMod has
    // no `GL45C` emulation and no DSA, so the whole family is recorded and
    // skipped instead of executed against the null GL table.
    public static void glNamedBufferStorage(int buffer, long size, int flags) {
        dsaVertexArray("glNamedBufferStorage");
    }

    public static void glCopyNamedBufferSubData(int readBuffer, int writeBuffer, long readOffset,
                                                long writeOffset, long size) {
        dsaVertexArray("glCopyNamedBufferSubData");
    }

    public static void glFlushMappedNamedBufferRange(int buffer, long offset, long length) {
        dsaVertexArray("glFlushMappedNamedBufferRange");
    }

    /** VulkanMod does not use the contents, so unmapping only releases the
     *  scratch allocation the map call made. */
    public static boolean glUnmapNamedBuffer(int buffer) {
        long[] mapped = MAPPED_RANGES.remove(buffer);
        if (mapped != null && mapped[0] != 0) {
            org.lwjgl.system.MemoryUtil.nmemFree(mapped[0]);
        }
        return true;
    }

    public static void glCopyBufferSubData(int readTarget, int writeTarget, long readOffset,
                                           long writeOffset, long size) {
        dsaVertexArray("glCopyBufferSubData");
    }

    private static final java.util.Set<Long> FENCES = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.atomic.AtomicLong NEXT_FENCE =
            new java.util.concurrent.atomic.AtomicLong(1);

    /** A fence that is already signalled: the staging buffer waits, then reads
     *  {@code GL_ALREADY_SIGNALED} and moves on without a driver round trip. */
    public static long glFenceSync(int condition, int flags) {
        long sync = NEXT_FENCE.getAndIncrement();
        FENCES.add(sync);
        return sync;
    }

    public static void glDeleteSync(long sync) { FENCES.remove(sync); }

    public static int glGetSynci(long sync, int pname, java.nio.IntBuffer params) {
        int value = 0x9119; // GL_ALREADY_SIGNALED
        if (params != null && params.remaining() > 0) params.put(params.position(), value);
        return value;
    }

    private static final java.util.Map<Integer, long[]> MAPPED_RANGES =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * No Vulkan staging buffer stands behind a mapped DSA range, so the bridge maps
     * an allocation of its own: Sable writes real vertex data into the pointer it
     * gets back, and returning {@code 0} would fault on the first write. The
     * allocation is sized exactly as requested (a smaller one would be an
     * out-of-bounds write in native memory), kept until the same buffer is mapped
     * again, and never read by anyone - VulkanMod draws from its own geometry.
     *
     * `MemoryUtil` is LWJGL core, which is present on a Vulkan window; only the
     * OpenGL module is unusable there.
     */
    public static long glMapNamedBufferRange(int buffer, long offset, long length, int access) {
        long size = Math.max(length, 1L);
        long address = org.lwjgl.system.MemoryUtil.nmemCalloc(size, 1);
        long[] previous = MAPPED_RANGES.put(buffer, new long[]{address, size});
        if (previous != null && previous[0] != 0) {
            org.lwjgl.system.MemoryUtil.nmemFree(previous[0]);
        }
        if (MAPPED_LOGGED.add(buffer)) {
            System.out.println("[veil_gl_bridge] hint: GL45C.glMapNamedBufferRange has no VulkanMod "
                    + "counterpart; mapped " + size + " bytes of scratch memory instead");
        }
        return address;
    }
    private static final java.util.Set<Integer> MAPPED_LOGGED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ---- programs: GL20C / GL30C ----------------------------------------
    public static int glCreateProgram() { return VkGlProgram.genProgramId(); }
    public static void glUseProgram(int program) { VkGlProgram.glUseProgram(program); }

    /**
     * Program and uniform introspection.
     *
     * <p>VulkanMod keeps no GL program objects at all: it compiles shaders into
     * pipelines and never calls {@code glGetProgramiv}, so there is nothing to
     * forward these to. They still have to answer, though, because Veil's
     * {@code ShaderInstanceMixin.updateLocations} asks for the uniform count and
     * then walks {@code glGetActiveUniform} that many times - and 0.6.9 died in
     * {@code lwjgl_opengl.dll} precisely because this path had no answer and fell
     * through to the native call.
     *
     * <p>The neutral answer is `0 programs' worth of uniforms': no active
     * uniforms, no link status to report, and a null name for any index. Veil
     * then registers no uniform locations for the shader, which is the same thing
     * that happens to any shader VulkanMod itself owns - it drives uniforms
     * through its own descriptor sets, not through GL locations.
     */
    public static int glGetProgrami(int program, int pname) {
        noteNeutral("GL20C.glGetProgrami", pname == 0x8B86 /* GL_LINK_STATUS */);
        // GL_LINK_STATUS: report success so Veil does not discard the pipeline
        // VulkanMod just built; every count (GL_ACTIVE_UNIFORMS and friends) is 0.
        return pname == 0x8B86 ? 1 : 0;
    }

    public static String glGetActiveUniform(int program, int index, int maxLength,
                                            java.nio.IntBuffer length, java.nio.IntBuffer size) {
        noteNeutral("GL20C.glGetActiveUniform", false);
        if (length != null && length.capacity() > 0) length.put(0, 0);
        if (size != null && size.capacity() > 0) size.put(0, 0);
        return null;
    }

    /**
     * The shader compile family: Veil's own recompile path builds a program and
     * compiles both stages from scratch, and none of these exist in VulkanMod.
     *
     * <pre>
     * glCreateShader(type)        glCompileShader(shader)   glGetShaderi(shader, pname)
     * glGetShaderInfoLog(shader)  glAttachShader(...)       glLinkProgram(program)
     * glGetProgramInfoLog(program) glDeleteShader(shader)   glDeleteProgram(program)
     * glBindAttribLocation(program, index, name)
     * </pre>
     *
     * <p>Every one of them is reached from
     * {@code ShaderRecompileShaderInstanceMixin.veil$applyCompile}, which is code
     * Veil merges into {@code ShaderInstance}. Left alone, each is a native LWJGL
     * entry point - the same class of failure as the 0.6.9 crash - but the worse
     * outcome is silent: a compile that reports success without a program behind
     * it. So the shim answers as if every compile <em>failed</em>, with an info log
     * that says why. Veil then takes its own error path, which logs once and
     * leaves the shader at its original id instead of swapping in a pipeline that
     * was never linked.
     *
     * <p>Ids handed out here are distinct negative numbers, not 0: GL treats 0 as
     * "no object", and Veil compares ids it got from different calls.
     */
    private static final java.util.concurrent.atomic.AtomicInteger FAKE_SHADER =
            new java.util.concurrent.atomic.AtomicInteger(-1);

    public static final String COMPILE_REFUSED =
            "veil_gl_bridge: shaders are compiled by VulkanMod, not through GL";

    public static int glCreateShader(int type) {
        crumb("compile.glCreateShader");
        return FAKE_SHADER.getAndDecrement();
    }

    public static void glCompileShader(int shader) {
        crumb("compile.glCompileShader");
    }

    /** GL_COMPILE_STATUS/GL_LINK_STATUS report failure; every count is 0. */
    public static int glGetShaderi(int shader, int pname) {
        crumb("compile.glGetShaderi");
        return 0;
    }

    public static String glGetShaderInfoLog(int shader) {
        crumb("compile.glGetShaderInfoLog");
        return COMPILE_REFUSED;
    }

    public static String glGetProgramInfoLog(int program) {
        crumb("compile.glGetProgramInfoLog");
        return COMPILE_REFUSED;
    }

    public static void glAttachShader(int program, int shader) {
        crumb("compile.glAttachShader");
    }

    public static void glLinkProgram(int program) {
        crumb("compile.glLinkProgram");
    }

    public static void glBindAttribLocation(int program, int index, CharSequence name) {
        crumb("compile.glBindAttribLocation");
    }

    /** Nothing was created, so nothing is deleted; the ids may be Veil's own. */
    public static void glDeleteShader(int shader) {
        crumb("compile.glDeleteShader");
    }

    public static void glDeleteProgram(int program) {
        crumb("compile.glDeleteProgram");
        // The program may be a real VulkanMod pipeline id (glCreateProgram hands
        // those out). Deleting it here would free a pipeline Minecraft still
        // draws with, so this only forgets the mapping and never touches VulkanMod.
    }

    /**
     * Names the Veil/VulkanMod conflict that the native-crash fixes exposed.
     *
     * <p>0.7.2 closed the native-crash era: {@code glGenTextures},
     * {@code glGenVertexArrays}, {@code glGetProgrami} and
     * {@code glGetActiveUniform} all reach the shim, and the client got past the
     * point that killed 0.6.9 through 0.7.1. What it hits next is not a GL call at
     * all - Veil dereferences {@code this.vertexProgram} and finds null:
     *
     * <pre>
     * NullPointerException: Cannot invoke
     *   "...ShaderRecompileProgramAccessor.getId()" because "this.vertexProgram" is null
     *   at ShaderInstance.handler$znm004$veil$init
     * </pre>
     *
     * <p>The field is null because VulkanMod
     * {@code net.vulkanmod.mixin.render.ShaderInstanceM} {@code @Overwrite}s
     * {@code close()}, {@code apply()} and {@code setDefaultUniforms()}, and its
     * {@code @Inject} on {@code ShaderInstance.<init>} redirects
     * {@code ProgramManager.getOrCreate} to null - VulkanMod compiles shaders into
     * pipelines and keeps no GL program objects for Veil to introspect.
     *
     * <p>Kept as a reporting seam rather than a fix: the NPE comes from Veil's
     * {@code @Shadow} fields, and no GL answer can populate them. The log line
     * exists so a future build does not have to rediscover a null field.
     */
    public static void noProgramHandle(String where) {
        if (NOTED_NEUTRAL.add("nohandle:" + where)) {
            System.out.println("[veil_gl_bridge] Veil expected a GL program handle in "
                    + where + ", but VulkanMod keeps no GL program objects: it overwrites"
                    + " ShaderInstance.close/apply/setDefaultUniforms and redirects"
                    + " ProgramManager.getOrCreate to null. This is a Veil/VulkanMod"
                    + " conflict, not a missing GL entry point.");
        }
    }

    /**
     * The id of a {@code com.mojang.blaze3d.shaders.Program} Veil is about to
     * introspect, or {@code -1} when VulkanMod never gave it one.
     *
     * <p>This is what {@link VeilGlRedirectTransformer} rewrites Veil's
     * {@code getId()} calls to. The 0.7.2 log dies because Veil's merged handler
     * {@code ShaderRecompileShaderInstanceMixin.init} calls
     * {@code vertexProgram.getId()} and the field is null - VulkanMod overwrites
     * {@code ShaderInstance.close/apply/setDefaultUniforms} and redirects
     * {@code ProgramManager.getOrCreate} to null, because it keeps
     * {@code GraphicsPipeline} objects instead of GL programs.
     *
     * <p>Veil only uses the result as a debug label and as a cache key
     * ({@code veil$programCache.put(programId, id)}), so a stable non-throwing
     * value is the whole answer: {@code objectLabel} with {@code -1} is a no-op in
     * GL and in VulkanMod alike, and the cache simply stores {@code -1}. Nothing
     * downstream dereferences it.
     *
     * <p>The program itself may also be null, which is the case that actually
     * crashes - hence the guard rather than a plain field read.
     */
    public static int programId(java.lang.Object program) {
        if (program == null) {
            noProgramHandle("a shader program field");
            return -1;
        }
        // No compile-time reference to com.mojang.blaze3d.shaders.Program: this
        // project builds against ModLauncher and Mixin only, not the Minecraft
        // artifacts, so naming the type would fail compilation (CI 48612427992 did
        // exactly that). The runtime type is a Mojang Program, so a single allowed
        // method call by name reaches the same interface method the bytecode used.
        try {
            var getId = program.getClass().getMethod("getId");
            return ((java.lang.Integer) getId.invoke(program)).intValue();
        } catch (Throwable missing) {
            // No GL program behind the handle, or no such method in this shape.
            return -1;
        }
    }

    /**
     * The name of a shader program Veil is about to use in a debug label or an
     * exception message, or {@code ""} when VulkanMod never created one.
     *
     * <p>Companion to {@link #programId(Object)}: Veil's recompile handler labels
     * the vertex and fragment shaders with {@code vertexProgram.getName()}, and the
     * shader-compile failure path builds its {@code IOException} message from the
     * same call. Both are reached with a null field under VulkanMod, so the rewrite
     * has to make the string as safe as the int.
     */
    public static String programName(java.lang.Object program) {
        if (program == null) {
            noProgramHandle("a shader program name");
            return "";
        }
        try {
            var getName = program.getClass().getMethod("getName");
            Object name = getName.invoke(program);
            return name == null ? "" : name.toString();
        } catch (Throwable missing) {
            return "";
        }
    }

    /**
     * Accepts the id Veil wants to store on a program it never got.
     *
     * <p>Veil's recompile path ends with
     * {@code accessor.setId(newShader)} on both programs. When VulkanMod owns the
     * pipeline the field is null and the volatile write throws; the id it wanted to
     * store is meaningless anyway, because no GL program exists to carry it. So this
     * is a deliberate no-op that reports once instead of a crash.
     */
    public static void programSetId(java.lang.Object program, int id) {
        if (program == null) {
            noProgramHandle("a shader program id write");
            return;
        }
        try {
            program.getClass().getMethod("setId", int.class).invoke(program, id);
        } catch (Throwable missing) {
            // Nothing to store the id on; same conclusion as the null case.
        }
    }

    /**
     * Last line of defence: a note that survives on the log even when the crash
     * report is the next thing the user sees.
     *
     * <p>0.7.3 and 0.7.4 both died inside Veil's own merged handler, and in both
     * logs the interesting facts (which calls the shim answered, which fields were
     * null) were printed <em>before</em> the crash - so the numbers alone never
     * told which of them was the fatal one. Every build so far lost one round trip
     * to that ambiguity. This prints the pending question instead.
     */
    public static void expect(String what) {
        System.out.println("[veil_gl_bridge] expect: " + what);
    }

    private static final java.util.Set<String> NOTED_NEUTRAL =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** One line per entry point that answers neutrally, so the log can count them. */
    private static void noteNeutral(String entry, boolean nonZero) {
        if (NOTED_NEUTRAL.add(entry + (nonZero ? "/nonzero" : ""))) {
            System.out.println("[veil_gl_bridge] neutral: " + entry
                    + " has no VulkanMod counterpart; answering "
                    + (nonZero ? "the success value" : "0"));
        }
    }

    /** Fails instead of pretending that a family without emulation exists. */
    public static RuntimeException unsupported(String entry, String family) {
        return new UnsupportedOperationException("VulkanMod has no GL emulation for " + family
            + " (" + entry + "); bridging it requires the layer 2 work");
    }

    /**
     * One line per degraded GL entry point, naming the Veil call site that
     * needed it. This is the measurement the project runs on: the previous
     * builds could only report "the JVM died in lwjgl_opengl.dll at some
     * offset", because a null GL function table kills the process inside
     * native code before Java can throw. With every Veil call site guarded, the
     * same unsupported work now shows up here by name.
     */
    public static void hint(String message) {
        if (HINT_LOGGED.add(message)) {
            System.out.println("[veil_gl_bridge] hint: " + message
                    + " skipped (VulkanMod has no emulation for it)");
        }
    }

    // ---- direct state, and queries VulkanMod answers itself ---------------
    //
    // Until 0.6.6 every guarded call went through `VeilGlSink.call`, which looks
    // for a same-named method in `net.vulkanmod.gl.*`. VulkanMod does not keep
    // its GL state there: `GlStateManagerM` and the `compatibility.gl.GLxxM`
    // mixins hold it, and they rewrite the *vanilla* wrappers and the GL classes
    // themselves. So a guarded `GL11.glIsEnabled(GL_CULL_FACE)` returned the sink's
    // neutral `false` and, worse, the handler never called the real entry point -
    // which meant a guarded call could take a call *away* from a working
    // emulation. That is the same defect 0.6.2 had and 0.6.3 fixed for
    // `GlStateManager`; it was never fixed for calls a mod makes directly.
    //
    // These helpers are the fix for the two families where it is provable:
    //   * queries - VulkanMod's overwrite answers (`glGetInteger`, `glIsEnabled`,
    //     `glGetError` ...). The guard records the crumb and then runs the very
    //     same call, which now lands on VulkanMod's mixin instead of LWJGL.
    //   * state with no return value (cull face, depth mask, colour mask,
    //     viewport) - passthrough is the only sane body; nothing to emulate.
    // A `glGetBoolean` has no VulkanMod counterpart (it overwrites `glIsEnabled`
    // but not this one), so the bridge derives it from `glIsEnabled` rather than
    // calling a native body with a null function table.
    public static boolean glIsEnabledPassthrough(int cap) { return org.lwjgl.opengl.GL11.glIsEnabled(cap); }
    public static int glGetIntegerPassthrough(int pname) { return org.lwjgl.opengl.GL11.glGetInteger(pname); }
    public static int glGetErrorPassthrough() { return org.lwjgl.opengl.GL11.glGetError(); }
    public static boolean glGetBooleanDerived(int pname) {
        // Only GL_CULL_FACE (0x0B44) and GL_DEPTH_TEST (0x0B71) are enable states a
        // mod asks for this way, and VulkanMod's `glIsEnabled` covers both.
        if (pname == 0x0B44 || pname == 0x0B71) {
            return org.lwjgl.opengl.GL11.glIsEnabled(pname);
        }
        hint("GL11.glGetBoolean(" + pname + ")");
        return false;
    }
    public static void glCullFacePassthrough(int mode) { org.lwjgl.opengl.GL11.glCullFace(mode); }
    public static void glDepthMaskPassthrough(boolean flag) { org.lwjgl.opengl.GL11.glDepthMask(flag); }
    public static void glViewportPassthrough(int x, int y, int width, int height) {
        org.lwjgl.opengl.GL11.glViewport(x, y, width, height);
    }
    public static void glClearColorPassthrough(float red, float green, float blue, float alpha) {
        org.lwjgl.opengl.GL11.glClearColor(red, green, blue, alpha);
    }
    /** VulkanMod has no read-back path at all; a zeroed rectangle is the neutral answer. */
    public static void glReadPixelsNeutral(int x, int y, int width, int height, int format, int type,
                                           java.nio.IntBuffer pixels) {
        hint("GL11.glReadPixels(" + format + "/" + type + " " + width + "x" + height + ")");
        if (pixels == null) return;
        for (int i = pixels.position(); i < pixels.limit(); i++) pixels.put(i, 0);
    }

    /** LWJGL's array overload, which is what {@code DiagramScreen} calls. */
    public static void glReadPixelsNeutral(int x, int y, int width, int height, int format, int type,
                                           int[] pixels) {
        hint("GL11.glReadPixels(int[] " + format + "/" + type + " " + width + "x" + height + ")");
        if (pixels == null) return;
        java.util.Arrays.fill(pixels, 0);
    }
    private static final java.util.Set<String> HINT_LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Marker line for the bridge's own progress. Findings from the client log are
     * the only evidence this project accepts, so each stage that was previously a
     * crash point says out loud that it ran.
     */
    public static void trace(String message) {
        if (TRACE_LOGGED.add(message)) {
            System.out.println("[veil_gl_bridge] " + message);
        }
    }
    private static final java.util.Set<String> TRACE_LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ---- breadcrumbs: name the call the JVM died on ----------------------
    //
    // The 0.5.2 client log stops on the last line the bridge itself printed and
    // then only shows `C [lwjgl_opengl.dll+0xe5f5]`. A native fault leaves no
    // Java stack in the log - the frames that would name the offending call go
    // to hs_err_pid*.log, which is exactly the blindness that made 0.4.1-0.4.4
    // move the crash one call site at a time. So every guarded call records
    // itself in a small ring buffer and a daemon thread keeps the tail of that
    // buffer in `veil-gl-bridge-last-calls.log` in the game directory, which
    // survives a native crash.
    //
    // Recording is a volatile write and an increment: the description is a
    // constant baked into the generated handler, so nothing is allocated per
    // frame and the hot path stays a couple of nanoseconds.
    public static final String BREADCRUMB_FILE = "veil-gl-bridge-last-calls.log";
    private static final int BREADCRUMB_SLOTS = 128;
    private static final String[] BREADCRUMBS = new String[BREADCRUMB_SLOTS];
    private static final java.util.concurrent.atomic.AtomicLong BREADCRUMB_COUNT =
            new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong BREADCRUMB_FLUSHED =
            new java.util.concurrent.atomic.AtomicLong(-1);

    /**
     * Records one handled GL call. Called from every generated guard handler.
     *
     * <p>0.6.5 proved that the file alone is not enough. Its client log ends at
     * {@code VeilRenderer.resize done} and then shows the native fault with no
     * hint and no new line, so the crash is a guarded call whose name was written
     * only to {@code veil-gl-bridge-last-calls.log} - a file the report never
     * contains. The ring buffer therefore also prints, synchronously, every time
     * the *same* call was not already the last one printed. A resize storm or a
     * per-frame bind repeats itself and stays silent; the run of calls that
     * leads into the crash is written to stdout, so the ordinary log names it.
     */
    public static void crumb(String what) {
        long n = BREADCRUMB_COUNT.incrementAndGet();
        BREADCRUMBS[(int) (n & (BREADCRUMB_SLOTS - 1))] = what;
        if (!what.equals(LAST_LOGGED)) {
            LAST_LOGGED = what;
            System.out.println("[veil_gl_bridge] call: " + what);
        }
        arm();
    }

    /** The call printed last; consecutive repeats are not reprinted. */
    private static volatile String LAST_LOGGED;

    /**
     * Frame counter for the render loop. A native crash leaves no trace beyond the
     * last line the JVM printed, so the log has to say whether the client reached
     * frame 1, 2 or 300 - and this line is printed once per frame, before any of
     * the frame's GL work happens.
     */
    private static final java.util.concurrent.atomic.AtomicLong FRAME =
            new java.util.concurrent.atomic.AtomicLong();

    public static void frame(String marker) {
        long n = FRAME.incrementAndGet();
        System.out.println("[veil_gl_bridge] frame " + n + ": " + marker);
    }

    // ---- flicker probe (0.7.17): the render-path census ----------------------
    //
    // The screen flicker is the first wall that is visible rather than fatal.
    // The client reaches the menu internally, but the window keeps showing the
    // loading screen with a constant brightness pulse (user reports
    // 2026-12-23: "мерцает яркость/цвета", "постоянно, много раз в секунду",
    // "он даже меню не грузит а просто экран загрузки", and decisive for
    // attribution - "до моста не мерцало"). The existing log cannot show a
    // per-frame actor, because crumb()/now() suppress consecutive repeats: a
    // loop that repeats exactly prints once and then stays silent, so a
    // swapchain-recreate-per-frame or a bind-per-frame would leave no trace.
    //
    // The census below therefore counts EVERY event without suppression, keeps
    // one caller sample per key per second, and prints a single summary line
    // once per second:
    //
    //   [veil_gl_bridge] flicker 1s: mc.runTick=60 vkfb.bindFramebuffer=60 ...
    //       | callers: vkfb.bindFramebuffer<-IrisGunPostShader.render <- ...
    //
    // One run sitting on the flickering screen names the per-frame actor. This
    // is a diagnostic layer only: it changes no behaviour anywhere.

    private static final java.util.LinkedHashMap<String, int[]> FLICKER_COUNTS =
            new java.util.LinkedHashMap<String, int[]>();
    private static final java.util.LinkedHashMap<String, String> FLICKER_CALLERS =
            new java.util.LinkedHashMap<String, String>();
    private static final java.util.LinkedHashMap<String, java.util.LinkedHashSet<String>> FLICKER_SAMPLES =
            new java.util.LinkedHashMap<String, java.util.LinkedHashSet<String>>();
    private static volatile long flickerWindowStart = System.currentTimeMillis();

    /** Count one render-path event. Prints the accumulated census once a second. */
    public static void census(String key) {
        boolean flush = false;
        synchronized (FLICKER_COUNTS) {
            int[] slot = FLICKER_COUNTS.get(key);
            if (slot == null) {
                FLICKER_COUNTS.put(key, new int[] {1});
                FLICKER_CALLERS.put(key, censusCallerSample());
            } else {
                slot[0]++;
            }
            long nowMs = System.currentTimeMillis();
            if (nowMs - flickerWindowStart >= 1000L) {
                flickerWindowStart = nowMs;
                flush = true;
            }
        }
        if (flush) {
            flushCensus();
        }
    }

    /**
     * Sample a changing value (field reads, argument identities) into the same
     * one-second window as {@link #census}. Only the first few DISTINCT values
     * of a window are kept: an alternating swapchain image index or a
     * framebuffer identity that switches between two targets shows up as two
     * entries, a stable value as one.
     */
    public static void censusValue(String key, String value) {
        boolean flush = false;
        synchronized (FLICKER_SAMPLES) {
            if (value == null || value.length() == 0) {
                value = "?";
            }
            java.util.LinkedHashSet<String> set = FLICKER_SAMPLES.get(key);
            if (set == null) {
                set = new java.util.LinkedHashSet<String>();
                FLICKER_SAMPLES.put(key, set);
            }
            if (set.size() < 8) {
                set.add(value);
            }
            long nowMs = System.currentTimeMillis();
            if (nowMs - flickerWindowStart >= 1000L) {
                flickerWindowStart = nowMs;
                flush = true;
            }
        }
        if (flush) {
            flushCensus();
        }
    }

    private static final java.util.Map<String, java.lang.reflect.Field> CENSUS_FIELDS =
            new java.util.HashMap<String, java.lang.reflect.Field>();
    private static final java.util.Set<String> CENSUS_FIELD_FAILS =
            new java.util.HashSet<String>();

    /**
     * Reflection read for probes, cached per field with a one-shot failure
     * memory. {@code instance == null} reads a static field. Returns null when
     * the field does not exist in the installed build - a probe that samples a
     * renamed field must degrade silently, never crash the launch.
     */
    public static String readField(String holderClass, String fieldName, Object instance) {
        String cacheKey = holderClass + '#' + fieldName;
        try {
            java.lang.reflect.Field f = CENSUS_FIELDS.get(cacheKey);
            if (f == null) {
                if (CENSUS_FIELD_FAILS.contains(cacheKey)) {
                    return null;
                }
                Class<?> holder = Class.forName(holderClass, false, VeilGlShim.class.getClassLoader());
                f = holder.getDeclaredField(fieldName);
                f.setAccessible(true);
                CENSUS_FIELDS.put(cacheKey, f);
            }
            Object v = f.get(instance);
            if (v == null) {
                return "null";
            }
            if (v instanceof Boolean || v instanceof Number || v instanceof Character || v instanceof String) {
                return String.valueOf(v);
            }
            return ident(v);
        } catch (Throwable bad) {
            CENSUS_FIELD_FAILS.add(cacheKey);
            return null;
        }
    }

    /** Stable short identity for a live object: SimpleName@identityHash. */
    public static String ident(Object o) {
        if (o == null) {
            return "null";
        }
        String cn = o.getClass().getSimpleName();
        return cn + "@" + Integer.toHexString(System.identityHashCode(o));
    }

    /** Up to three frames of the first caller of a key inside a census window. */
    private static String censusCallerSample() {
        try {
            StackTraceElement[] frames = Thread.currentThread().getStackTrace();
            StringBuilder sb = new StringBuilder();
            int taken = 0;
            for (StackTraceElement f : frames) {
                String cls = f.getClassName();
                if (cls.equals("java.lang.Thread") || cls.startsWith("veilbridge.")) {
                    continue;
                }
                if (taken > 0) {
                    sb.append(" <- ");
                }
                sb.append(cls.substring(cls.lastIndexOf('.') + 1)).append('.').append(f.getMethodName());
                if (++taken >= 3) {
                    break;
                }
            }
            return sb.length() == 0 ? "?" : sb.toString();
        } catch (Throwable ignored) {
            return "?";
        }
    }

    private static void flushCensus() {
        java.util.List<String> keys;
        java.util.List<int[]> counts;
        java.util.List<String> callers;
        synchronized (FLICKER_COUNTS) {
            keys = new java.util.ArrayList<String>(FLICKER_COUNTS.keySet());
            counts = new java.util.ArrayList<int[]>(FLICKER_COUNTS.values());
            callers = new java.util.ArrayList<String>();
            for (String k : keys) {
                callers.add(FLICKER_CALLERS.get(k));
            }
            FLICKER_COUNTS.clear();
            FLICKER_CALLERS.clear();
        }
        if (keys.isEmpty()) {
            return;
        }
        // Sort by count, descending, so the per-frame actors read first.
        java.util.List<Integer> order = new java.util.ArrayList<Integer>();
        for (int i = 0; i < keys.size(); i++) {
            order.add(Integer.valueOf(i));
        }
        order.sort((a, b) -> Integer.compare(counts.get(b.intValue())[0], counts.get(a.intValue())[0]));
        StringBuilder line = new StringBuilder("[veil_gl_bridge] flicker 1s:");
        StringBuilder who = new StringBuilder();
        for (Integer idx : order) {
            int i = idx.intValue();
            line.append(' ').append(keys.get(i)).append('=').append(counts.get(i)[0]);
            String c = callers.get(i);
            if (c != null && c.length() > 0 && !"?".equals(c)) {
                if (who.length() > 0) {
                    who.append("; ");
                }
                who.append(keys.get(i)).append("<-").append(c);
            }
        }
        if (who.length() > 0) {
            line.append(" | callers: ").append(who);
        }
        System.out.println(line);
        StringBuilder vals = new StringBuilder("[veil_gl_bridge] flicker vals:");
        synchronized (FLICKER_SAMPLES) {
            for (java.util.Map.Entry<String, java.util.LinkedHashSet<String>> e : FLICKER_SAMPLES.entrySet()) {
                vals.append(' ').append(e.getKey()).append("=[")
                        .append(String.join(",", e.getValue())).append(']');
            }
            FLICKER_SAMPLES.clear();
        }
        if (vals.length() > "[veil_gl_bridge] flicker vals:".length()) {
            System.out.println(vals);
        }
    }

    private static volatile boolean armed;

    private static synchronized void arm() {
        if (armed) {
            return;
        }
        armed = true;
        Thread watcher = new Thread(VeilGlShim::breadcrumbLoop, "veil-gl-bridge-breadcrumbs");
        watcher.setDaemon(true);
        watcher.start();
    }

    /**
     * Keeps the last calls on disk without touching the render thread. The file
     * is rewritten only when new calls arrived, at most a few times a second, so
     * a crash found in the next log can be read back without asking for an
     * hs_err dump.
     */
    private static void breadcrumbLoop() {
        while (true) {
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                return;
            }
            long seen = BREADCRUMB_COUNT.get();
            if (seen == BREADCRUMB_FLUSHED.get()) {
                continue;
            }
            BREADCRUMB_FLUSHED.set(seen);
            StringBuilder out = new StringBuilder(4096);
            out.append("veil_gl_bridge: last guarded Veil GL calls, oldest first\n");
            for (int i = 0; i < BREADCRUMB_SLOTS; i++) {
                String crumb = BREADCRUMBS[(int) ((seen - BREADCRUMB_SLOTS + 1 + i) & (BREADCRUMB_SLOTS - 1))];
                if (crumb != null) {
                    out.append("  ").append(crumb).append('\n');
                }
            }
            try (java.io.Writer writer = new java.io.OutputStreamWriter(
                    new java.io.FileOutputStream(BREADCRUMB_FILE), java.nio.charset.StandardCharsets.UTF_8)) {
                writer.write(out.toString());
            } catch (Throwable ignored) {
                // A read-only game directory is not a reason to break rendering.
            }
        }
    }

    /**
     * Pixel upload into a cube-map face, used by {@code DynamicCubemapTexture}
     * (sky and other Veil cubemaps). VulkanMod binds and stores cube maps under
     * their own target, so the call goes through unchanged; only the target check
     * from the 2D path is skipped. Logged once per target so the log shows whether
     * cube-map uploads were exercised.
     */
    public static void glTexSubImage2DAny(int target, int level, int xOffset, int yOffset, int width, int height,
                                          int format, int type, java.nio.ByteBuffer pixels) {
        trace("glTexSubImage2D target=" + target + " format=" + format + " type=" + type
                + " size=" + width + "x" + height);
        VkGlTexture.texSubImage2D(target, level, xOffset, yOffset,
                safeW(width), safeH(height), format, type, pixels);
    }

    /**
     * Guard-layer entry for vanilla's {@code GlStateManager._texImage2D} with an
     * integer buffer. Veil allocates its five dynamic buffers this way
     * ({@code DynamicBuffer.init/resize}) with type 5125, which VulkanMod's
     * format switch cannot map; the texture is allocated as RGBA8 so the
     * framebuffers stay complete and the integer contents are lost, by design.
     */
    public static void glTexImage2DIntBuffer(int target, int level, int internalFormat, int width, int height,
                                             int border, int format, int type, java.nio.IntBuffer pixels) {
        census("texImage2D.rgba8fallback");
        warnUploadOnce("GlStateManager._texImage2D", internalFormat, format, type, width, height);
        // The three uploads in every log share size and pixel type and differ only
        // in the format triple, so the triple alone cannot say which buffer is
        // being reallocated - and only one of them can be allocated as RGBA8
        // without breaking its consumer. Name level and target too, so the next
        // log separates a mip chain from three distinct buffers.
        trace("_texImage2D level=" + level + " target=" + target + " internal=" + internalFormat
                + " format=" + format + " type=" + type + " border=" + border
                + " size=" + width + "x" + height + " pixels=" + describe(pixels));
        VkGlTexture.texImage2D(target == 0x0DE1 ? target : 0x0DE1, level, GL_RGBA,
                safeW(width), safeH(height), border, GL_RGBA, GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
    }

    /**
     * Internal formats that belong on a depth/stencil attachment rather than a
     * colour one, including the ones VulkanMod cannot name.
     */
    private static final java.util.Set<Integer> DEPTH_STENCIL_INTERNAL = java.util.Set.of(
            0x1902, // GL_DEPTH_COMPONENT
            0x81A5, // GL_DEPTH_COMPONENT16
            0x81A6, // GL_DEPTH_COMPONENT24
            0x8CAC, // GL_DEPTH_COMPONENT32F
            0x84F9, // GL_DEPTH_STENCIL
            0x88F0, // GL_DEPTH24_STENCIL8
            0x8CAD, // GL_DEPTH32F_STENCIL8 - the one in the 0.7.5 crash
            0x8D48, // GL_STENCIL_INDEX8
            0x1901); // GL_STENCIL_INDEX

    /**
     * Answers a depth/stencil allocation VulkanMod would throw on, and keeps
     * depth attachments inside the one format VulkanMod actually understands.
     *
     * <p>0.7.5's log ends in {@code IllegalStateException: Unexpected format:
     * 36013} from {@code GlUtil.vulkanFormat}, reached from
     * {@code RenderTarget.createBuffers} through
     * {@code GlStateManager._texImage2D}. The source of that method (branch
     * {@code 1.21}, re-read rather than inferred) is two switches with no default
     * for anything but a short list: {@code RGBA}/{@code RGBA8}/{@code BGRA}, and
     * <em>only</em> {@code GL_DEPTH_COMPONENT}, {@code GL_DEPTH_COMPONENT24} and
     * {@code GL_DEPTH_COMPONENT32F} for depth. Every packed depth-stencil format -
     * {@code 36013} = {@code GL_DEPTH32F_STENCIL8} above all - falls into
     * {@code default -> throw}. That is not a missing case in VulkanMod: this
     * backend has no stencil emulation at all, so there is nothing to map to.
     *
     * <p>So a depth-stencil request is answered as {@code GL_DEPTH_COMPONENT} with
     * {@code GL_FLOAT}. Unlike the RGBA8 fallback that {@link #glTexImage2DIntBuffer}
     * uses for dynamic buffers, this keeps the attachment a depth attachment, so
     * the Vulkan render pass still finds the depth it expects; only the stencil is
     * gone, and it was never there. A request that is already one of the three
     * formats VulkanMod maps is left completely alone.
     *
     * @return {@code true} when the call was answered here and the vanilla body
     *         must be skipped, {@code false} to let VulkanMod handle it as usual
     */
    public static boolean substituteUnmappableTexImage(String site, int target, int level,
                                                       int internalFormat, int width, int height,
                                                       int border, int format, int type) {
        if (!DEPTH_STENCIL_INTERNAL.contains(internalFormat)) return false;
        boolean mapped = internalFormat == 0x1902 || internalFormat == 0x81A6
                || internalFormat == 0x8CAC;
        if (mapped) return false;
        census("subst.texImage2D");
        int fallback = 0x1902;  // GL_DEPTH_COMPONENT - the first case in both switches
        int fallbackType = 0x1406; // GL_FLOAT - the type VulkanMod's depth branch expects
        if (NOTED_NEUTRAL.add("unmappable:" + internalFormat + ":" + format)) {
            System.out.println("[veil_gl_bridge] " + site + ": internal=" + internalFormat
                    + " format=" + format + " type=" + type
                    + " is a packed depth-stencil format, and VulkanMod's"
                    + " GlUtil.vulkanFormat lists only GL_DEPTH_COMPONENT,"
                    + " GL_DEPTH_COMPONENT24 and GL_DEPTH_COMPONENT32F - everything else"
                    + " throws (0.7.5 died on 36013 = GL_DEPTH32F_STENCIL8). This call is"
                    + " answered as internal=" + fallback + " (GL_DEPTH_COMPONENT) with"
                    + " type=" + fallbackType + " (GL_FLOAT) so the attachment stays a depth"
                    + " attachment and the target stays complete; the stencil is dropped"
                    + " because this backend has no stencil emulation. " + width + "x" + height
                    + " -> " + safeW(width) + "x" + safeH(height));
        }
        VkGlTexture.texImage2D(target == 0x0DE1 ? target : 0x0DE1, level, fallback,
                safeW(width), safeH(height), border, fallback, fallbackType,
                (java.nio.ByteBuffer) null);
        return true;
    }

    /**
     * Attachment points VulkanMod's {@code VkGlFramebuffer.framebufferTexture2D}
     * accepts. Everything else throws {@code UnsupportedOperationException} - see
     * {@link #substituteDepthAttachment}.
     */
    private static final int GL_COLOR_ATTACHMENT0 = 0x8CE0;        // 36064
    private static final int GL_DEPTH_ATTACHMENT = 0x8D00;         // 36096
    private static final int GL_DEPTH_STENCIL_ATTACHMENT = 0x821A; // 33306 - the one in the crash
    private static final int GL_STENCIL_ATTACHMENT = 0x8D20;       // 36128

    /**
     * Answers the depth-stencil attach that VulkanMod refuses, with the depth
     * attach it accepts.
     *
     * <p>With the {@code 36013} allocation substituted (see
     * {@link #substituteUnmappableTexImage}) the next line of vanilla's
     * {@code RenderTarget.createBuffers} is
     * {@code GlStateManager._glFramebufferTexture2D}. VulkanMod
     * {@code @Overwrite}s that method with a straight delegate to
     * {@code VkGlFramebuffer.framebufferTexture2D}, whose whole body is
     *
     * <pre>
     *   if (attachment != 36064 &amp;&amp; attachment != 36096) throw new UnsupportedOperationException();
     *   if (textureTarget != 3553)                        throw new UnsupportedOperationException();
     *   if (level != 0)                                   throw new UnsupportedOperationException();
     * </pre>
     *
     * <p>Vanilla asks for {@code GL_DEPTH_STENCIL_ATTACHMENT} (33306) exactly when
     * {@code stencilEnabled} is set - the ponder-backed UI target again - and
     * VulkanMod has no depth-stencil attachment point at all, because its render
     * pass carries a depth attachment and no stencil. So the stencil attachment
     * point becomes the depth one; the attachment is there, only under the name
     * this backend knows.
     *
     * @return {@code true} when the attach was performed here and the vanilla body
     *         must be skipped, {@code false} to let VulkanMod handle it as usual
     */
    public static boolean substituteDepthAttachment(String site, int target, int attachment,
                                                    int textureTarget, int texture, int level) {
        // Only the depth/stencil attachment points are redirected. Any other
        // unknown attachment keeps VulkanMod's own UnsupportedOperationException:
        // it is not a stencil problem, and answering it with a depth attach would
        // silently put an image where the render pass does not expect it.
        if (attachment != GL_DEPTH_STENCIL_ATTACHMENT && attachment != GL_STENCIL_ATTACHMENT) {
            return false;
        }
        census("subst.depthAttach");
        if (NOTED_NEUTRAL.add("attach:" + attachment)) {
            System.out.println("[veil_gl_bridge] " + site + ": attachment=" + attachment
                    + " is not one of the two VulkanMod knows (36064 GL_COLOR_ATTACHMENT0,"
                    + " 36096 GL_DEPTH_ATTACHMENT) and VkGlFramebuffer.framebufferTexture2D"
                    + " throws UnsupportedOperationException on it. Vanilla asks for 33306"
                    + " (GL_DEPTH_STENCIL_ATTACHMENT) whenever RenderTarget.stencilEnabled is"
                    + " set, and this backend has a depth attachment but no stencil one, so"
                    + " the texture is attached at 36096 (GL_DEPTH_ATTACHMENT) instead."
                    + " texture=" + texture + " level=" + level);
        }
        VkGlFramebuffer.framebufferTexture2D(target, GL_DEPTH_ATTACHMENT, textureTarget, texture,
                level);
        return true;
    }

    /**
     * Guard-layer entry for vanilla's {@code GlStateManager._texSubImage2D} with a
     * raw pointer, i.e. {@code DynamicCubemapTexture.upload}. VulkanMod ignores
     * the pointer when the buffer is null, which is what Veil passes.
     */
    public static void glTexSubImage2DLong(int target, int level, int xOffset, int yOffset, int width, int height,
                                           int format, int type, long pixels) {
        trace("GlStateManager._texSubImage2D target=" + target + " format=" + format + " type=" + type
                + " size=" + width + "x" + height);
        VkGlTexture.texSubImage2D(target, level, xOffset, yOffset,
                safeW(width), safeH(height), format, type, pixels);
    }

    // ---- overloads the guard layer needs: same semantics, different descriptors
    public static void glGenTextures(int count, IntBuffer ids) {
        Objects.requireNonNull(ids);
        for (int i = 0; i < count && ids.position() + i < ids.limit(); i++) {
            ids.put(ids.position() + i, VkGlTexture.genTextureId());
        }
    }
    public static int glGenFramebuffers() { return VkGlFramebuffer.genFramebufferId(); }
    public static void glGenFramebuffers(int count, IntBuffer ids) { glGenFramebuffers(ids); }
    public static int glGenBuffers() { return VkGlBuffer.glGenBuffers(); }
    public static int glGenRenderbuffers() { return net.vulkanmod.gl.VkGlRenderbuffer.genId(); }
    public static int glGenRenderbuffers(int count) { return glGenRenderbuffer(); }
    public static void glDeleteRenderbuffers(int id) { net.vulkanmod.gl.VkGlRenderbuffer.deleteRenderbuffer(id); }

    /**
     * Variants for vanilla's {@code GlStateManager._texParameter}, which takes the
     * target like the GL call but must not be confused with it. Named `...State`
     * rather than `...2D` because a two-argument version collided with the
     * three-argument GL form and broke the first 0.5.0 build.
     */
    public static void glTexParameteriState(int target, int pname, int param) {
        glTexParameteri(target, pname, param);
    }
    public static void glTexParameterfState(int target, int pname, float param) {
        glTexParameteri(target, pname, (int) param);
    }

    /** {@code glTexParameterf} has no VulkanMod entry point of its own. */
    /** Vanilla's `GlStateManager._bindTexture` carries no GL target. */
    public static void glBindTexture2DState(int texture) { VkGlTexture.bindTexture(texture); }

    public static void glTexParameterf(int target, int pname, float param) {
        glTexParameteri(target, pname, (int) param);
    }

    /** Buffer shape, never its contents: a descriptor can be huge, a summary cannot. */
    private static String describe(java.nio.IntBuffer pixels) {
        return pixels == null ? "null" : "IntBuffer[remaining=" + pixels.remaining() + "]";
    }

    private static void requireTexture2D(int target, String entry) {
        // 0x0DE1 is GL_TEXTURE_2D; the constant is inlined so this class does not
        // link against lwjgl-opengl, which is absent on a Vulkan window anyway.
        if (target != 0x0DE1) throw unsupported(entry, "target " + target);
    }

    // ---- startup diagnostics: prove the mod is loaded and the guards are in ---
    //
    // 0.6.7 shipped a render-thread watchdog that was never started, and the log
    // showed no `frame loop reached` line, so the client died before the first
    // frame - but that could only be learned *after* the fact, by noticing an
    // absence. An absence is bad evidence: it looks identical to "the mixin did
    // not apply", "the class never loaded", or "this build was not installed".
    //
    // So the bridge now announces itself once at class load, with the version and
    // the revision, and counts its mixin configs. Anything missing from the log is
    // then a fact about the run rather than about the reporting.
    public static final String VERSION = "0.7.19-experimental";

    static {
        System.out.println("[veil_gl_bridge] loaded: " + VERSION
                + " (configs: veilbridge.mixins.json, .guard, veil.guard, .sable.guard, .pack.guard)");
        try {
            announceMixins();
        } catch (Throwable ignored) {
            // Diagnostics must never be the reason a launch fails.
        }
    }

    /**
     * Prints which of the bridge's mixin configs Mixin actually found, by
     * looking for the classes those configs name. Called once per class load of
     * the mod, before Minecraft's own classes are touched.
     */
    public static void announceMixins() {
        String[] markers = {
                "veilbridge.veil.VbVeilRenderer",
                "veilbridge.veil.VbVeilResizeTail",
                "veilbridge.veil.VbGlStateManagerRenderbuffer",
                "veilbridge.guard.VbGuard_foundry_veil_api_client_render_VeilRenderSystem",
                "foundry.veil.guard.VbGuard_foundry_veil_mixin_performance_client_PerformanceRenderTargetMixin",
                "dev.ryanhcode.sable.guard.VbGuard_dev_ryanhcode_sable_mixin_sublevel_render_fancy_ProgramMixin",
                "veilbridge.pack.guard.VbPack_aeronautics_ClientBalloonEffectRenderer_renderBalloonEffects",
                "veilbridge.veil.VbGlStateManagerTexImage2D",
                "veilbridge.veil.VbRenderTargetResizeMarkers",
                "veilbridge.veil.VbMinecraftResizeMarkers",
                "veilbridge.veil.VbVkGlBufferTargets",
                "veilbridge.veil.VbGlBufferBindingTargets",
                "veilbridge.veil.VbGl15BufferSubData",
                "veilbridge.veil.VbGl20ProgramSurface",
                "veilbridge.veil.VbGlNoCapsProbe",
                "veilbridge.veil.VbGlVertexArraySurface",
                "veilbridge.veil.VbGlVertexAttribSurface",
                "veilbridge.veil.VbGlVertexAttribDivisor",
                "veilbridge.veil.VbGl15BufferDataSurface",
                "veilbridge.veil.VbGl15BufferRawSurface",
                "veilbridge.veil.VbGl30BufferMapRange",
                "veilbridge.veil.VbVkRendererProbe",
                "veilbridge.veil.VbVkFramebufferProbe",
                "veilbridge.veil.VbLoadingOverlayProbe",
                "veilbridge.veil.VbGameLoopProbe",
                "veilbridge.veil.VbVkPresentProbe",
                "veilbridge.veil.VbDrawUtilProbe",
                "veilbridge.veil.VbMainPassProbe",
        };
        StringBuilder line = new StringBuilder("[veil_gl_bridge] mixin classes present:");
        for (String marker : markers) {
            boolean present;
            try {
                Class.forName(marker, false, VeilGlShim.class.getClassLoader());
                present = true;
            } catch (Throwable missing) {
                present = false;
            }
            line.append(' ').append(marker.substring(marker.lastIndexOf('.') + 1))
                    .append('=').append(present ? "yes" : "NO");
        }
        System.out.println(line);
    }

    // ---- the death point: the last call the bridge saw before a native fault ---
    //
    // A native fault leaves no Java frame, so the log ends at the last line the
    // JVM managed to print. `crumb` suppresses a repeat of the previous call, which
    // is exactly wrong for this purpose: the call the client died in is very often
    // a repeat of the previous one (the same texture upload, the same bind), and
    // suppressing it makes the log end one call *early*.
    //
    // `now` is the same record without that suppression. It is printed at the few
    // places that bracket the crash window, so the log's last line is the call
    // that was in flight when the JVM died.
    // ---- the live VeilRenderer and the post-resize rebuild -------------------
    //
    // Two problems solved in one place, because a mixin may not hold a static
    // field another mixin can reach: `VeilRenderer` has no static accessor in
    // 4.3.2, so the instance is captured here by a constructor inject, and the
    // rebuild calls that follow `resize` are named here rather than inside a
    // mixin helper (Mixin merges helpers into the target class, which is how
    // `create_flight_control` aborted a launch in this very log with
    // "contains non-private static method").
    private static volatile Object RENDERER;

    public static void setRenderer(Object renderer) { RENDERER = renderer; }

    public static Object renderer() { return RENDERER; }

    /**
     * Names each step of the rebuild that runs after {@code VeilRenderer.resize}
     * returns: the framebuffer manager, the post-processing manager and the
     * dynamic buffer manager, then calls the two resize entry points that exist.
     *
     * <p>Every line is printed before the step it describes, so if the JVM dies
     * natively inside one of them the log ends with the name of that step instead
     * of with `resize done` and nothing else.
     */
    public static void resizeTail(int width, int height) {
        now("resize returned; entering the post-resize rebuild");
        Object owner = RENDERER;
        if (owner == null) {
            now("no VeilRenderer instance captured; the rebuild cannot be traced");
            return;
        }
        step(owner, "getFramebufferManager", "FramebufferManager.resizeFramebuffers", width, height);
        // `PostProcessingManager` has no resize entry point in 4.3.2 (0.6.8 proved
        // it: NoSuchMethodException), so its step was pure noise here. What the
        // tail needs now is the stack it is running under: every mark so far says
        // *what* ran, and the fault needs *who called it*.
        stack("post-resize rebuild reached its end");
    }

    private static void step(Object owner, String getter, String label, int width, int height) {
        now("about to call " + owner.getClass().getSimpleName() + "." + getter + "()");
        Object manager;
        try {
            manager = owner.getClass().getMethod(getter).invoke(owner);
        } catch (NoSuchMethodException gone) {
            now(getter + " does not exist in this Veil; nothing to trace there");
            return;
        } catch (Throwable problem) {
            now(getter + " threw " + problem.getClass().getName());
            return;
        }
        now(label + " = " + (manager == null ? "null" : "present"));
        if (manager == null) return;
        now("about to call " + label + ".resize(" + width + ", " + height + ")");
        try {
            manager.getClass().getMethod("resize", int.class, int.class).invoke(manager, width, height);
            now(label + ".resize returned");
        } catch (NoSuchMethodException gone) {
            try {
                manager.getClass().getMethod("resizeFramebuffers", int.class, int.class)
                        .invoke(manager, width, height);
                now(label + ".resizeFramebuffers returned");
            } catch (Throwable problem) {
                now(label + " has no resize entry point (" + problem.getClass().getSimpleName() + ")");
            }
        } catch (Throwable problem) {
            Throwable cause = problem.getCause() == null ? problem : problem.getCause();
            now(label + ".resize threw " + cause.getClass().getName() + ": " + cause.getMessage());
        }
    }

    // ---- where the thread actually is, not where we guessed ------------------
    //
    // Every log from 0.6.4 to 0.6.8 ends the same way: the rebuild marks print,
    // then `EXCEPTION_ACCESS_VIOLATION (0xc0000005)` in `lwjgl_opengl.dll` at
    // `+0xe5f5`, with **no Java frame at all** - and `+0xe5f5` is byte-identical
    // across five runs, so it is one fixed native entry point, not a wild pointer.
    //
    // The rebuild trace proved the crash is *after* `VeilRenderer.resize` and
    // *after* the framebuffer manager, yet every marker in the resize path ran,
    // and a scan of the whole Veil jar shows only five GL calls that neither
    // VulkanMod overwrites nor the guard layer covers. None of them is on the
    // reboot path. So naming the next candidate by reading code is exhausted:
    // the remaining evidence has to come from the stack.
    //
    // `stack()` prints the *Java* frames of the calling thread. If the fault is
    // a native call made from Java, that printout names the method that made it,
    // which is the one fact every log so far has been missing.

    /** Prints the current Java stack, innermost first, from the render thread. */
    public static void stack(String why) {
        now("stack at " + why);
        StackTraceElement[] frames = Thread.currentThread().getStackTrace();
        int shown = 0;
        for (StackTraceElement frame : frames) {
            String cls = frame.getClassName();
            if (cls.startsWith("java.lang.Thread") || cls.startsWith("veilbridge.VeilGlShim.stack")) {
                continue;
            }
            System.out.println("[veil_gl_bridge]   at " + cls + "." + frame.getMethodName()
                    + "(" + frame.getFileName() + ":" + frame.getLineNumber() + ")");
            if (++shown >= 24) {
                break;
            }
        }
    }

    /**
     * Records the caller of a guarded entry point at the moment it is about to
     * run a native call, so a fault inside that call names its Java caller.
     *
     * <p>Called from the markers, never from the per-call guard path: keeping the
     * stack walk out of the hot path is the reason `crumb` stays a volatile write.
     */
    public static void caller(String what) {
        StackTraceElement[] frames = Thread.currentThread().getStackTrace();
        StringBuilder line = new StringBuilder(what).append(" <- ");
        int shown = 0;
        for (StackTraceElement frame : frames) {
            String cls = frame.getClassName();
            if (cls.startsWith("java.lang.Thread") || cls.startsWith("veilbridge.VeilGlShim")) {
                continue;
            }
            if (shown++ > 0) {
                line.append(" < ");
            }
            line.append(cls).append('.').append(frame.getMethodName());
            if (shown >= 4) {
                break;
            }
        }
        now(line.toString());
    }

    public static void now(String what) {
        long n = BREADCRUMB_COUNT.incrementAndGet();
        BREADCRUMBS[(int) (n & (BREADCRUMB_SLOTS - 1))] = what;
        LAST_LOGGED = what;
        System.out.println("[veil_gl_bridge] call: " + what);
        arm();
    }
}
