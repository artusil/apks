package bridge;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import net.vulkanmod.vulkan.texture.VulkanImage;
public final class ColorFrameTransferTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        AtomicBoolean fail = new AtomicBoolean();
        ColorFrameTransfer t = new ColorFrameTransfer(1, 2, true, (w,h,b) -> {
            if (fail.get()) throw new IllegalStateException("read failed");
            for (int i=0; i<8; i++) b.put(i, (byte)(i+1));
        });
        VulkanImage image = t.target().image();
        t.capture();
        ByteBuffer b = image.lastBuffer;
        for (int i=0; i<8; i++) check(b.get(i) == (byte)(i < 4 ? i+5 : i-3));
        check(image.uploads == 1 && image.rowLength == 1);
        fail.set(true);
        try { t.capture(); throw new AssertionError(); } catch (IllegalStateException expected) {}
        check(image.uploads == 1);
        AtomicBoolean rejected = new AtomicBoolean();
        Thread other = new Thread(() -> { try { t.capture(); } catch (IllegalStateException e) { rejected.set(true); } });
        other.start(); other.join(); check(rejected.get());
        t.close(); t.close(); check(image.frees == 1);
        try { t.capture(); throw new AssertionError(); } catch (IllegalStateException expected) {}
        System.out.println("Color transfer tests passed");
    }
}
