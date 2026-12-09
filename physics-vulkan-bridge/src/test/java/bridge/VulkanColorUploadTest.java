package bridge;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VK10;

public final class VulkanColorUploadTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void invalid(Runnable fn) { try { fn.run(); throw new AssertionError(); } catch (IllegalArgumentException expected) {} }
    public static void main(String[] args) throws Exception {
        invalid(() -> new VulkanColorUpload(0, 1));
        VulkanColorUpload u = new VulkanColorUpload(3,2);
        VulkanImage img = u.image();
        check(img.format == VK10.VK_FORMAT_R8G8B8A8_UNORM && img.usage == 6 && img.clamp && !img.linear);
        invalid(() -> u.upload(ByteBuffer.allocate(24)));
        invalid(() -> u.upload(ByteBuffer.allocateDirect(23)));
        ByteBuffer input = ByteBuffer.allocateDirect(25); input.position(1);
        u.upload(input);
        check(img.rowLength == 3 && img.uploads == 1 && img.lastBuffer == input && input.position() == 1);
        AtomicBoolean rejected = new AtomicBoolean();
        Thread wrong = new Thread(() -> { try { u.close(); } catch (IllegalStateException expected) { rejected.set(true); } });
        wrong.start(); wrong.join(); check(rejected.get() && img.frees == 0);
        u.close(); u.close(); check(img.frees == 1);
        try { u.upload(input); throw new AssertionError(); } catch (IllegalStateException expected) {}
        System.out.println("Vulkan upload adapter tests passed");
    }
}
