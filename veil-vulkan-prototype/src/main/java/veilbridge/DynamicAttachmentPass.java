package veilbridge;

import java.nio.LongBuffer;
import java.util.Objects;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkAttachmentDescription;
import org.lwjgl.vulkan.VkAttachmentReference;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkFramebufferCreateInfo;
import org.lwjgl.vulkan.VkRenderPassCreateInfo;
import org.lwjgl.vulkan.VkSubpassDependency;
import org.lwjgl.vulkan.VkSubpassDescription;
import static org.lwjgl.vulkan.VK10.*;

/** Standalone color-only MRT render-pass and framebuffer primitive; no game hooks. */
public final class DynamicAttachmentPass implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final VkDevice device;
    private long renderPass;
    private long framebuffer;

    /**
     * Creates one color attachment per format/view, in the same order. The caller
     * owns the views/images, verifies device limits and color/sampling format
     * support, and supplies same-sized single-sample images with COLOR_ATTACHMENT
     * and SAMPLED usage. Each pass discards old contents, clears the attachments,
     * and ends in SHADER_READ_ONLY_OPTIMAL. No depth attachment is present.
     * All GPU use must have completed before creating replacement or closing.
     */
    public DynamicAttachmentPass(VkDevice device, int width, int height,
                                 int[] formats, long[] imageViews) {
        this(device, width, height, formats, imageViews, false);
    }

    /** When preserveFirst is true, attachment zero must already be in color-attachment layout. */
    public DynamicAttachmentPass(VkDevice device, int width, int height,
                                 int[] formats, long[] imageViews, boolean preserveFirst) {
        this.device = Objects.requireNonNull(device, "device");
        Objects.requireNonNull(formats, "formats");
        Objects.requireNonNull(imageViews, "imageViews");
        if (width <= 0 || height <= 0 || formats.length == 0 || formats.length != imageViews.length)
            throw new IllegalArgumentException("Invalid framebuffer inputs");
        for (long view : imageViews) if (view == VK_NULL_HANDLE) throw new IllegalArgumentException("Null image view");

        try (MemoryStack stack = MemoryStack.stackPush()) {
            int count = formats.length;
            VkAttachmentDescription.Buffer descriptions = VkAttachmentDescription.calloc(count, stack);
            VkAttachmentReference.Buffer references = VkAttachmentReference.calloc(count, stack);
            for (int i = 0; i < count; i++) {
                descriptions.get(i).format(formats[i]).samples(VK_SAMPLE_COUNT_1_BIT)
                    .loadOp(VK_ATTACHMENT_LOAD_OP_CLEAR).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
                    .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_DONT_CARE).stencilStoreOp(VK_ATTACHMENT_STORE_OP_DONT_CARE)
                    .initialLayout(VK_IMAGE_LAYOUT_UNDEFINED).finalLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
                if (i == 0 && preserveFirst) {
                    descriptions.get(i).loadOp(VK_ATTACHMENT_LOAD_OP_LOAD)
                        .initialLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL)
                        .finalLayout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
                }
                references.get(i).attachment(i).layout(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
            }
            VkSubpassDescription.Buffer subpass = VkSubpassDescription.calloc(1, stack);
            subpass.get(0).pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS).colorAttachmentCount(count)
                .pColorAttachments(references);
            VkSubpassDependency.Buffer dependencies = VkSubpassDependency.calloc(2, stack);
            dependencies.get(0).srcSubpass(VK_SUBPASS_EXTERNAL).dstSubpass(0)
                .srcStageMask(VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT)
                .dstStageMask(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT)
                .srcAccessMask(VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT)
                .dstAccessMask(VK_ACCESS_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT).dependencyFlags(VK_DEPENDENCY_BY_REGION_BIT);
            dependencies.get(1).srcSubpass(0).dstSubpass(VK_SUBPASS_EXTERNAL)
                .srcStageMask(VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT)
                .dstStageMask(VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT)
                .srcAccessMask(VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT)
                .dstAccessMask(VK_ACCESS_SHADER_READ_BIT).dependencyFlags(VK_DEPENDENCY_BY_REGION_BIT);
            VkRenderPassCreateInfo passInfo = VkRenderPassCreateInfo.calloc(stack)
                .sType(VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO).pAttachments(descriptions)
                .pSubpasses(subpass).pDependencies(dependencies);
            LongBuffer result = stack.mallocLong(1);
            int status = vkCreateRenderPass(device, passInfo, null, result);
            if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateRenderPass: " + status);
            renderPass = result.get(0);
            try {
                VkFramebufferCreateInfo fbInfo = VkFramebufferCreateInfo.calloc(stack)
                    .sType(VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO).renderPass(renderPass)
                    .pAttachments(stack.longs(imageViews)).width(width).height(height).layers(1);
                status = vkCreateFramebuffer(device, fbInfo, null, result);
                if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateFramebuffer: " + status);
                framebuffer = result.get(0);
            } catch (RuntimeException | Error e) {
                vkDestroyRenderPass(device, renderPass, null);
                renderPass = VK_NULL_HANDLE;
                throw e;
            }
        }
    }

    public long renderPass() { checkOpen(); return renderPass; }
    public long framebuffer() { checkOpen(); return framebuffer; }
    private void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
    }
    private void checkOpen() {
        checkThread();
        if (renderPass == VK_NULL_HANDLE) throw new IllegalStateException("Pass closed");
    }
    /** Caller must wait until command buffers using both handles have completed. */
    @Override public void close() {
        checkThread();
        if (renderPass == VK_NULL_HANDLE) return;
        vkDestroyFramebuffer(device, framebuffer, null);
        vkDestroyRenderPass(device, renderPass, null);
        framebuffer = VK_NULL_HANDLE;
        renderPass = VK_NULL_HANDLE;
    }
}
