package bridge;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
public class OffscreenFrameBridgeTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        check(GLFW.glfwInit());
        long window = 0;
        try {
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            window = GLFW.glfwCreateWindow(1,1,"previous",0,0); check(window != 0);
            GLFW.glfwMakeContextCurrent(window); var previous = GL.createCapabilities();
            VulkanImage fake;
            try (OffscreenFrameBridge bridge = new OffscreenFrameBridge(2,2,true)) {
                check(GLFW.glfwGetCurrentContext() != window);
                fake = bridge.color().image();
                bridge.frame(() -> { GL11C.glClearColor(0,1,0,1); GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT); });
                check(fake.uploads == 1 && (fake.lastBuffer.get(1)&255) == 255);
                try { bridge.frame(() -> { throw new IllegalStateException("draw failed"); }); throw new AssertionError(); }
                catch (IllegalStateException expected) {}
                check(fake.uploads == 1);
            }
            check(fake.frees == 1);
            check(GLFW.glfwGetCurrentContext() == window && GL.getCapabilities() == previous);
            System.out.println("Offscreen frame bridge test passed with fake Vulkan receiver");
        } finally {
            GL.setCapabilities(null); GLFW.glfwMakeContextCurrent(0);
            if (window != 0) GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }
}
