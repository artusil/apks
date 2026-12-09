package veilbridge;

import java.util.Objects;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDevice;
import static org.lwjgl.vulkan.VK10.*;

/** Offscreen five-attachment resource set, not a replacement for VeilRenderer. */
public final class DynamicAttachmentSet implements AutoCloseable {
    // Indices match Veil's DynamicBufferType declaration order. They are not
    // guaranteed to match any particular shader's color output locations.
    private static final int[] FORMATS = {
        VK_FORMAT_R8G8B8A8_UNORM, VK_FORMAT_R8G8B8_SNORM, VK_FORMAT_R8G8_UNORM,
        VK_FORMAT_R8G8B8_UNORM, VK_FORMAT_R16G16B16A16_SFLOAT
    };
    private final Thread owner = Thread.currentThread();
    private final NativeAttachment[] images = new NativeAttachment[FORMATS.length];
    private DynamicAttachmentPass pass;
    private boolean closed;
    public final int width, height;

    public DynamicAttachmentSet(VkPhysicalDevice physicalDevice, VkDevice device, int width, int height) {
        Objects.requireNonNull(physicalDevice); Objects.requireNonNull(device);
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid extent");
        this.width = width; this.height = height;
        AttachmentSupport.requireColorSampling(physicalDevice, FORMATS);
        try {
            long[] views = new long[images.length];
            for (int i = 0; i < images.length; i++) {
                images[i] = new NativeAttachment(physicalDevice, device, width, height, FORMATS[i]);
                views[i] = images[i].view();
            }
            pass = new DynamicAttachmentPass(device, width, height, FORMATS, views);
        } catch (RuntimeException | Error failure) {
            try { destroy(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }
    private void check() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (closed) throw new IllegalStateException("Set closed");
    }
    public NativeAttachment image(DynamicAttachments.Attachment attachment) {
        check();
        return images[Objects.requireNonNull(attachment).ordinal()];
    }
    public DynamicAttachmentPass pass() { check(); return pass; }
    private void destroy() {
        if (pass != null) { pass.close(); pass = null; }
        for (int i = images.length - 1; i >= 0; i--) {
            if (images[i] != null) { images[i].close(); images[i] = null; }
        }
        closed = true;
    }
    /** Wait for every GPU use and discard all descriptor references before calling. */
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (!closed) destroy();
    }
}
