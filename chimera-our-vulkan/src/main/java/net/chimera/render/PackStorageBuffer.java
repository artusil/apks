// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.render;

import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.UniformBuffer;
import net.chimera.mixin.ChimeraBufferUsageAccessor;

import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT;
import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT;

/**
 * One pack storage buffer: a uniform buffer with storage usage, since VulkanMod binds buffer descriptors from
 * those. It never grows, as VulkanMod's capacity check would replace it with an empty one.
 */
public final class PackStorageBuffer extends UniformBuffer {
    public PackStorageBuffer(int size) {
        super(size, MemoryTypes.GPU_MEM);
    }

    /** The host constructor calls this virtual method after initializing the base usage field. */
    @Override
    public void createBuffer(long size) {
        ((ChimeraBufferUsageAccessor) (Object) this).chimera$setUsage(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
                | VK_BUFFER_USAGE_TRANSFER_DST_BIT | VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT);
        super.createBuffer(size);
    }

    /** Capacity is fixed: an implicit resize would discard pack-owned GPU data. */
    @Override
    public void checkCapacity(long size) {
        // VulkanMod asks for alignment-rounded capacity even though this descriptor uses offset zero.
    }

    /** Allocate first, then defer retirement of the old buffer using the host's frame queue. */
    public void recreate(int size) {
        PackStorageBuffer replacement = new PackStorageBuffer(size);
        freeBuffer();
        this.id = replacement.id;
        this.allocation = replacement.allocation;
        this.bufferSize = replacement.bufferSize;
        this.data = replacement.data;
        this.usedBytes = 0;
        this.offset = 0;
    }
}
