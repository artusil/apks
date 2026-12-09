package veilbridge;

import java.util.Objects;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import static org.lwjgl.vulkan.VK10.*;

/** Device capability checks only. This does not allocate resources or create a pipeline. */
public final class AttachmentSupport {
    private AttachmentSupport() {}

    /**
     * Checks the device's advertised optimal-tiling attachment and sampled-image
     * support and its maximum color attachment count. Actual image format/extent,
     * sample count and image-creation support still require vkGetPhysicalDeviceImageFormatProperties.
     */
    public static void requireColorSampling(VkPhysicalDevice physicalDevice, int[] formats) {
        Objects.requireNonNull(physicalDevice, "physicalDevice");
        Objects.requireNonNull(formats, "formats");
        if (formats.length == 0) throw new IllegalArgumentException("No formats");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
            vkGetPhysicalDeviceProperties(physicalDevice, properties);
            if (formats.length > properties.limits().maxColorAttachments())
                throw new UnsupportedOperationException("Insufficient maxColorAttachments");
            VkFormatProperties formatProperties = VkFormatProperties.malloc(stack);
            int required = VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT;
            for (int format : formats) {
                vkGetPhysicalDeviceFormatProperties(physicalDevice, format, formatProperties);
                if ((formatProperties.optimalTilingFeatures() & required) != required)
                    throw new UnsupportedOperationException("Unsupported color attachment format " + format);
            }
        }
    }
}
