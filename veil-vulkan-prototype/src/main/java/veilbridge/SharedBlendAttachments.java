package veilbridge;

import java.util.Objects;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;

/** Builds the multi-attachment blend array needed by a Veil pipeline variant. */
public final class SharedBlendAttachments {
    private SharedBlendAttachments() {}

    /**
     * Allocates on the provided stack and copies one host blend state to every
     * attachment. This works without independentBlend because every state is
     * identical. The caller must ensure all formats support color attachment
     * blending if enabled, all shader outputs and color masks are appropriate,
     * and use the returned buffer before closing the stack. This does not patch
     * VulkanMod or create a graphics pipeline.
     */
    public static VkPipelineColorBlendAttachmentState.Buffer copy(
            MemoryStack stack, VkPipelineColorBlendAttachmentState host, int count) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(host, "host");
        if (count <= 0) throw new IllegalArgumentException("Invalid attachment count");
        VkPipelineColorBlendAttachmentState.Buffer result = VkPipelineColorBlendAttachmentState.calloc(count, stack);
        for (int i = 0; i < count; i++) result.get(i).set(host);
        return result;
    }
}
