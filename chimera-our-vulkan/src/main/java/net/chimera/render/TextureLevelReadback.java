// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.render;

import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.queue.CommandPool;
import org.lwjgl.vulkan.VkBufferImageCopy;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_UNDEFINED;
import static org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
import static org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT;
import static org.lwjgl.vulkan.VK10.vkWaitForFences;
import static org.lwjgl.vulkan.VK10.vkCmdCopyImageToBuffer;

/**
 * Reads one mip level into client memory, as glGetTexImage does. VulkanMod's ImageUtil.downloadTexture reads only
 * level 0, at the texture's size, whatever the destination holds.
 */
public final class TextureLevelReadback {
    private TextureLevelReadback() {}

    /**
     * Copies only the part both cover. A level the image lacks, or texels of another size, leave the destination
     * as it was.
     */
    public static void read(VulkanImage image, int level, long destination, int width, int height, int texelBytes) {
        int copyWidth = Math.min(width, Math.max(1, image.width >> level));
        int copyHeight = Math.min(height, Math.max(1, image.height >> level));
        if (level < 0 || level >= image.mipLevels || image.formatSize != texelBytes
                || copyWidth <= 0 || copyHeight <= 0) {
            return;
        }
        long rowBytes = (long) copyWidth * texelBytes;
        try (MemoryStack stack = stackPush()) {
            LongBuffer buffer = stack.mallocLong(1);
            PointerBuffer allocation = stack.pointers(0L);
            MemoryManager.getInstance().createBuffer(rowBytes * copyHeight, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                    VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, buffer, allocation);
            try {
                copyLevel(stack, image, level, buffer.get(0), copyWidth, copyHeight);
                MemoryManager.MapAndCopy(allocation.get(0), data -> {
                    for (int row = 0; row < copyHeight; row++) {
                        MemoryUtil.memCopy(data.get(0) + row * rowBytes,
                                destination + (long) row * width * texelBytes, rowBytes);
                    }
                });
            } finally {
                MemoryManager.freeBuffer(buffer.get(0), allocation.get(0));
            }
        }
    }

    /** Restores the image's layout and waits for the GPU. */
    private static void copyLevel(MemoryStack stack, VulkanImage image, int level, long buffer, int width, int height) {
        ImageUploadHelper.INSTANCE.submitCommands();
        int previous = image.getCurrentLayout();
        CommandPool.CommandBuffer commands = DeviceManager.getGraphicsQueue().beginCommands();
        image.transitionImageLayout(stack, commands.getHandle(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
        region.imageSubresource().aspectMask(image.aspect).mipLevel(level).baseArrayLayer(0).layerCount(1);
        region.imageExtent().set(width, height, 1);
        vkCmdCopyImageToBuffer(commands.getHandle(), image.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                buffer, region);
        // as downloadTexture leaves it: a texture never laid out becomes readable
        image.transitionImageLayout(stack, commands.getHandle(),
                previous == VK_IMAGE_LAYOUT_UNDEFINED ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : previous);
        long fence = DeviceManager.getGraphicsQueue().submitCommands(commands);
        vkWaitForFences(DeviceManager.vkDevice, fence, true, -1L);
    }
}
