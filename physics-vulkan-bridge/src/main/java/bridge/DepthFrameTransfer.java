package bridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VK10;

/** Experimental transfer of GL depth samples into a Vulkan R32_SFLOAT sampled image. */
public final class DepthFrameTransfer implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final int width, height;
    private final boolean flipY;
    private final ByteBuffer readback, upload;
    private VulkanImage image;
    private boolean prepared;

    /** Must run on VulkanMod's render thread with the GL context current. */
    public DepthFrameTransfer(int width, int height, boolean flipY) {
        int size = PixelRows.byteSize(width, height);
        this.width = width; this.height = height; this.flipY = flipY;
        readback = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        upload = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        image = VulkanImage.builder(width, height)
            .setFormat(VK10.VK_FORMAT_R32_SFLOAT)
            .setUsage(VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT)
            .setLinearFiltering(false).setClamp(true).createVulkanImage();
    }
    private void checkOpen() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (image == null) throw new IllegalStateException("Transfer closed");
    }
    /** Read and convert, without scheduling an upload. */
    public void prepare() {
        checkOpen();
        prepared = false;
        readback.clear(); upload.clear();
        GlReadback.readDepth32f(width, height, readback);
        PixelRows.copy(readback, upload, width, height, flipY);
        prepared = true;
    }
    /** Upload is scheduled, not necessarily submitted or completed. */
    public void uploadPrepared() {
        checkOpen();
        if (!prepared) throw new IllegalStateException("No prepared depth frame");
        prepared = false;
        image.uploadSubTextureAsync(0, width, height, 0, 0, 0, 0, width, upload);
    }
    public void capture() { prepare(); uploadPrepared(); }
    /** Caller must arrange layout transition, command submission, synchronization and lifetime. */
    public VulkanImage image() { checkOpen(); return image; }
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (image != null) { image.free(); image = null; }
    }
}
