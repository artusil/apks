package bridge;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL21C;
import org.lwjgl.system.MemoryUtil;
public final class GlCaptureTargetTest {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        check(GLFW.glfwInit());
        long window = 0; ByteBuffer b = null;
        try {
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
            GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
            window = GLFW.glfwCreateWindow(4,4,"FBO test",0,0); check(window != 0);
            GLFW.glfwMakeContextCurrent(window); GL.createCapabilities();
            GL11C.glViewport(1,1,3,3);
            b = MemoryUtil.memAlloc(16).order(ByteOrder.nativeOrder());
            ByteBuffer target = b;
            int unpack = GL15C.glGenBuffers();
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, unpack);
            try (GlCaptureTarget fbo = new GlCaptureTarget(2,2)) {
                check(GL11C.glGetInteger(GL21C.GL_PIXEL_UNPACK_BUFFER_BINDING) == unpack);
                check(GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) == 0);
                fbo.render(() -> {
                    GL11C.glClearColor(1,0,0,1); GL11C.glClearDepth(0.5);
                    GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT | GL11C.GL_DEPTH_BUFFER_BIT);
                    GlReadback.readRgba8(2,2,target);
                    check((target.get(0)&255)==255 && (target.get(1)&255)==0);
                    GlReadback.readDepth32f(2,2,target);
                    check(Math.abs(target.getFloat(0)-0.5f)<0.0001f);
                });
                int[] viewport = new int[4]; GL11C.glGetIntegerv(GL11C.GL_VIEWPORT,viewport);
                check(viewport[0]==1 && viewport[1]==1 && viewport[2]==3 && viewport[3]==3);
                check(GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) == 0);
                try { fbo.render(() -> { throw new IllegalStateException("expected"); }); throw new AssertionError(); }
                catch (IllegalStateException expected) {}
                check(GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) == 0);
            }
            GL15C.glBindBuffer(GL21C.GL_PIXEL_UNPACK_BUFFER, 0); GL15C.glDeleteBuffers(unpack);
            check(GL11C.glGetError()==GL11C.GL_NO_ERROR);
            System.out.println("GL capture target test passed");
        } finally {
            if (b != null) MemoryUtil.memFree(b);
            GL.setCapabilities(null); GLFW.glfwMakeContextCurrent(0);
            if (window != 0) GLFW.glfwDestroyWindow(window); GLFW.glfwTerminate();
        }
    }
}
