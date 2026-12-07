package ru.apks.vulkanrust;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/** Native path is optional: unsupported inputs or platforms use VulkanMod's original code. */
public final class NativeBlur {
    private static final String EXPECTED = "8b4edd56f05e84ee548a04d0f923190904edc0327990673c8775c19916ccf100";
    private static final boolean AVAILABLE = load();
    private NativeBlur() {}
    private static native boolean blurNative(int[] buffer, int[] temp, int width, int radius);

    private static boolean load() {
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
            if (!arch.equals("amd64") && !arch.equals("x86_64")) return false;
            String library = os.startsWith("windows") ? "vulkan_rust_blur.dll" :
                             os.equals("linux") ? "libvulkan_rust_blur.so" : null;
            if (library == null) return false;
            try (InputStream target = NativeBlur.class.getClassLoader().getResourceAsStream("net/vulkanmod/render/chunk/build/color/BoxBlur.class")) {
                if (target == null || !EXPECTED.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(target.readAllBytes())))) {
                    System.err.println("[Vulkan Rust Blur] Unknown VulkanMod BoxBlur; using Java implementation.");
                    return false;
                }
            }
            try (InputStream lib = NativeBlur.class.getResourceAsStream("/natives/" + library)) {
                if (lib == null) return false;
                Path file = Files.createTempFile("vulkan-rust-blur-", library);
                Files.copy(lib, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                file.toFile().deleteOnExit();
                System.load(file.toAbsolutePath().toString());
            }
            System.out.println("[Vulkan Rust Blur] Native biome color blur enabled.");
            return true;
        } catch (Exception | LinkageError e) {
            System.err.println("[Vulkan Rust Blur] Native blur unavailable; using Java: " + e);
            return false;
        }
    }

    public static boolean tryBlur(int[] buffer, int[] temp, int width, int radius) {
        if (!AVAILABLE || buffer == null || temp == null || buffer == temp || width < 1 || width > 4096 || radius < 0 || radius > 256) return false;
        long total = (long) width + 2L * radius;
        if (total * total > buffer.length || total * total > temp.length) return false;
        try { return blurNative(buffer, temp, width, radius); }
        catch (LinkageError e) { return false; }
    }
}
