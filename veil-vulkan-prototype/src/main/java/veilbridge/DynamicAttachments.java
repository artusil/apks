package veilbridge;

import java.util.EnumMap;
import java.util.Map;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VK10;

/** Experimental allocation primitive for Veil 4.3.2. Not integrated into Minecraft. */
public final class DynamicAttachments implements AutoCloseable {
    public enum Attachment {
        ALBEDO(VK10.VK_FORMAT_R8G8B8A8_UNORM, "Albedo"),
        NORMAL(VK10.VK_FORMAT_R8G8B8_SNORM, "Normal"),
        LIGHT_UV(VK10.VK_FORMAT_R8G8_UNORM, "LightUV"),
        LIGHT_COLOR(VK10.VK_FORMAT_R8G8B8_UNORM, "LightColor"),
        DEBUG(VK10.VK_FORMAT_R16G16B16A16_SFLOAT, "Debug");

        public final int format;
        public final String sourceName;
        Attachment(int format, String name) { this.format = format; this.sourceName = "VeilDynamic" + name; }
    }

    private final Thread owner = Thread.currentThread();
    private final EnumMap<Attachment, VulkanImage> images = new EnumMap<>(Attachment.class);
    private boolean closed;
    public final int width, height;

    /**
     * Caller must initialize VulkanMod on this thread and check optimal-tiling
     * COLOR_ATTACHMENT and SAMPLED_IMAGE format features for every format first.
     * The exact three-component formats may not be supported on a device.
     */
    public DynamicAttachments(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid extent");
        this.width = width;
        this.height = height;
        // The target VulkanMod builder reports zero formatSize for four of these
        // formats. Do not allocate partially initialized/inaccurately tracked images.
        if (unsupportedTargetBuilder()) {
            throw new UnsupportedOperationException("VulkanMod builder does not account for Veil attachment formats");
        }
        try {
            for (Attachment type : Attachment.values()) {
                VulkanImage image = VulkanImage.builder(width, height)
                        .setFormat(type.format)
                        .setUsage(VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT)
                        .setLinearFiltering(false)
                        .setClamp(true)
                        .createVulkanImage();
                images.put(type, image);
            }
        } catch (RuntimeException | Error failure) {
            for (VulkanImage image : images.values()) {
                try { image.free(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            }
            images.clear();
            closed = true;
            throw failure;
        }
    }

    private static boolean unsupportedTargetBuilder() {
        // This prototype targets the checked-in 0.5.5-dev+3.1 build.
        return true;
    }

    /** Does not transition layout, synchronize access or expose an OpenGL texture ID. */
    public VulkanImage image(Attachment type) {
        checkThread();
        if (closed) throw new IllegalStateException("Attachments closed");
        return images.get(java.util.Objects.requireNonNull(type));
    }

    private void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
    }

    /** Caller must first wait for all GPU work using these images to finish. */
    @Override public void close() {
        checkThread();
        if (closed) return;
        closed = true;
        RuntimeException failure = null;
        for (Map.Entry<Attachment, VulkanImage> entry : images.entrySet()) {
            try { entry.getValue().free(); }
            catch (RuntimeException e) {
                if (failure == null) failure = e; else failure.addSuppressed(e);
            }
        }
        images.clear();
        if (failure != null) throw failure;
    }
}
