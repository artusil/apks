package bridge;

import java.nio.ByteBuffer;
import java.util.Objects;

/** Copy tightly packed 8-bit RGBA rows. No color-space or alpha conversion. */
public final class PixelRows {
    private PixelRows() {}
    public static int byteSize(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Non-positive dimensions");
        return Math.multiplyExact(Math.multiplyExact(width, height), 4);
    }
    /** Copies without changing buffer position. Source and destination must not alias. */
    public static void copy(ByteBuffer source, ByteBuffer dest, int width, int height, boolean flipY) {
        Objects.requireNonNull(source); Objects.requireNonNull(dest);
        int size = byteSize(width, height);
        if (source == dest) throw new IllegalArgumentException("Buffers must not alias");
        if (source.remaining() < size || dest.remaining() < size) throw new IllegalArgumentException("Buffer too small");
        if (dest.isReadOnly()) throw new IllegalArgumentException("Read-only destination");
        int rowBytes = Math.multiplyExact(width, 4);
        int srcPos = source.position(), dstPos = dest.position();
        for (int y = 0; y < height; y++) {
            int srcRow = srcPos + (flipY ? height - 1 - y : y) * rowBytes;
            int dstRow = dstPos + y * rowBytes;
            for (int x = 0; x < rowBytes; x++) dest.put(dstRow + x, source.get(srcRow + x));
        }
    }
}
