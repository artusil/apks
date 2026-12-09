package bridge;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

/** Experimental Windows/X11 auxiliary context provider, not hooked into any mod. */
public final class LwjglContextDriver implements ContextLease.Driver {
    @Override public long currentContext() { return GLFW.glfwGetCurrentContext(); }
    @Override public Object currentCapabilities() {
        try { return GL.getCapabilities(); } catch (IllegalStateException e) { return null; }
    }
    @Override public long createHiddenContext() {
        // GLFW window hints are global. Call only on GLFW's main thread after game window creation.
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        try { return GLFW.glfwCreateWindow(1, 1, "Physics bridge", 0, 0); }
        finally { GLFW.glfwDefaultWindowHints(); }
    }
    @Override public void makeCurrent(long window) {
        GLFW.glfwMakeContextCurrent(window);
        if (GLFW.glfwGetCurrentContext() != window)
            throw new IllegalStateException("GLFW did not make the requested context current");
    }
    @Override public Object createCapabilities() { return GL.createCapabilities(); }
    @Override public void setCapabilities(Object capabilities) { GL.setCapabilities((GLCapabilities) capabilities); }
    @Override public void destroyWindow(long window) { GLFW.glfwDestroyWindow(window); }
}
