package bridge;

import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBufferImageCopy;
import org.lwjgl.vulkan.VkBufferMemoryBarrier;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import static org.lwjgl.vulkan.VK10.*;

/** Records a D32 depth image-to-buffer copy; caller owns all objects and synchronization. */
public final class VulkanDepthCopy {
    private VulkanDepthCopy() {}

    /**
     * Record outside a render pass. Image must be single-sampled D32_SFLOAT, on this
     * queue, created with TRANSFER_SRC usage and currently in DEPTH_STENCIL_ATTACHMENT_OPTIMAL.
     * Buffer must have TRANSFER_DST usage, be host-visible and have enough space at offset.
     * The caller must submit/wait, invalidate non-coherent memory before reading, and ensure
     * no overlapping use of either resource. This does not submit or wait. Only one mip/layer
     * is copied. Image layout is returned to its original value in the same command buffer.
     */
    public static void record(VkCommandBuffer command, VulkanImage image, long buffer,
                              long bufferOffset, long availableBytes) {
        if (command == null || image == null) throw new NullPointerException();
        if (buffer == VK_NULL_HANDLE || bufferOffset < 0 || (bufferOffset & 3) != 0)
            throw new IllegalArgumentException("Invalid buffer or offset");
        long bytes = (long) PixelRows.byteSize(image.width, image.height);
        if (availableBytes < bytes) throw new IllegalArgumentException("Insufficient buffer space");
        if (image.format != VK_FORMAT_D32_SFLOAT)
            throw new IllegalArgumentException("Only single-aspect D32_SFLOAT depth is supported");
        if (image.getCurrentLayout() != VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
            throw new IllegalStateException("Unexpected tracked depth layout");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack);
            barrier.get(0).sType(VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER)
                .srcAccessMask(VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT)
                .dstAccessMask(VK_ACCESS_TRANSFER_READ_BIT)
                .oldLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL)
                .newLayout(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image.getId());
            barrier.get(0).subresourceRange().aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT)
                .baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1);
            vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,
                VK_PIPELINE_STAGE_TRANSFER_BIT, 0, null, null, barrier);
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
            region.get(0).bufferOffset(bufferOffset).bufferRowLength(0).bufferImageHeight(0);
            region.get(0).imageSubresource().aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT)
                .mipLevel(0).baseArrayLayer(0).layerCount(1);
            region.get(0).imageOffset().set(0, 0, 0);
            region.get(0).imageExtent().set(image.width, image.height, 1);
            vkCmdCopyImageToBuffer(command, image.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, buffer, region);
            barrier.get(0).srcAccessMask(VK_ACCESS_TRANSFER_READ_BIT)
                .dstAccessMask(VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT)
                .oldLayout(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)
                .newLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);
            VkBufferMemoryBarrier.Buffer hostBarrier = VkBufferMemoryBarrier.calloc(1, stack);
            hostBarrier.get(0).sType(VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER)
                .srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .buffer(buffer).offset(bufferOffset).size(bytes);
            vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TRANSFER_BIT,
                VK_PIPELINE_STAGE_ALL_COMMANDS_BIT | VK_PIPELINE_STAGE_HOST_BIT, 0, null, hostBarrier, barrier);
        }
    }
}
