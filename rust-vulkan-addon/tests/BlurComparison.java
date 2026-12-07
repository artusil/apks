import java.util.Arrays;
import java.util.Random;
import net.vulkanmod.render.chunk.build.color.BoxBlur;
import ru.apks.vulkanrust.NativeBlur;

/** Compare both output arrays against the actual BoxBlur in the supported Vulkan JAR. */
public final class BlurComparison {
    public static void main(String[] args) {
        Random rand = new Random(142376L);
        int cases = 0;
        for (int width = 1; width <= 40; width++) for (int radius = 0; radius <= 8; radius++) {
            int n = (width + radius * 2) * (width + radius * 2) + 5;
            int[] a = new int[n], b = new int[n];
            for (int i = 0; i < n; i++) { a[i] = rand.nextInt(); b[i] = rand.nextInt(); }
            int[] expectedA = a.clone(), expectedB = b.clone();
            BoxBlur.blur(expectedA, expectedB, width, radius);
            if (!NativeBlur.tryBlur(a, b, width, radius)) throw new AssertionError("Native unavailable");
            if (!Arrays.equals(expectedA, a) || !Arrays.equals(expectedB, b))
                throw new AssertionError("Mismatch width=" + width + " radius=" + radius);
            cases++;
        }
        int[] a = new int[9];
        if (NativeBlur.tryBlur(a, a, 1, 1) || NativeBlur.tryBlur(a, new int[9], 0, 1) || NativeBlur.tryBlur(a, new int[2], 2, 2))
            throw new AssertionError("invalid inputs should fall back");
        System.out.println("Compared actual VulkanMod blur for " + cases + " randomized inputs.");
    }
}
