package veilbridge;

import java.util.Objects;

/** Veil 4.3.2's packed dynamic output numbering, excluding the main color at zero. */
public final class DynamicOutputLayout {
    private static final int ALL = (1 << DynamicAttachments.Attachment.values().length) - 1;
    private final int mask;
    public DynamicOutputLayout(int mask) {
        if ((mask & ~ALL) != 0) throw new IllegalArgumentException("Unknown buffer mask bits");
        this.mask = mask;
    }
    public int mask() { return mask; }
    public int dynamicCount() { return Integer.bitCount(mask); }
    public int colorAttachmentCount() { return 1 + dynamicCount(); }
    /** Veil 4.3.2 fragment output declarations; assignments must be supplied by the caller. */
    public String fragmentDeclarations() {
        StringBuilder out = new StringBuilder();
        for (DynamicAttachments.Attachment type : DynamicAttachments.Attachment.values()) {
            int location = location(type);
            if (location >= 0) out.append("layout(location = ").append(location)
                .append(") out vec4 ").append(type.sourceName).append(";\n");
        }
        return out.toString();
    }

    /** Returns -1 when inactive, otherwise the shader output location starting at one. */
    public int location(DynamicAttachments.Attachment type) {
        int ordinal = Objects.requireNonNull(type).ordinal();
        int bit = 1 << ordinal;
        return (mask & bit) == 0 ? -1 : 1 + Integer.bitCount(mask & (bit - 1));
    }
}
