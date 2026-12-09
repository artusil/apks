package veilbridge;

import java.util.Objects;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDevice;
import static org.lwjgl.vulkan.VK10.*;

/** Unintegrated Veil-style active attachments; caller owns the main color image. */
public final class DynamicAttachmentSet implements AutoCloseable {
    private static final int[] FORMATS = {
        VK_FORMAT_R8G8B8A8_UNORM, VK_FORMAT_R8G8B8_SNORM, VK_FORMAT_R8G8_UNORM,
        VK_FORMAT_R8G8B8_UNORM, VK_FORMAT_R16G16B16A16_SFLOAT
    };
    private final Thread owner = Thread.currentThread();
    private final NativeAttachment[] images = new NativeAttachment[FORMATS.length];
    private final DynamicOutputLayout layout;
    private final VkPhysicalDevice physicalDevice;
    private final int[] colorFormats;
    private DynamicAttachmentPass pass;
    private boolean closed;
    public final int width, height;

    /**
     * mainView is caller-owned, same-sized and single-sampled; its current and
     * final layout is COLOR_ATTACHMENT_OPTIMAL and its contents are loaded.
     * Caller supplies all necessary synchronization, including prior main-color
     * writes, and ensures no GPU work is pending before construction/destruction.
     * This color-only pass cannot reproduce Veil's shared depth rendering.
     */
    public DynamicAttachmentSet(VkPhysicalDevice physicalDevice, VkDevice device, int width, int height,
                                int mainFormat, long mainView, int activeMask) {
        this(physicalDevice, device, width, height, mainFormat, mainView, activeMask, VK_FORMAT_UNDEFINED, VK_NULL_HANDLE);
    }

    /** Depth attachment remains caller-owned; caller validates its format, extent, layout and lifetime. */
    public DynamicAttachmentSet(VkPhysicalDevice physicalDevice, VkDevice device, int width, int height,
                                int mainFormat, long mainView, int activeMask, int depthFormat, long depthView) {
        Objects.requireNonNull(physicalDevice); Objects.requireNonNull(device);
        if (width <= 0 || height <= 0 || mainView == VK_NULL_HANDLE) throw new IllegalArgumentException("Invalid inputs");
        this.width = width; this.height = height;
        this.layout = new DynamicOutputLayout(activeMask);
        this.physicalDevice = physicalDevice;
        int[] formats = new int[layout.colorAttachmentCount()];
        long[] views = new long[formats.length];
        formats[0] = mainFormat; views[0] = mainView;
        for (DynamicAttachments.Attachment type : DynamicAttachments.Attachment.values()) {
            int location = layout.location(type);
            if (location >= 0) formats[location] = FORMATS[type.ordinal()];
        }
        AttachmentSupport.requireColorSampling(physicalDevice, formats);
        this.colorFormats = formats.clone();
        try {
            for (DynamicAttachments.Attachment type : DynamicAttachments.Attachment.values()) {
                int location = layout.location(type);
                if (location < 0) continue;
                NativeAttachment image = new NativeAttachment(physicalDevice, device, width, height, formats[location]);
                images[type.ordinal()] = image;
                views[location] = image.view();
            }
            pass = new DynamicAttachmentPass(device, width, height, formats, views, true, depthFormat, depthView);
        } catch (RuntimeException | Error failure) {
            try { destroy(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }
    private void check() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (closed) throw new IllegalStateException("Set closed");
    }
    public DynamicOutputLayout layout() { check(); return layout; }
    public void requireBlendSupport() { check(); AttachmentSupport.requireBlend(physicalDevice, colorFormats); }
    public NativeAttachment image(DynamicAttachments.Attachment attachment) {
        check();
        NativeAttachment image = images[Objects.requireNonNull(attachment).ordinal()];
        if (image == null) throw new IllegalArgumentException("Attachment is inactive");
        return image;
    }
    public DynamicAttachmentPass pass() { check(); return pass; }
    private void destroy() {
        if (pass != null) { pass.close(); pass = null; }
        for (int i = images.length - 1; i >= 0; i--) {
            if (images[i] != null) { images[i].close(); images[i] = null; }
        }
        closed = true;
    }
    /** Wait for GPU work and discard descriptor references first; main image remains caller-owned. */
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (!closed) destroy();
    }
}
