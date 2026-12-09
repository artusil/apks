package bridge;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GLCapabilities;

/** Exercises the actual LWJGL provider, including restoration of a previous context. */
public final class GlContextIntegrationTest {
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    public static void main(String[] args) {
        check(GLFW.glfwInit(), "GLFW init");
        long original = 0;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            original = GLFW.glfwCreateWindow(1, 1, "original", 0, 0);
            check(original != 0, "original window");
            GLFW.glfwMakeContextCurrent(original);
            GLCapabilities before = GL.createCapabilities();
            try (ContextLease ignored = ContextLease.open(new LwjglContextDriver())) {
                check(GLFW.glfwGetCurrentContext() != original, "context not switched");
                check(GL.getCapabilities() != before, "capabilities not switched");
                check(GL11C.glGetString(GL11C.GL_VERSION) != null, "no GL version");
            }
            check(GLFW.glfwGetCurrentContext() == original, "previous context not restored");
            check(GL.getCapabilities() == before, "previous capabilities not restored");
            GLFW.glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            try (ContextLease ignored = ContextLease.open(new LwjglContextDriver())) {
                check(GLFW.glfwGetCurrentContext() != 0, "context not current");
            }
            check(GLFW.glfwGetCurrentContext() == 0, "empty context not restored");
            System.out.println("GL context integration test passed");
        } finally {
            GL.setCapabilities(null);
            GLFW.glfwMakeContextCurrent(0);
            if (original != 0) GLFW.glfwDestroyWindow(original);
            GLFW.glfwTerminate();
        }
    }
}
