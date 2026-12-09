package bridge;

import java.nio.ByteBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.system.MemoryUtil;

/** Real offscreen GL test under Xvfb/Mesa; does not test Vulkan or Minecraft. */
public final class GlReadbackIntegrationTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        check(GLFW.glfwInit(), "GLFW initialization");
        long window = 0;
        ByteBuffer pixels = null;
        int pbo = 0;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
            window = GLFW.glfwCreateWindow(4, 4, "readback test", 0, 0);
            check(window != 0, "window creation");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            GL11C.glDisable(GL11C.GL_DITHER);
            GL11C.glClearColor(1.0f, 0.0f, 0.0f, 1.0f);
            check(GL11C.glGetInteger(GL11C.GL_DEPTH_BITS) > 0, "depth buffer missing");
            GL11C.glClearDepth(0.25);
            GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT | GL11C.GL_DEPTH_BUFFER_BIT);
            pbo = GL15C.glGenBuffers();
            GL15C.glBindBuffer(GL21C.GL_PIXEL_PACK_BUFFER, pbo);
            GL15C.glBufferData(GL21C.GL_PIXEL_PACK_BUFFER, 256, GL15C.GL_STREAM_READ);
            GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 8);
            GL11C.glPixelStorei(GL11C.GL_PACK_ROW_LENGTH, 9);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_ROWS, 2);
            GL11C.glPixelStorei(GL11C.GL_PACK_SKIP_PIXELS, 3);
            GL11C.glPixelStorei(GL11C.GL_PACK_SWAP_BYTES, GL11C.GL_TRUE);
            pixels = MemoryUtil.memAlloc(4 * 4 * 4 + 2);
            pixels.position(1).limit(65);
            GlReadback.readRgba8(4, 4, pixels);
            check(pixels.position() == 1, "position changed");
            for (int i = 1; i < 65; i += 4) {
                check((pixels.get(i) & 255) == 255 && pixels.get(i + 1) == 0 && pixels.get(i + 2) == 0 && (pixels.get(i + 3) & 255) == 255, "unexpected pixel at " + i);
            }
            check(GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING) == pbo, "pack buffer not restored");
            check(GL11C.glGetInteger(GL11C.GL_PACK_ALIGNMENT) == 8, "alignment not restored");
            check(GL11C.glGetInteger(GL11C.GL_PACK_ROW_LENGTH) == 9, "row length not restored");
            check(GL11C.glGetInteger(GL11C.GL_PACK_SKIP_ROWS) == 2, "skip rows not restored");
            check(GL11C.glGetInteger(GL11C.GL_PACK_SKIP_PIXELS) == 3, "skip pixels not restored");
            GlReadback.readDepth32f(4, 4, pixels);
            pixels.order(java.nio.ByteOrder.nativeOrder());
            for (int i = 1; i < 65; i += 4)
                check(Math.abs(pixels.getFloat(i) - 0.25f) < 0.0001f, "unexpected depth at " + i);
            check(GL11C.glGetInteger(GL11C.GL_PACK_SWAP_BYTES) == GL11C.GL_TRUE, "swap bytes not restored");
            check(GL11C.glGetInteger(GL21C.GL_PIXEL_PACK_BUFFER_BINDING) == pbo, "pack buffer not restored after depth");
            check(GL11C.glGetError() == GL11C.GL_NO_ERROR, "OpenGL error");
            System.out.println("GL readback integration test passed");
        } finally {
            if (pixels != null) MemoryUtil.memFree(pixels.position(0));
            if (pbo != 0) GL15C.glDeleteBuffers(pbo);
            GL.setCapabilities(null);
            GLFW.glfwMakeContextCurrent(0);
            if (window != 0) GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }
}
