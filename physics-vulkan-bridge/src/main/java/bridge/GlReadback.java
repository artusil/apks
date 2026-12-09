package bridge;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;

/** CPU readback from the currently bound GL read framebuffer, not an interop mechanism. */
public final class GlReadback {
    private GlReadback() {}
    /** Caller owns the current context, read framebuffer, read buffer and GPU synchronization. */
    public static void readRgba8(int width, int height, ByteBuffer target) {
        readPixels(width, height, target, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE);
    }
    /** Reads normalized depth as native-endian 32-bit floats. No stencil or projection conversion. */
    public static void readDepth32f(int width, int height, ByteBuffer target) {
        readPixels(width, height, target, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT);
    }
    private static void readPixels(int width, int height, ByteBuffer target, int format, int type) {
        int size = PixelRows.byteSize(width, height);
        if (target == null || !target.isDirect() || target.isReadOnly() || target.remaining() < size)
            throw new IllegalArgumentException("A writable direct buffer of sufficient size is required");
        // A stale error must not be mistaken for a successful capture. glGetError consumes it.
        int priorError = GL11C.glGetError();
        if (priorError != GL11C.GL_NO_ERROR)
            throw new IllegalStateException("OpenGL error before readback: 0x" + Integer.toHexString(priorError));
        int oldPackBuffer = GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING);
        int alignment = GL11C.glGetInteger(GL11C.GL_PACK_ALIGNMENT);
        int rowLength = GL11C.glGetInteger(GL11C.GL_PACK_ROW_LENGTH);
        int skipRows = GL11C.glGetInteger(GL11C.GL_PACK_SKIP_ROWS);
        int skipPixels = GL11C.glGetInteger(GL11C.GL_PACK_SKIP_PIXELS);
        int swapBytes = GL11C.glGetInteger(GL11C.GL_PACK_SWAP_BYTES);
        try {
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 1);
            GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, 0);
            GL11C.glPixelStorei(GL11C.GL_PACK_SWAP_BYTES, GL11C.GL_FALSE);
            GL11C.glReadPixels(0, 0, width, height, format, type, target);
            int error = GL11C.glGetError();
            if (error != GL11C.GL_NO_ERROR)
                throw new IllegalStateException("OpenGL readback failed: 0x" + Integer.toHexString(error));
        } finally {
            GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, alignment);
            GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, rowLength);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, skipRows);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, skipPixels);
            GL11C.glPixelStorei(GL11C.GL_PACK_SWAP_BYTES, swapBytes);
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, oldPackBuffer);
        }
    }
}
