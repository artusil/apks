package veilbridge;

import java.util.Objects;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VkPhysicalDevice;
import static org.lwjgl.vulkan.VK10.*;

/** Explicit adapter to the checked-in VulkanMod framebuffer, not a game hook. */
public final class VulkanModTarget {
    private VulkanModTarget() {}

    /**
     * Caller must be on the Vulkan render thread, outside all render passes, and
     * ensure no GPU work uses the framebuffer or its images. Physical device
     * must be the device used by VulkanMod. The framebuffer must not be resized
     * or destroyed until the returned set, pipelines and all uses are retired.
     * This does not change VulkanMod's bound pass, pipeline or layout tracking.
     * Images must be single-sampled, support attachment use and be in the given
     * tracked layouts; those assumptions are not completely verifiable here.
     */
    public static DynamicAttachmentSet create(VkPhysicalDevice physicalDevice, Framebuffer target, int activeMask) {
        Objects.requireNonNull(physicalDevice, "physicalDevice");
        Objects.requireNonNull(target, "target");
        VulkanImage color = Objects.requireNonNull(target.getColorAttachment(), "color attachment");
        VulkanImage depth = target.getDepthAttachment();
        if (color.width != target.getWidth() || color.height != target.getHeight())
            throw new IllegalArgumentException("Color extent mismatch");
        if (color.getCurrentLayout() != VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
            throw new IllegalStateException("Main color must already be in color-attachment layout");
        if (depth != null) {
            if (depth.width != target.getWidth() || depth.height != target.getHeight())
                throw new IllegalArgumentException("Depth extent mismatch");
            if (depth.getCurrentLayout() != VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
                throw new IllegalStateException("Depth must already be in depth-attachment layout");
        }
        return new DynamicAttachmentSet(physicalDevice, Vulkan.getVkDevice(), target.getWidth(), target.getHeight(),
            color.format, color.getImageView(), activeMask,
            depth == null ? VK_FORMAT_UNDEFINED : depth.format,
            depth == null ? VK_NULL_HANDLE : depth.getImageView());
    }
}
