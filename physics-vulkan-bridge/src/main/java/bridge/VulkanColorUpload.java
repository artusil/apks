package bridge;

import java.nio.ByteBuffer;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VK10;

/** Unintegrated adapter for the exact VulkanMod VulkanImage API; not a compositor. */
public final class VulkanColorUpload implements AutoCloseable {
    private final int width, height;
    private final Thread owner = Thread.currentThread();
    private VulkanImage image;

    /** Must be called on the VulkanMod render thread with its Vulkan device initialized. */
    public VulkanColorUpload(int width, int height) {
        PixelRows.byteSize(width, height);
        this.width = width;
        this.height = height;
        image = VulkanImage.builder(width, height)
                .setFormat(VK10.VK_FORMAT_R8G8B8A8_UNORM)
                .setUsage(VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT)
                .setLinearFiltering(false)
                .setClamp(true)
                .createVulkanImage();
    }
    private void checkOpen() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (image == null) throw new IllegalStateException("Image closed");
    }
    /** Uploads tightly packed RGBA8. The caller must arrange command submission and synchronization. */
    public void upload(ByteBuffer rgba) {
        checkOpen();
        int bytes = PixelRows.byteSize(width, height);
        if (rgba == null || !rgba.isDirect() || rgba.remaining() < bytes)
            throw new IllegalArgumentException("Direct RGBA buffer too small");
        // A nonzero row length is required by this VulkanMod's upload implementation.
        image.uploadSubTextureAsync(0, width, height, 0, 0, 0, 0, width, rgba);
    }
    public VulkanImage image() { checkOpen(); return image; }
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (image != null) { image.free(); image = null; }
    }
}
