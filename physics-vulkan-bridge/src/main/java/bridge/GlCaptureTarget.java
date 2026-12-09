package bridge;

import java.nio.ByteBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.opengl.GL30C;

/** Offscreen RGBA8/depth24 GL target. Not connected to Physics Mod render passes. */
public final class GlCaptureTarget implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final long context;
    private final int width, height;
    private int framebuffer, color, depth;

    public GlCaptureTarget(int width, int height) {
        PixelRows.byteSize(width, height);
        this.width = width; this.height = height;
        context = GLFW.glfwGetCurrentContext();
        if (context == 0) throw new IllegalStateException("GL context required");
        int oldTexture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        int oldUnpackBuffer = GL11C.glGetInteger(GL21C.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int oldRenderbuffer = GL11C.glGetInteger(GL30C.GL_RENDERBUFFER_BINDING);
        int oldDraw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldRead = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        try {
            color = GL11C.glGenTextures();
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, color);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, width, height, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, 0L);
            depth = GL30C.glGenRenderbuffers();
            GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, depth);
            GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL30C.GL_DEPTH_COMPONENT24, width, height);
            framebuffer = GL30C.glGenFramebuffers();
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
            GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, color, 0);
            GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT, GL30C.GL_RENDERBUFFER, depth);
            int status = GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER);
            if (status != GL30C.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Incomplete framebuffer: 0x" + Integer.toHexString(status));
        } catch (RuntimeException | Error e) {
            deleteObjects();
            throw e;
        } finally {
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, oldTexture);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, oldUnpackBuffer);
            GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, oldRenderbuffer);
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, oldDraw);
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, oldRead);
        }
    }
    private void check() {
        if (Thread.currentThread() != owner || GLFW.glfwGetCurrentContext() != context)
            throw new IllegalStateException("Original GL context and owner thread required");
        if (framebuffer == 0) throw new IllegalStateException("Target closed");
    }
    /** Restores framebuffer bindings and viewport, including when drawing fails. */
    public void render(Runnable draw) {
        check();
        if (draw == null) throw new NullPointerException("draw");
        int oldDraw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldRead = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
        try {
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
            GL11C.glViewport(0, 0, width, height);
            draw.run();
        } finally {
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, oldDraw);
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, oldRead);
            GL11C.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }
    /**
     * Seeds this target with already-converted window-space depth, tightly packed float32.
     * Caller must provide matching camera/projection and pixel orientation. This does not
     * read a Vulkan depth image, perform projection conversion or synchronize GPU queues.
     */
    public void seedDepth(ByteBuffer values) {
        check();
        int bytes = PixelRows.byteSize(width, height);
        if (values == null || !values.isDirect() || values.remaining() < bytes)
            throw new IllegalArgumentException("Direct float32 depth buffer required");
        int previousError = GL11C.glGetError();
        if (previousError != GL11C.GL_NO_ERROR)
            throw new IllegalStateException("OpenGL error before depth seed: 0x" + Integer.toHexString(previousError));
        int oldTexture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        int oldUnpack = GL11C.glGetInteger(GL21C.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int oldDraw = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldRead = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        int alignment = GL11C.glGetInteger(GL11C.GL_UNPACK_ALIGNMENT);
        int rowLength = GL11C.glGetInteger(GL11C.GL_UNPACK_ROW_LENGTH);
        int skipRows = GL11C.glGetInteger(GL11C.GL_UNPACK_SKIP_ROWS);
        int skipPixels = GL11C.glGetInteger(GL11C.GL_UNPACK_SKIP_PIXELS);
        int swapBytes = GL11C.glGetInteger(GL11C.GL_UNPACK_SWAP_BYTES);
        boolean scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        int texture = 0, source = 0;
        try {
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ALIGNMENT, 1);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, 0);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_ROWS, 0);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_PIXELS, 0);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SWAP_BYTES, GL11C.GL_FALSE);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            texture = GL11C.glGenTextures();
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_DEPTH_COMPONENT32F,
                width, height, 0, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT, values);
            source = GL30C.glGenFramebuffers();
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, source);
            GL30C.glFramebufferTexture2D(GL30C.GL_READ_FRAMEBUFFER, GL30C.GL_DEPTH_ATTACHMENT,
                GL11C.GL_TEXTURE_2D, texture, 0);
            GL11C.glReadBuffer(GL11C.GL_NONE);
            // Depth-only FBO needs no draw attachment either.
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, source);
            GL11C.glDrawBuffer(GL11C.GL_NONE);
            int status = GL30C.glCheckFramebufferStatus(GL30C.GL_READ_FRAMEBUFFER);
            if (status != GL30C.GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete source depth framebuffer: 0x" + Integer.toHexString(status));
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, framebuffer);
            GL30C.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height,
                GL11C.GL_DEPTH_BUFFER_BIT, GL11C.GL_NEAREST);
            int error = GL11C.glGetError();
            if (error != GL11C.GL_NO_ERROR)
                throw new IllegalStateException("Depth seed failed: 0x" + Integer.toHexString(error));
        } finally {
            GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, oldDraw);
            GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, oldRead);
            if (source != 0) GL30C.glDeleteFramebuffers(source);
            if (texture != 0) GL11C.glDeleteTextures(texture);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, oldTexture);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, oldUnpack);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ALIGNMENT, alignment);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, rowLength);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_ROWS, skipRows);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_PIXELS, skipPixels);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SWAP_BYTES, swapBytes);
            if (scissor) GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
        }
    }
    private void deleteObjects() {
        if (framebuffer != 0) { GL30C.glDeleteFramebuffers(framebuffer); framebuffer = 0; }
        if (depth != 0) { GL30C.glDeleteRenderbuffers(depth); depth = 0; }
        if (color != 0) { GL11C.glDeleteTextures(color); color = 0; }
    }
    @Override public void close() {
        if (framebuffer == 0) return;
        check();
        deleteObjects();
    }
}
