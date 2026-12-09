package bridge;

/** Experimental same-thread offscreen GL-to-Vulkan color path; not a Minecraft hook. */
public final class OffscreenFrameBridge implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private ContextLease lease;
    private GlCaptureTarget target;
    private ColorFrameTransfer transfer;
    private DepthFrameTransfer depth;
    private boolean closed;

    /** Requires initialized GLFW and VulkanMod. GLFW window creation must use its main thread. */
    public OffscreenFrameBridge(int width, int height, boolean flipY) {
        try {
            lease = ContextLease.open(new LwjglContextDriver());
            target = new GlCaptureTarget(width, height);
            transfer = new ColorFrameTransfer(width, height, flipY);
            depth = new DepthFrameTransfer(width, height, flipY);
        } catch (RuntimeException | Error failure) {
            try { release(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }
    private void check() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (closed) throw new IllegalStateException("Bridge closed");
    }
    /** Draw must target this FBO and manage GL state; capture is not a completed Vulkan submission. */
    public void frame(Runnable draw) {
        check();
        if (draw == null) throw new NullPointerException("draw");
        target.render(() -> {
            draw.run();
            transfer.prepare();
            depth.prepare();
            // Both readbacks must succeed before either upload is scheduled.
            // If an upload fails, the caller must discard the frame: submissions are not atomic.
            transfer.uploadPrepared();
            depth.uploadPrepared();
        });
    }
    public VulkanColorUpload color() { check(); return transfer.target(); }
    public DepthFrameTransfer depth() { check(); return depth; }
    private void release() {
        // Retain failed resources for retry; do not tear down a context underneath live GL objects.
        if (depth != null) { depth.close(); depth = null; }
        if (transfer != null) { transfer.close(); transfer = null; }
        if (target != null) { target.close(); target = null; }
        if (lease != null) { lease.close(); lease = null; }
    }
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (!closed) { release(); closed = true; }
    }
}
