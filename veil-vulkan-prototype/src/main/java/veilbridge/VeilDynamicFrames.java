package veilbridge;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDevice;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Vulkan counterpart of the per-type textures and per-mask framebuffers owned by
 * Veil 4.3.2's DynamicBufferManager. Not registered in Minecraft and not driven
 * by any game render path; it performs no synchronization and is not a fix for
 * the OpenGL crash on its own, because VeilRenderer still creates the GL manager.
 */
public final class VeilDynamicFrames implements AutoCloseable {
    private static final int[] FORMATS = {
        VK_FORMAT_R8G8B8A8_UNORM, VK_FORMAT_R8G8B8_SNORM, VK_FORMAT_R8G8_UNORM,
        VK_FORMAT_R8G8B8_UNORM, VK_FORMAT_R16G16B16A16_SFLOAT
    };

    private static final class Target {
        final DynamicAttachmentPass pass;
        final int mainFormat;
        final long mainView;
        final int depthFormat;
        final long depthView;
        Target(DynamicAttachmentPass pass, int mainFormat, long mainView, int depthFormat, long depthView) {
            this.pass = pass; this.mainFormat = mainFormat; this.mainView = mainView;
            this.depthFormat = depthFormat; this.depthView = depthView;
        }
    }

    private final Thread owner = Thread.currentThread();
    private final VkPhysicalDevice physicalDevice;
    private final VkDevice device;
    private final EnumMap<DynamicAttachments.Attachment, NativeAttachment> images =
        new EnumMap<>(DynamicAttachments.Attachment.class);
    private final Map<Integer, Target> targets = new HashMap<>();
    private int width, height;
    private boolean closed;

    /** Allocates one sampled color image per Veil buffer type, as Veil allocates five textures. */
    public VeilDynamicFrames(VkPhysicalDevice physicalDevice, VkDevice device, int width, int height) {
        this.physicalDevice = Objects.requireNonNull(physicalDevice);
        this.device = Objects.requireNonNull(device);
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid extent");
        int[] formats = FORMATS.clone();
        AttachmentSupport.requireColorSampling(physicalDevice, formats);
        this.width = width; this.height = height;
        allocate();
    }

    private void allocate() {
        try {
            for (DynamicAttachments.Attachment type : DynamicAttachments.Attachment.values()) {
                images.put(type, new NativeAttachment(physicalDevice, device, width, height, FORMATS[type.ordinal()]));
            }
        } catch (RuntimeException | Error failure) {
            destroyAll();
            throw failure;
        }
    }

    public int width() { checkThread(); checkOpen(); return width; }
    public int height() { checkThread(); checkOpen(); return height; }
    public long view(DynamicAttachments.Attachment type) {
        checkThread(); checkOpen();
        return images.get(Objects.requireNonNull(type)).view();
    }
    public int format(DynamicAttachments.Attachment type) {
        return FORMATS[Objects.requireNonNull(type).ordinal()];
    }
    /**
     * Returns the cached MRT target for the active mask, creating it on first use.
     * mainView and depthView are caller-owned, same-sized, single-sampled and
     * already in attachment layout; attachment zero is loaded and preserved.
     * The caller supplies all barriers, waits for idle GPU before creation,
     * replacement or resize, and must not reuse a target whose inputs changed.
     */
    public DynamicAttachmentPass target(int activeMask, int mainFormat, long mainView,
                                        int depthFormat, long depthView) {
        checkThread(); checkOpen();
        DynamicOutputLayout layout = new DynamicOutputLayout(activeMask);
        if (mainFormat == VK_FORMAT_UNDEFINED || mainView == VK_NULL_HANDLE)
            throw new IllegalArgumentException("Main color view is required");
        Target existing = targets.get(activeMask);
        if (existing != null) {
            if (existing.mainFormat != mainFormat || existing.mainView != mainView
                || existing.depthFormat != depthFormat || existing.depthView != depthView)
                throw new IllegalArgumentException("Target inputs changed; call resetTargets() while GPU idle");
            return existing.pass;
        }
        int count = layout.colorAttachmentCount();
        int[] formats = new int[count];
        long[] views = new long[count];
        formats[0] = mainFormat;
        views[0] = mainView;
        for (DynamicAttachments.Attachment type : DynamicAttachments.Attachment.values()) {
            int location = layout.location(type);
            if (location < 0) continue;
            formats[location] = FORMATS[type.ordinal()];
            views[location] = images.get(type).view();
        }
        DynamicAttachmentPass pass = new DynamicAttachmentPass(device, width, height, formats, views,
            true, depthFormat, depthView);
        targets.put(activeMask, new Target(pass, mainFormat, mainView, depthFormat, depthView));
        return pass;
    }
    /** Destroys all MRT targets (Veil's deleteFramebuffers) but keeps the sampled images. */
    public void resetTargets() {
        checkThread(); checkOpen();
        for (Target target : targets.values()) target.pass.close();
        targets.clear();
    }
    /**
     * Veil's resizeFramebuffers: destroys targets and reallocates every image at a
     * new extent. Caller must wait for GPU idle first; old handles become invalid.
     */
    public void resize(int width, int height) {
        checkThread(); checkOpen();
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid extent");
        resetTargets();
        destroyImages();
        this.width = width; this.height = height;
        try { allocate(); }
        catch (RuntimeException | Error failure) {
            destroyImages();
            throw failure;
        }
    }
    private void destroyImages() {
        for (NativeAttachment image : images.values()) image.close();
        images.clear();
    }
    private void destroyAll() {
        for (Target target : targets.values()) target.pass.close();
        targets.clear();
        destroyImages();
    }
    private void checkThread() {
        if (Thread.currentThread() != owner)
            throw new IllegalStateException("Veil dynamic frames used from another thread");
    }
    private void checkOpen() {
        if (closed) throw new IllegalStateException("Veil dynamic frames already closed");
    }
    /** Caller must wait for GPU idle; no target or image may still be referenced. */
    @Override public void close() {
        checkThread();
        if (closed) return;
        closed = true;
        destroyAll();
    }
}
