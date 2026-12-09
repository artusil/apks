package bridge;

import java.nio.ByteBuffer;

/** CPU-staged color transfer. The caller supplies context, framebuffer and Vulkan synchronization. */
public final class ColorFrameTransfer implements AutoCloseable {
    @FunctionalInterface
    interface Reader { void read(int width, int height, ByteBuffer destination); }
    private final int width, height;
    private final boolean flipY;
    private final ByteBuffer readback, upload;
    private final Reader reader;
    private final VulkanColorUpload target;
    private final Thread owner = Thread.currentThread();
    private boolean closed;
    private boolean prepared;

    /** Requires a current GL context and an initialized VulkanMod backend on the calling thread. */
    public ColorFrameTransfer(int width, int height, boolean flipY) {
        this(width, height, flipY, GlReadback::readRgba8);
    }
    ColorFrameTransfer(int width, int height, boolean flipY, Reader reader) {
        int size = PixelRows.byteSize(width, height);
        if (reader == null) throw new NullPointerException("reader");
        this.width = width; this.height = height; this.flipY = flipY; this.reader = reader;
        this.readback = ByteBuffer.allocateDirect(size);
        this.upload = ByteBuffer.allocateDirect(size);
        this.target = new VulkanColorUpload(width, height);
    }
    private void checkOpen() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (closed) throw new IllegalStateException("Transfer closed");
    }
    /** Read and convert, without scheduling an upload. */
    public void prepare() {
        checkOpen();
        prepared = false;
        readback.clear();
        upload.clear();
        reader.read(width, height, readback);
        readback.clear();
        PixelRows.copy(readback, upload, width, height, flipY);
        prepared = true;
    }
    /** Schedules upload of the prepared data; submission and synchronization remain the caller's responsibility. */
    public void uploadPrepared() {
        checkOpen();
        if (!prepared) throw new IllegalStateException("No prepared color frame");
        prepared = false;
        target.upload(upload);
    }
    /** Blocking GL readback followed by a scheduled Vulkan staging upload, not a completed frame. */
    public void capture() { prepare(); uploadPrepared(); }
    /** Exposes the upload target; it is not ready to sample until caller synchronizes it. */
    public VulkanColorUpload target() { checkOpen(); return target; }
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (!closed) { target.close(); closed = true; }
    }
}
