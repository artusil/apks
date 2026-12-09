package bridge;

import java.nio.ByteBuffer;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;

/** Real Mesa/OpenGL readback through the pipeline to a fake VulkanImage. Not a Vulkan test. */
public final class ColorFrameTransferGlTest {
    private static void check(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
    public static void main(String[] args) {
        check(GLFW.glfwInit(), "GLFW init");
        long window = 0;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
            window = GLFW.glfwCreateWindow(2, 2, "transfer test", 0, 0);
            check(window != 0, "window");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            GL11C.glDisable(GL11C.GL_DITHER);
            GL11C.glClearColor(1, 0, 0, 1);
            GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT);
            GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
            GL11C.glScissor(0, 1, 2, 1);
            GL11C.glClearColor(0, 0, 1, 1);
            GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT);
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
            VulkanImage fake;
            try (ColorFrameTransfer transfer = new ColorFrameTransfer(2, 2, true)) {
                fake = transfer.target().image();
                transfer.capture();
                check(fake.uploads == 1 && fake.rowLength == 2, "upload arguments");
                ByteBuffer b = fake.lastBuffer;
                for (int x = 0; x < 2; x++) {
                    int top = x * 4, bottom = 8 + x * 4;
                    check((b.get(top) & 255) == 0 && (b.get(top + 2) & 255) == 255, "top blue");
                    check((b.get(bottom) & 255) == 255 && (b.get(bottom + 2) & 255) == 0, "bottom red");
                    check((b.get(top + 3) & 255) == 255 && (b.get(bottom + 3) & 255) == 255, "alpha");
                }
                check(GL11C.glGetError() == GL11C.GL_NO_ERROR, "GL error");
                GL11C.glReadBuffer(GL11C.GL_NONE);
                try {
                    transfer.capture();
                    throw new AssertionError("Invalid read buffer should fail");
                } catch (IllegalStateException expected) {
                    check(expected.getMessage().contains("readback failed"), "wrong error");
                }
                check(fake.uploads == 1, "failed readback must not schedule upload");
            }
            check(fake.frees == 1, "image not released");
            System.out.println("GL-to-fake-Vulkan transfer test passed");
        } finally {
            GL.setCapabilities(null);
            GLFW.glfwMakeContextCurrent(0);
            if (window != 0) GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }
}
