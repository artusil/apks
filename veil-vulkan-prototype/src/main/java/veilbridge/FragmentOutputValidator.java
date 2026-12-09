package veilbridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Conservative SPIR-V location check; does not establish rendering correctness. */
public final class FragmentOutputValidator {
    private static final int MAGIC = 0x07230203;
    private static final int OP_VARIABLE = 59, OP_DECORATE = 71;
    private static final int STORAGE_OUTPUT = 3, DECORATION_LOCATION = 30;
    private FragmentOutputValidator() {}

    /** Checks locations 0..dynamicCount exist as distinct directly decorated output variables. */
    public static void requireOutputs(ByteBuffer spirv, DynamicOutputLayout layout) {
        if (spirv == null || layout == null) throw new NullPointerException();
        ByteBuffer bytes = spirv.slice().order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.remaining() < 20 || (bytes.remaining() & 3) != 0 || bytes.getInt(0) != MAGIC)
            throw new IllegalArgumentException("Invalid SPIR-V header");
        int words = bytes.remaining() / 4;
        int bound = bytes.getInt(12);
        if (bound <= 0) throw new IllegalArgumentException("Invalid SPIR-V bound");
        Set<Integer> outputs = new HashSet<>();
        Map<Integer, Integer> locations = new HashMap<>();
        for (int pos = 5; pos < words;) {
            int instruction = bytes.getInt(pos * 4);
            int size = instruction >>> 16;
            int opcode = instruction & 0xffff;
            if (size == 0 || size > words - pos) throw new IllegalArgumentException("Invalid SPIR-V instruction");
            if (opcode == OP_VARIABLE && size >= 4 && bytes.getInt((pos + 3) * 4) == STORAGE_OUTPUT) {
                int id = bytes.getInt((pos + 2) * 4);
                if (id <= 0 || id >= bound) throw new IllegalArgumentException("Invalid output id");
                outputs.add(id);
            } else if (opcode == OP_DECORATE && size >= 4 && bytes.getInt((pos + 2) * 4) == DECORATION_LOCATION) {
                int id = bytes.getInt((pos + 1) * 4), location = bytes.getInt((pos + 3) * 4);
                if (id <= 0 || id >= bound || location < 0) throw new IllegalArgumentException("Invalid location decoration");
                Integer old = locations.put(id, location);
                if (old != null && old != location) throw new IllegalArgumentException("Conflicting output decorations");
            }
            pos += size;
        }
        Set<Integer> present = new HashSet<>();
        for (int id : outputs) {
            Integer location = locations.get(id);
            if (location != null && !present.add(location)) throw new IllegalArgumentException("Duplicate output location");
        }
        for (int i = 0; i < layout.colorAttachmentCount(); i++) {
            if (!present.contains(i)) throw new IllegalArgumentException("Missing fragment output location " + i);
        }
    }
}
