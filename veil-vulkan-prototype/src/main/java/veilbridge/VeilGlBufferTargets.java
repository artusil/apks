package veilbridge;

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.vulkanmod.gl.VkGlBuffer;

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
 * <p>The one semantic loss is fidelity to the GPU: these buffers are never
 * uploaded anywhere, because VulkanMod has no path for them. A consumer that
 * expects the data to have reached device memory still needs a real Vulkan path.
 * The data is correct in Java, which is one step further than the crash.
 */
public final class VeilGlBufferTargets {
    private VeilGlBufferTargets() {}

    private static final int GL_PIXEL_PACK_BUFFER = 0x88EB;   // 35051
    private static final int GL_PIXEL_UNPACK_BUFFER = 0x88EC; // 35052

    /** A buffer that lives only in this layer. */
    private static final class Local {
        ByteBuffer data;
        /** The target of the last bind, so a bare {@code glBufferData} finds it. */
        int target;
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
    }

    /** {@code glBufferSubData}: overwrites the given range of the stored bytes. */
    public static void subData(int target, long offset, ByteBuffer source) {
        if (!local(target)) {
            noteOnce("glBufferSubData(" + target + ", " + offset + ") is not emulated by VulkanMod");
            return;
        }
        Local local = current("glBufferSubData(" + target + ")", target);
        if (local == null || source == null) return;
        if (local.data == null || offset < 0 || offset >= local.data.capacity()) {
            noteOnce("glBufferSubData(" + target + ") at " + offset + " outside a buffer of "
                    + (local.data == null ? 0 : local.data.capacity()) + " bytes; dropped");
            return;
        }
        ByteBuffer view = local.data.duplicate();
        view.position((int) offset);
        int count = Math.min(source.remaining(), view.remaining());
        ByteBuffer src = source.duplicate();
        src.limit(src.position() + count);
        view.put(src);
    }

    /** {@code glBufferSubData} with an int[] - a uniform block written in place. */
    public static void subData(int target, long offset, int[] source) {
        if (!local(target)) {
            noteOnce("glBufferSubData(int[]) on a VulkanMod target is not emulated");
            return;
        }
        Local local = current("glBufferSubData(" + target + ", int[])", target);
        if (local == null) return;
        ByteBuffer view = range(local, offset, source.length * Integer.BYTES);
        if (view == null) return;
        view.order(java.nio.ByteOrder.nativeOrder()).asIntBuffer().put(source);
    }

    /** {@code glBufferSubData} with a float[]. */
    public static void subData(int target, long offset, float[] source) {
        if (!local(target)) {
            noteOnce("glBufferSubData(float[]) on a VulkanMod target is not emulated");
            return;
        }
        Local local = current("glBufferSubData(" + target + ", float[])", target);
        if (local == null) return;
        ByteBuffer view = range(local, offset, source.length * Float.BYTES);
        if (view == null) return;
        view.order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer().put(source);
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

    /** {@code glMapBuffer}: the stored bytes from position 0, or null when nothing is bound. */
    public static ByteBuffer map(int target, int access) {
        if (!local(target)) {
            return VkGlBuffer.glMapBuffer(target, access);
        }
        Local local = LOCAL.get(bound(target));
        if (local == null || local.data == null) return null;
        ByteBuffer view = local.data.duplicate().order(local.data.order());
        view.position(0);
        return view;
    }

    /** {@code glUnmapBuffer}: always true, because nothing is ever in flight. */
    public static boolean unmap(int target) {
        if (!local(target)) return VkGlBuffer.glUnmapBuffer(target);
        return true;
    }

    /**
     * {@code glDeleteBuffers}. Every id also exists in VulkanMod's table - it is
     * VulkanMod that hands out the ids - so the delete covers both sides, and an
     * id VulkanMod never saw is a no-op there.
     */
    public static void delete(int id) {
        if (LOCAL.remove(id) != null) {
            removeBound(id);
        }
        VkGlBuffer.glDeleteBuffers(id);
    }

    private static void removeBound(int id) {
        Collection<Integer> targets = BOUND.values();
        targets.removeIf(candidate -> candidate == id);
    }

    /** {@code glBindBufferBase}: no VulkanMod counterpart, so say so once per target. */
    public static void bindBase(int target, int index, int buffer) {
        if (buffer != 0 && LOCAL.containsKey(buffer)) {
            noteOnce("glBindBufferBase(" + target + ", " + index + ") on a local buffer:"
                    + " the binding is recorded but never reaches a shader");
        }
        BOUND.put(target, buffer);
    }

    private static void noteOnce(String message) {
        if (NOTES.add(message)) {
            VeilGlShim.hint(message);
        }
    }

    private static final java.util.Set<String> NOTES = java.util.concurrent.ConcurrentHashMap.newKeySet();
}
