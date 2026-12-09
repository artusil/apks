package bridge;
import java.nio.ByteBuffer;
import java.util.Arrays;
public class PixelRowsTest {
    private static void check(boolean x) { if (!x) throw new AssertionError(); }
    public static void main(String[] args) {
        byte[] data = {99, 1,2,3,4, 5,6,7,8, 9,10,11,12, 13,14,15,16, 88};
        ByteBuffer src = ByteBuffer.wrap(data); src.position(1); src.limit(17);
        ByteBuffer dst = ByteBuffer.allocate(18); dst.position(1); dst.limit(17);
        PixelRows.copy(src, dst, 2, 2, true);
        check(Arrays.equals(Arrays.copyOfRange(dst.array(), 1, 17), new byte[]{9,10,11,12,13,14,15,16,1,2,3,4,5,6,7,8}));
        check(src.position() == 1 && dst.position() == 1);
        PixelRows.copy(src, dst, 2, 2, false);
        check(Arrays.equals(Arrays.copyOfRange(dst.array(), 1, 17), Arrays.copyOfRange(data, 1, 17)));
        try { PixelRows.copy(src, dst, 3, 2, false); throw new AssertionError(); } catch (IllegalArgumentException expected) {}
        try { PixelRows.byteSize(Integer.MAX_VALUE, 2); throw new AssertionError(); } catch (ArithmeticException expected) {}
        try { PixelRows.copy(src, src, 2, 2, false); throw new AssertionError(); } catch (IllegalArgumentException expected) {}
        System.out.println("Pixel row tests passed");
    }
}
