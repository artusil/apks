package veilbridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.ShortBuffer;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.vulkanmod.gl.VkGlBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * The buffer targets VulkanMod emulates, and the ones it does not.
 *
 * <p>0.7.7 got through the stencil format, the depth attach and both resize
 * chains, then died on the first uniform buffer the client builds:
 *
 * <pre>
 *   java.lang.NoClassDefFoundError: net/vulkanmod/gl/VkGlBuffer
 *     at org.lwjgl.opengl.GL15.glBindBuffer(GL15.java:1310)
 *     at com.sheridan.gcr.client.model.BufferedBoneMeshModel.checkOrCreateUBO(:249)
 *     at com.sheridan.gcr.client.model.BufferedBoneMeshModel.compile(:211)
 *     at com.mojang.blaze3d.systems.RenderSystem.replayQueue(:153)
 * </pre>
 *
 * <p>The {@code NoClassDefFoundError} is a redirect, not a missing class:
 * {@code net.vulkanmod.gl.VkGlBuffer} is in the jar, is identical in size to the
 * pristine 0.5.5 build, and the bridge links against it. VulkanMod's
 * {@code GL15M} replaces {@code GL15.glBindBuffer} with a method whose body is
 *
 * <pre>
 *   try {
 *       Method m = Class.forName("net.vulkanmod.gl.VkGlBuffer", false,
 *               Thread.currentThread().getContextClassLoader())
 *               .getMethod("glBindBuffer", int.class, int.class);
 *       m.setAccessible(true);
 *       m.invoke(null, target, buffer);
 *   } catch (Throwable t) {
 *       VkGlBuffer.glBindBuffer(target, buffer);   // the fallback that faults
 *   }
 * </pre>
 *
 * <p>{@code VkGlBuffer} supports exactly two targets: {@code checkTarget} throws
 * {@code IllegalArgumentException("target %d not supported")} for anything but
 * {@code 35051} ({@code GL_PIXEL_PACK_BUFFER}) and {@code 35052}
 * ({@code GL_PIXEL_UNPACK_BUFFER}). A uniform buffer is {@code 35390}, so the
 * reflective call throws, the {@code catch} takes its direct-call branch, and
 * that branch is resolved by the loader that defined {@code ClassFile} code inside
 * {@code GL15} - the LWJGL layer, which never sees mod classes. Hence "class not
 * found" for a class that is present, printed from inside a {@code catch}, with
 * nothing on the stack naming the refused target.
 *
 * <p>The client itself proves the reflective half works: {@code checkOrCreateUBO}
 * calls {@code glGenBuffers} on the line before the crash, and VulkanMod's
 * {@code glGenBuffers} goes through the same {@code Class.forName}, so the lookup
 * succeeds and the only thing that fails is the target check.
 *
 * <p>So this class owns the target space: the two pixel targets go to VulkanMod
 * unchanged, every other target is kept here as a Java-side buffer whose contents
 * really are stored, mapped and read back. That is what a uniform buffer needs to
 * be sound for its callers - gcr writes with {@code glBufferData}, reads back with
 * {@code glMapBuffer} and submits the block - and it also keeps the class-loading
 * trap unreachable, because {@code VkGlBuffer} is never asked about a target it
 * refuses.
 *
 * <p>0.7.8 proved where the entry point has to be. The first bridge attempt
 * injected into {@code GL15} itself, and the first call died with
 *
 * <pre>
 *   java.lang.IllegalAccessError: class org.lwjgl.opengl.GL15 (in module
 *   org.lwjgl.opengl) cannot access class ...CallbackInfo (in module
 *   org.spongepowered.mixin) because module org.lwjgl.opengl does not read
 *   module org.spongepowered.mixin
 * </pre>
 *
 * <p>{@code GL15} is loaded by the boot layer, and a boot module reads no mod
 * module, so a {@code CallbackInfo} parameter can never be loaded there. The
 * body of an overwrite in that layer may reference nothing outside {@code
 * java.base} - which is exactly why {@code GL15M} speaks to {@code VkGlBuffer}
 * through {@code Class.forName}. So the routing happens one floor lower: every
 * GL15 buffer call already funnels into {@code VkGlBuffer} through
 * {@code GL15M}, {@code VkGlBuffer} is an ordinary mod class where mixin
 * callbacks work, and the bridge mixin there cancels the VulkanMod half for
 * every target VulkanMod refuses and hands it to this class instead. Nothing
 * in the boot layer names a bridge class; nothing here can fault a boot class.
 *
 * <p>The one semantic loss is fidelity to the GPU: these buffers are never
 * uploaded anywhere, because VulkanMod has no path for them. A consumer that
 * expects the data to have reached device memory still needs a real Vulkan path.
 * The data is correct in Java, which is one step further than the crash.
 *
 * <p>0.7.14's test proved the raw half of the same story. The shader family's
 * raw twins were sealed and the game reached {@code Stopping!} for the first
 * time - and the shutdown then died inside
 * {@code Java_org_lwjgl_opengl_GL15C_nglDeleteBuffers__IJ}. VulkanMod's
 * {@code GL15M} patches {@code GL15} only, so the whole gl convenience layer
 * above {@code GL15C}'s natives is open whenever a caller uses the core class
 * directly. The raw entry handlers at the bottom of this class close that for
 * the buffer family: raw pointers in, the same stored-copy semantics out.
 */
public final class VeilGlBufferTargets {
    private VeilGlBufferTargets() {}

    private static final int GL_PIXEL_PACK_BUFFER = 0x88EB;   // 35051
    private static final int GL_PIXEL_UNPACK_BUFFER = 0x88EC; // 35052
    private static final int GL_WRITE_ONLY = 0x88B9;
    private static final int GL_READ_ONLY = 0x88B8;
    private static final int GL_BUFFER_SIZE = 0x8764;
    private static final int GL_BUFFER_USAGE = 0x8765;

    /** A buffer that lives only in this layer. */
    private static final class Local {
        ByteBuffer data;
        /** The target of the last bind, so a bare {@code glBufferData} finds it. */
        int target;
        /** The usage of the last upload, so {@code glGetBufferParameteriv} can answer. */
        int usage;
    }

    /** Buffers VulkanMod refuses, by id. */
    private static final Map<Integer, Local> LOCAL = new ConcurrentHashMap<>();

    /** The buffer bound to each non-pixel target. */
    private static final Map<Integer, Integer> BOUND = new ConcurrentHashMap<>();

    /** Whether VulkanMod can answer this target, and so whether it must be asked. */
    private static boolean vulkanTarget(int target) {
        return target == GL_PIXEL_PACK_BUFFER || target == GL_PIXEL_UNPACK_BUFFER;
    }

    /**
     * Whether this layer owns {@code target}. Everything VulkanMod refuses is
     * local; the two pixel targets are VulkanMod's.
     */
    public static boolean handles(int target) {
        return !vulkanTarget(target);
    }

    private static boolean local(int target) {
        return handles(target);
    }

    /**
     * Marks {@code id} as local. Called from a bind, because VulkanMod hands out
     * the id without being told which target it will be used on: a buffer
     * generated for a uniform block is an ordinary id in VulkanMod's table until
     * the bind says otherwise.
     */
    public static void reserve(int id) {
        if (id != 0) LOCAL.computeIfAbsent(id, ignored -> new Local());
    }

    /**
     * {@code glBindBuffer}. A bind to 0 unbinds; a non-zero id on a target
     * VulkanMod refuses is a local bind.
     */
    public static void bind(int target, int buffer) {
        if (!local(target)) {
            VkGlBuffer.glBindBuffer(target, buffer);
            return;
        }
        if (buffer == 0) {
            BOUND.remove(target);
            return;
        }
        Local local = LOCAL.get(buffer);
        if (local == null) {
            reserve(buffer);
            local = LOCAL.get(buffer);
        }
        local.target = target;
        BOUND.put(target, buffer);
    }

    /** The buffer bound to {@code target}, or 0. */
    private static int bound(int target) {
        Integer id = BOUND.get(target);
        return id == null ? 0 : id;
    }

    /** The local buffer bound to {@code target}, or null. */
    private static Local current(String call, int target) {
        int id = bound(target);
        Local local = id == 0 ? null : LOCAL.get(id);
        if (local == null) {
            noteOnce(call + " with no local buffer bound to target " + target
                    + "; the call has no effect");
        }
        return local;
    }

    /** {@code glBufferData} with a source buffer: the bytes are copied, not referenced. */
    public static void data(int target, ByteBuffer source, int usage) {
        if (!local(target)) {
            VkGlBuffer.glBufferData(target, source, usage);
            return;
        }
        Local local = current("glBufferData(" + target + ")", target);
        if (local == null) return;
        if (source == null) {
            noteOnce("glBufferData(" + target + ", null): the size is unknown, the buffer stays empty");
            return;
        }
        ByteBuffer copy = ByteBuffer.allocateDirect(source.remaining()).order(source.order());
        copy.put(source.duplicate());
        copy.flip();
        local.data = copy;
        local.usage = usage;
    }

    /** {@code glBufferData} with a size only: the storage exists, the contents do not. */
    public static void data(int target, long size, int usage) {
        if (!local(target)) {
            VkGlBuffer.glBufferData(target, size, usage);
            return;
        }
        Local local = current("glBufferData(" + target + ")", target);
        if (local == null) return;
        int bytes = (int) Math.max(0, Math.min(size, Integer.MAX_VALUE));
        local.data = ByteBuffer.allocateDirect(bytes);
        local.usage = usage;
    }

    /**
     * The shared half of every {@code glBufferSubData} overload: {@code writer}
     * receives a view of exactly {@code byteLength} bytes at {@code offset}, on
     * whichever side owns the target. A local target is written in the stored
     * copy; a pixel target is written through {@link VkGlBuffer#glMapBuffer}, so
     * the bytes land in VulkanMod's own buffer instead of being dropped - there
     * is no {@code glBufferSubData} in {@code VkGlBuffer} at all, and the raw
     * LWJGL body would go straight to a GL that is not there.
     */
    public static void subDataView(int target, long offset, int byteLength, Consumer<ByteBuffer> writer) {
        if (!local(target)) {
            pixelWrite(target, offset, byteLength, writer);
            return;
        }
        Local local = current("glBufferSubData(" + target + ")", target);
        if (local == null) return;
        ByteBuffer view = range(local, offset, byteLength);
        if (view == null) return;
        writer.accept(view);
    }

    /** A write into a VulkanMod pixel buffer, through VulkanMod's own map. */
    private static void pixelWrite(int target, long offset, int byteLength, Consumer<ByteBuffer> writer) {
        ByteBuffer mapped;
        try {
            mapped = VkGlBuffer.glMapBuffer(target, GL_WRITE_ONLY);
        } catch (Throwable t) {
            mapped = null;
        }
        if (mapped == null) {
            noteOnce("glBufferSubData(" + target + ") finds no VulkanMod buffer bound; dropped");
            return;
        }
        try {
            ByteBuffer view = mapped.duplicate();
            if (offset < 0 || offset + byteLength > view.capacity()) {
                noteOnce("glBufferSubData(" + target + ") at " + offset + " for " + byteLength
                        + " bytes outside a mapped buffer of " + view.capacity() + " bytes; dropped");
                return;
            }
            view.position((int) offset).limit((int) offset + byteLength);
            writer.accept(view);
        } finally {
            VkGlBuffer.glUnmapBuffer(target);
        }
    }

    /** {@code glBufferSubData} with a {@code ByteBuffer}. */
    public static void subData(int target, long offset, ByteBuffer source) {
        if (source == null) return;
        subDataView(target, offset, source.remaining(), view -> view.put(source.duplicate()));
    }

    /** {@code glBufferSubData} with a {@code ShortBuffer}. */
    public static void subData(int target, long offset, ShortBuffer source) {
        if (source == null) return;
        subDataView(target, offset, source.remaining() * Short.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asShortBuffer().put(source.duplicate()));
    }

    /** {@code glBufferSubData} with an {@code IntBuffer}. */
    public static void subData(int target, long offset, IntBuffer source) {
        if (source == null) return;
        subDataView(target, offset, source.remaining() * Integer.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asIntBuffer().put(source.duplicate()));
    }

    /** {@code glBufferSubData} with a {@code LongBuffer}. */
    public static void subData(int target, long offset, LongBuffer source) {
        if (source == null) return;
        subDataView(target, offset, source.remaining() * Long.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asLongBuffer().put(source.duplicate()));
    }

    /** {@code glBufferSubData} with a {@code FloatBuffer}. */
    public static void subData(int target, long offset, FloatBuffer source) {
        if (source == null) return;
        subDataView(target, offset, source.remaining() * Float.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asFloatBuffer().put(source.duplicate()));
    }

    /** {@code glBufferSubData} with a {@code DoubleBuffer}. */
    public static void subData(int target, long offset, DoubleBuffer source) {
        if (source == null) return;
        subDataView(target, offset, source.remaining() * Double.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asDoubleBuffer().put(source.duplicate()));
    }

    /** {@code glBufferSubData} with a {@code short[]} - the array forms LWJGL uploads in native order. */
    public static void subData(int target, long offset, short[] source) {
        subDataView(target, offset, source.length * Short.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asShortBuffer().put(source));
    }

    /** {@code glBufferSubData} with an {@code int[]} - a uniform block written in place. */
    public static void subData(int target, long offset, int[] source) {
        subDataView(target, offset, source.length * Integer.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asIntBuffer().put(source));
    }

    /** {@code glBufferSubData} with a {@code long[]}. */
    public static void subData(int target, long offset, long[] source) {
        subDataView(target, offset, source.length * Long.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asLongBuffer().put(source));
    }

    /** {@code glBufferSubData} with a {@code float[]}. */
    public static void subData(int target, long offset, float[] source) {
        subDataView(target, offset, source.length * Float.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asFloatBuffer().put(source));
    }

    /** {@code glBufferSubData} with a {@code double[]}. */
    public static void subData(int target, long offset, double[] source) {
        subDataView(target, offset, source.length * Double.BYTES,
                view -> view.order(ByteOrder.nativeOrder()).asDoubleBuffer().put(source));
    }

    /** The slice of a stored buffer that a write covers, or null when it does not fit. */
    private static ByteBuffer range(Local local, long offset, int length) {
        if (local.data == null || offset < 0 || offset + length > local.data.capacity()) {
            noteOnce("glBufferSubData at " + offset + " for " + length + " bytes outside a buffer of "
                    + (local.data == null ? 0 : local.data.capacity()) + " bytes; dropped");
            return null;
        }
        ByteBuffer view = local.data.duplicate();
        view.position((int) offset);
        view.limit((int) offset + length);
        return view;
    }

    /** {@code glMapBuffer}: the stored bytes from position 0, or an empty window when nothing is bound. */
    public static ByteBuffer map(int target, int access) {
        return map(target, access, -1L, null);
    }

    /** {@code glUnmapBuffer}: always true, because nothing is ever in flight. */
    public static boolean unmap(int target) {
        if (!local(target)) return VkGlBuffer.glUnmapBuffer(target);
        return true;
    }

    /**
     * Forgets everything this layer knows about {@code id}: its stored bytes and
     * every binding that names it. Called from the {@code VkGlBuffer} delete
     * hook, which then lets VulkanMod's own delete run for the ids it owns -
     * that half needs no bridge, {@code VkGlBuffer} accepts every id there.
     */
    public static void dropLocal(int id) {
        if (LOCAL.remove(id) != null) {
            removeBound(id);
        }
    }

    /**
     * {@code glDeleteBuffers}. Every id also exists in VulkanMod's table - it is
     * VulkanMod that hands out the ids - so the delete covers both sides, and an
     * id VulkanMod never saw is a no-op there.
     */
    public static void delete(int id) {
        dropLocal(id);
        VkGlBuffer.glDeleteBuffers(id);
    }

    private static void removeBound(int id) {
        Collection<Integer> targets = BOUND.values();
        targets.removeIf(candidate -> candidate == id);
    }

    // ------------------------------------------------------------------
    // The raw entry half: nglDeleteBuffers and its seven siblings, plus the
    // native glBindBuffer. 0.7.14's test proved the shape one family earlier:
    // VulkanMod's GL15M patches org.lwjgl.opengl.GL15 only (its constant pool
    // names that class, not GL15C), so every caller that reaches GL15C lands
    // on a JNI stub with no capabilities behind it. The raw twins die inside
    // the DLL - CVE-2025-34272, and at shutdown 0.7.14 died at
    // nglDeleteBuffers(+0xdeed) while Stopping!. Sealing the ngl natives
    // seals the whole family above them: every gl convenience overload, on
    // GL15 and GL15C alike, funnels into these eight. The handlers here are
    // terminal - they never call back into GL15C - so a raw twin cannot
    // recurse into itself through a gl form.
    // ------------------------------------------------------------------

    /**
     * {@code nglGenBuffers}: ids come from {@link VkGlBuffer}, the one source
     * every later bind understands, and the caller's array is filled through a
     * wrapped view of its raw pointer.
     */
    public static void gen(int n, long buffers) {
        if (buffers == 0 || n <= 0) return;
        IntBuffer out = MemoryUtil.memIntBuffer(buffers, n);
        for (int i = 0; i < n; i++) {
            out.put(i, VkGlBuffer.glGenBuffers());
        }
    }

    /**
     * {@code nglDeleteBuffers}: the delete each id would have seen as a gl
     * call - the local half dropped, VulkanMod's table cleaned - read out of
     * the caller's raw array.
     */
    public static void delete(int n, long buffers) {
        if (buffers == 0 || n <= 0) return;
        IntBuffer ids = MemoryUtil.memIntBuffer(buffers, n);
        for (int i = 0; i < n; i++) {
            delete(ids.get(i));
        }
    }

    /** {@code nglBufferData}: a null data pointer is the size-only upload. */
    public static void dataRaw(int target, long size, long data, int usage) {
        if (data == 0) {
            data(target, size, usage);
            return;
        }
        data(target, MemoryUtil.memByteBuffer(data, (int) Math.max(0, Math.min(size, Integer.MAX_VALUE))), usage);
    }

    /** {@code nglBufferSubData}: the caller's bytes at the raw pointer. */
    public static void subDataRaw(int target, long offset, long size, long data) {
        if (data == 0 || size <= 0) return;
        subData(target, offset, MemoryUtil.memByteBuffer(data, (int) Math.min(size, Integer.MAX_VALUE)));
    }

    /**
     * {@code nglGetBufferSubData}: the stored copy, or VulkanMod's own mapped
     * pixels, written back into the caller's raw array.
     */
    public static void getSubData(int target, long offset, long size, long data) {
        if (data == 0 || size < 0) return;
        int length = (int) Math.min(size, Integer.MAX_VALUE);
        ByteBuffer dst = MemoryUtil.memByteBuffer(data, length);
        if (!local(target)) {
            ByteBuffer mapped = pixelMap(target, GL_READ_ONLY);
            if (mapped == null) return;
            try {
                if (offset < 0 || offset + length > mapped.capacity()) {
                    noteOnce("glGetBufferSubData(" + target + ") at " + offset + " for " + length
                            + " bytes outside a mapped buffer of " + mapped.capacity() + " bytes; dropped");
                    return;
                }
                ByteBuffer src = mapped.duplicate();
                src.position((int) offset).limit((int) offset + length);
                dst.put(src);
            } finally {
                VkGlBuffer.glUnmapBuffer(target);
            }
            return;
        }
        Local local = current("glGetBufferSubData(" + target + ")", target);
        if (local == null) return;
        if (local.data == null || offset < 0 || offset + length > local.data.capacity()) {
            noteOnce("glGetBufferSubData(" + target + ") at " + offset + " for " + length
                    + " bytes outside a buffer of " + (local.data == null ? 0 : local.data.capacity())
                    + " bytes; dropped");
            return;
        }
        ByteBuffer src = local.data.duplicate();
        src.position((int) offset).limit((int) offset + length);
        dst.put(src);
    }

    /**
     * {@code nglMapBuffer}: the address of the same window the gl form hands
     * out as a buffer, so raw-twin writes land in the stored copy.
     */
    public static long mapAddress(int target, int access) {
        return MemoryUtil.memAddress(map(target, access));
    }

    /**
     * {@code nglGetBufferParameteriv}: what the stored copy knows - its size
     * and its recorded usage; every other pname answers 0.
     */
    public static void bufferParameter(int target, int pname, long params) {
        if (params == 0) return;
        int value = 0;
        if (pname == GL_BUFFER_SIZE || pname == GL_BUFFER_USAGE) {
            Integer id = BOUND.get(target);
            Local local = id == null ? null : LOCAL.get(id);
            if (local != null && local.data != null) {
                value = pname == GL_BUFFER_SIZE ? local.data.capacity() : local.usage;
            }
        }
        MemoryUtil.memIntBuffer(params, 1).put(0, value);
    }

    /**
     * {@code nglGetBufferPointerv}: always 0 - this layer maps by window, and
     * the honest pointer is the one {@code nglMapBuffer} just minted for the
     * caller, never a stale one from a store that moves.
     */
    public static void bufferPointer(int target, int pname, long params) {
        if (params == 0) return;
        MemoryUtil.memPutLong(params, 0L);
    }

    /** {@code glBindBufferBase}: no VulkanMod counterpart, so say so once per target. */
    public static void bindBase(int target, int index, int buffer) {
        if (buffer != 0 && LOCAL.containsKey(buffer)) {
            noteOnce("glBindBufferBase(" + target + ", " + index + ") on a local buffer:"
                    + " the binding is recorded but never reaches a shader");
        }
        BOUND.put(target, buffer);
    }

    /**
     * {@code glBindBufferRange}: the same binding point as {@code bindBase} for
     * this layer, because the stored buffers never reach a shader either way.
     */
    public static void bindRange(int target, int index, int buffer, long offset, long size) {
        if (buffer != 0 && LOCAL.containsKey(buffer)) {
            noteOnce("glBindBufferRange(" + target + ", " + index + ") on a local buffer:"
                    + " the binding is recorded but never reaches a shader");
        }
        BOUND.put(target, buffer);
    }

    /**
     * {@code glBufferData} with a typed NIO buffer: the bytes are copied through
     * a scratch buffer and stored like the {@code ByteBuffer} form. The typed
     * forms exist so the GL15C mirror can resolve an exact overload by
     * signature, the same way {@code subData} does.
     */
    public static void data(int target, ShortBuffer source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.remaining() * 2).order(source.order());
        bytes.asShortBuffer().put(source.duplicate());
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with an {@code IntBuffer}. */
    public static void data(int target, IntBuffer source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.remaining() * 4).order(source.order());
        bytes.asIntBuffer().put(source.duplicate());
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code LongBuffer}. */
    public static void data(int target, LongBuffer source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.remaining() * 8).order(source.order());
        bytes.asLongBuffer().put(source.duplicate());
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code FloatBuffer}. */
    public static void data(int target, FloatBuffer source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.remaining() * 4).order(source.order());
        bytes.asFloatBuffer().put(source.duplicate());
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code DoubleBuffer}. */
    public static void data(int target, DoubleBuffer source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.remaining() * 8).order(source.order());
        bytes.asDoubleBuffer().put(source.duplicate());
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code short[]}. */
    public static void data(int target, short[] source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.length * 2);
        bytes.asShortBuffer().put(source);
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with an {@code int[]}. */
    public static void data(int target, int[] source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.length * 4);
        bytes.asIntBuffer().put(source);
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code long[]}. */
    public static void data(int target, long[] source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.length * 8);
        bytes.asLongBuffer().put(source);
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code float[]}. */
    public static void data(int target, float[] source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.length * 4);
        bytes.asFloatBuffer().put(source);
        data(target, bytes, usage);
    }

    /** {@code glBufferData} with a {@code double[]}. */
    public static void data(int target, double[] source, int usage) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(source.length * 8);
        bytes.asDoubleBuffer().put(source);
        data(target, bytes, usage);
    }

    /**
     * {@code glMapBuffer} with a caller-supplied {@code length} or
     * {@code old_buffer}: the length wins; both forms share the general
     * window below.
     */
    public static ByteBuffer map(int target, int access, ByteBuffer oldBuffer) {
        return map(target, access, -1L, oldBuffer);
    }

    /** {@code glMapBuffer} with an explicit {@code length}. */
    public static ByteBuffer map(int target, int access, long length, ByteBuffer oldBuffer) {
        if (!local(target)) {
            return window(pixelMap(target, access), 0L, length);
        }
        Local local = current("glMapBuffer(" + target + ")", target);
        if (local == null) {
            return ByteBuffer.allocateDirect(0);
        }
        int want = length >= 0 ? (int) Math.min(length, Integer.MAX_VALUE) : -1;
        if (local.data == null || (want >= 0 && local.data.capacity() < want)) {
            local.data = ByteBuffer.allocateDirect(want >= 0 ? want : 0);
        }
        return window(local.data.duplicate(), 0L, length);
    }

    /**
     * {@code glMapBufferRange}: the same window as {@link #map}, at
     * {@code offset} for {@code length} bytes.
     */
    public static ByteBuffer mapRange(int target, long offset, long length, int access) {
        return mapRange(target, offset, length, access, null);
    }

    /** {@code glMapBufferRange} with an {@code old_buffer} for reuse. */
    public static ByteBuffer mapRange(int target, long offset, long length, int access, ByteBuffer oldBuffer) {
        if (!local(target)) {
            return window(pixelMap(target, access), offset, length);
        }
        Local local = current("glMapBufferRange(" + target + ")", target);
        if (local == null) {
            return ByteBuffer.allocateDirect(0);
        }
        long end = offset + length;
        if (local.data == null || end > local.data.capacity()) {
            local.data = ByteBuffer.allocateDirect((int) Math.min(Math.max(end, 0L), Integer.MAX_VALUE));
        }
        return window(local.data.duplicate(), offset, length);
    }

    /** {@code glFlushMappedBufferRange}: the windows above share memory, nothing to flush. */
    public static void flushMapped(int target, long offset, long length) {
    }

    /** {@code glIsBuffer}: every non-zero id is a buffer to this layer. */
    public static boolean isBuffer(int buffer) {
        return buffer != 0;
    }

    /** A writable view of {@code length} bytes (or the tail) at {@code offset}. */
    private static ByteBuffer window(ByteBuffer src, long offset, long length) {
        if (src == null) {
            return ByteBuffer.allocateDirect(0);
        }
        int start = (int) Math.max(0L, Math.min(offset, src.capacity()));
        int end = length >= 0
                ? (int) Math.max(start, Math.min(offset + length, src.capacity()))
                : src.capacity();
        ByteBuffer view = src.duplicate();
        view.position(start).limit(end);
        return view.slice();
    }

    /** A VulkanMod pixel buffer through its own map, or null when there is none. */
    private static ByteBuffer pixelMap(int target, int access) {
        try {
            return VkGlBuffer.glMapBuffer(target, access);
        } catch (Throwable t) {
            noteOnce("glMapBuffer(" + target + ") finds no VulkanMod buffer bound; an empty window is returned");
            return null;
        }
    }

    private static void noteOnce(String message) {
        if (NOTES.add(message)) {
            VeilGlShim.hint(message);
        }
    }

    private static final java.util.Set<String> NOTES = java.util.concurrent.ConcurrentHashMap.newKeySet();
}
