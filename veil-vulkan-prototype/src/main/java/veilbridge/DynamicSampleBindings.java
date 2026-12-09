package veilbridge;

import java.nio.LongBuffer;
import java.util.Objects;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;
import static org.lwjgl.vulkan.VK10.*;

/** Vulkan descriptors for active dynamic images. Not integrated with Veil shader programs. */
public final class DynamicSampleBindings implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final VkDevice device;
    private long sampler, layout, pool, set;
    private boolean closed;

    /**
     * Creates one combined image sampler descriptor per active type, packed by
     * ordinal starting at binding zero (Veil output location minus one). The
     * shader must explicitly use this descriptor layout. Images must be in
     * SHADER_READ_ONLY_OPTIMAL when sampled. Caller owns synchronization and set
     * lifetime and must destroy pipelines referencing the layout before closing.
     */
    public DynamicSampleBindings(VkDevice device, DynamicAttachmentSet attachments) {
        this.device = Objects.requireNonNull(device);
        Objects.requireNonNull(attachments);
        int count = attachments.layout().dynamicCount();
        if (count == 0) throw new IllegalArgumentException("No dynamic attachments");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer result = stack.mallocLong(1);
            VkSamplerCreateInfo samplerInfo = VkSamplerCreateInfo.calloc(stack)
                .sType(VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO)
                .magFilter(VK_FILTER_NEAREST).minFilter(VK_FILTER_NEAREST)
                .mipmapMode(VK_SAMPLER_MIPMAP_MODE_NEAREST)
                .addressModeU(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                .addressModeV(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                .addressModeW(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
                .minLod(0f).maxLod(0f).maxAnisotropy(1f);
            int status = vkCreateSampler(device, samplerInfo, null, result);
            if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateSampler: " + status);
            sampler = result.get(0);
            try {
                VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(count, stack);
                for (int i = 0; i < count; i++) bindings.get(i).binding(i)
                    .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(1).stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
                VkDescriptorSetLayoutCreateInfo layoutInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO).pBindings(bindings);
                status = vkCreateDescriptorSetLayout(device, layoutInfo, null, result);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateDescriptorSetLayout: " + status);
                layout = result.get(0);
                VkDescriptorPoolSize.Buffer poolSize = VkDescriptorPoolSize.calloc(1, stack);
                poolSize.get(0).type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(count);
                VkDescriptorPoolCreateInfo poolInfo = VkDescriptorPoolCreateInfo.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO).maxSets(1).pPoolSizes(poolSize);
                status = vkCreateDescriptorPool(device, poolInfo, null, result);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateDescriptorPool: " + status);
                pool = result.get(0);
                VkDescriptorSetAllocateInfo alloc = VkDescriptorSetAllocateInfo.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO).descriptorPool(pool)
                    .pSetLayouts(stack.longs(layout));
                status = vkAllocateDescriptorSets(device, alloc, result);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkAllocateDescriptorSets: " + status);
                set = result.get(0);
                VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(count, stack);
                VkDescriptorImageInfo.Buffer imageInfos = VkDescriptorImageInfo.calloc(count, stack);
                for (DynamicAttachments.Attachment type : DynamicAttachments.Attachment.values()) {
                    int location = attachments.layout().location(type);
                    if (location < 0) continue;
                    int index = location - 1;
                    imageInfos.get(index).sampler(sampler).imageView(attachments.image(type).view())
                        .imageLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
                    VkDescriptorImageInfo.Buffer one = VkDescriptorImageInfo.create(imageInfos.get(index).address(), 1);
                    writes.get(index).sType(VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET).dstSet(set)
                        .dstBinding(index).dstArrayElement(0).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                        .descriptorCount(1).pImageInfo(one);
                }
                vkUpdateDescriptorSets(device, writes, null);
            } catch (RuntimeException | Error failure) {
                destroy();
                throw failure;
            }
        }
    }
    private void check() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (closed) throw new IllegalStateException("Bindings closed");
    }
    public long layout() { check(); return layout; }
    public long set() { check(); return set; }
    private void destroy() {
        if (pool != VK_NULL_HANDLE) vkDestroyDescriptorPool(device, pool, null);
        if (layout != VK_NULL_HANDLE) vkDestroyDescriptorSetLayout(device, layout, null);
        if (sampler != VK_NULL_HANDLE) vkDestroySampler(device, sampler, null);
        pool = layout = sampler = set = VK_NULL_HANDLE;
        closed = true;
    }
    /** Caller must ensure GPU work completed and pipelines no longer reference layout. */
    @Override public void close() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Owner thread required");
        if (!closed) destroy();
    }
}
