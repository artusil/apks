package veilbridge;

import java.nio.LongBuffer;
import java.util.Objects;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import static org.lwjgl.vulkan.VK10.*;

/** Unintegrated Vulkan attachment allocation, independent of VulkanMod's image builder. */
public final class NativeAttachment implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final VkDevice device;
    public final int width, height, format;
    private long image, memory, view;

    /**
     * Allocates one optimal tiled, single-sample color image and view. The caller
     * owns the device lifetime and must check maxColorAttachments for the entire
     * render pass. No queue ownership transfer or image transition is performed.
     */
    public NativeAttachment(VkPhysicalDevice physicalDevice, VkDevice device, int width, int height, int format) {
        Objects.requireNonNull(physicalDevice, "physicalDevice");
        this.device = Objects.requireNonNull(device, "device");
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid extent");
        this.width = width; this.height = height; this.format = format;
        int usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkFormatProperties fmt = VkFormatProperties.malloc(stack);
            vkGetPhysicalDeviceFormatProperties(physicalDevice, format, fmt);
            int features = VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT;
            if ((fmt.optimalTilingFeatures() & features) != features)
                throw new UnsupportedOperationException("Unsupported attachment format " + format);
            VkImageFormatProperties limits = VkImageFormatProperties.malloc(stack);
            int status = vkGetPhysicalDeviceImageFormatProperties(physicalDevice, format, VK_IMAGE_TYPE_2D,
                VK_IMAGE_TILING_OPTIMAL, usage, 0, limits);
            if (status != VK_SUCCESS || width > limits.maxExtent().width() || height > limits.maxExtent().height()
                || limits.maxMipLevels() < 1 || limits.maxArrayLayers() < 1
                || (limits.sampleCounts() & VK_SAMPLE_COUNT_1_BIT) == 0)
                throw new UnsupportedOperationException("Unsupported image format or extent: " + status);
            VkImageCreateInfo imageInfo = VkImageCreateInfo.calloc(stack).sType(VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO)
                .imageType(VK_IMAGE_TYPE_2D).format(format).mipLevels(1).arrayLayers(1)
                .samples(VK_SAMPLE_COUNT_1_BIT).tiling(VK_IMAGE_TILING_OPTIMAL).usage(usage)
                .sharingMode(VK_SHARING_MODE_EXCLUSIVE).initialLayout(VK_IMAGE_LAYOUT_UNDEFINED);
            imageInfo.extent().set(width, height, 1);
            LongBuffer result = stack.mallocLong(1);
            status = vkCreateImage(device, imageInfo, null, result);
            if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateImage: " + status);
            image = result.get(0);
            try {
                VkMemoryRequirements requirements = VkMemoryRequirements.malloc(stack);
                vkGetImageMemoryRequirements(device, image, requirements);
                if (requirements.size() > limits.maxResourceSize())
                    throw new UnsupportedOperationException("Image exceeds maxResourceSize");
                VkPhysicalDeviceMemoryProperties memProps = VkPhysicalDeviceMemoryProperties.malloc(stack);
                vkGetPhysicalDeviceMemoryProperties(physicalDevice, memProps);
                int index = -1;
                for (int i = 0; i < memProps.memoryTypeCount(); i++) {
                    if ((requirements.memoryTypeBits() & (1 << i)) != 0 &&
                        (memProps.memoryTypes(i).propertyFlags() & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT) != 0) {
                        index = i; break;
                    }
                }
                if (index < 0) throw new UnsupportedOperationException("No device-local memory type");
                VkMemoryAllocateInfo alloc = VkMemoryAllocateInfo.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO).allocationSize(requirements.size()).memoryTypeIndex(index);
                status = vkAllocateMemory(device, alloc, null, result);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkAllocateMemory: " + status);
                memory = result.get(0);
                status = vkBindImageMemory(device, image, memory, 0);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkBindImageMemory: " + status);
                VkImageViewCreateInfo viewInfo = VkImageViewCreateInfo.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO).image(image)
                    .viewType(VK_IMAGE_VIEW_TYPE_2D).format(format);
                viewInfo.subresourceRange().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).baseMipLevel(0)
                    .levelCount(1).baseArrayLayer(0).layerCount(1);
                status = vkCreateImageView(device, viewInfo, null, result);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateImageView: " + status);
                view = result.get(0);
            } catch (RuntimeException | Error failure) {
                destroy();
                throw failure;
            }
        }
    }
    public long image() { checkOpen(); return image; }
    public long view() { checkOpen(); return view; }
    private void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
    }
    private void checkOpen() {
        checkThread();
        if (image == VK_NULL_HANDLE) throw new IllegalStateException("Attachment closed");
    }
    private void destroy() {
        if (view != VK_NULL_HANDLE) vkDestroyImageView(device, view, null);
        if (image != VK_NULL_HANDLE) vkDestroyImage(device, image, null);
        if (memory != VK_NULL_HANDLE) vkFreeMemory(device, memory, null);
        view = image = memory = VK_NULL_HANDLE;
    }
    /** All GPU accesses, framebuffers, descriptors and image views must be retired first. */
    @Override public void close() { checkThread(); destroy(); }
}
