package veilbridge;

import java.util.Objects;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkClearValue;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRenderPassBeginInfo;
import static org.lwjgl.vulkan.VK10.*;

/** Unconnected VulkanMod RenderPass adapter for a Veil attachment set. */
public final class VulkanModDynamicPass extends RenderPass implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final Framebuffer target;
    private final DynamicAttachmentSet attachments;
    private boolean closed;
    private boolean recording;

    /**
     * The target and attachment set must describe the same color/depth views and
     * extents, and live longer than this pass and all associated GPU commands.
     * Parent constructor creates a separate single-target pass which is never
     * begun here and is retired through RenderPass.cleanUp().
     */
    public VulkanModDynamicPass(Framebuffer target, DynamicAttachmentSet attachments) {
        super(Objects.requireNonNull(target), new AttachmentInfo(AttachmentInfo.Type.COLOR, target.getFormat()),
              target.getDepthAttachment() == null ? null : new AttachmentInfo(AttachmentInfo.Type.DEPTH, target.getDepthFormat()));
        this.target = target;
        this.attachments = Objects.requireNonNull(attachments);
        if (target.getWidth() != attachments.width || target.getHeight() != attachments.height) {
            super.cleanUp();
            throw new IllegalArgumentException("Framebuffer extent mismatch");
        }
    }

    public int colorAttachmentCount() { checkOpen(); return attachments.layout().colorAttachmentCount(); }
    public void requireBlendSupport() { checkOpen(); attachments.requireBlendSupport(); }

    /** Pipeline variants must use this pass instance as part of their cache key. */
    @Override public long getId() {
        checkOpen();
        return attachments.pass().renderPass();
    }

    /**
     * Records begin directly; do NOT call Framebuffer.beginRenderPass because
     * it would construct a one-color framebuffer. Before calling, caller must
     * end any previous pass, set up synchronization and tracked image layouts,
     * use matching MRT-capable pipelines, and supply one vec4 clear per active
     * dynamic attachment, packed in output-location order. VulkanMod's usual
     * pipeline creates only one color blend state, so it cannot be used here
     * unmodified. This method does not implement that pipeline change.
     */
    public void begin(VkCommandBuffer command, float[] dynamicClearValues) {
        checkOpen();
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(dynamicClearValues, "dynamicClearValues");
        int count = attachments.layout().colorAttachmentCount();
        if (dynamicClearValues.length != (count - 1) * 4) throw new IllegalArgumentException("Wrong clear value count");
        Renderer renderer = Renderer.getInstance();
        if (recording || !renderer.isRecording() || renderer.getBoundRenderPass() != null || renderer.getBoundFramebuffer() != null)
            throw new IllegalStateException("Renderer is not ready for a new pass");
        if (command != renderer.getCommandBuffer()) throw new IllegalArgumentException("Not the current command buffer");
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkClearValue.Buffer clears = VkClearValue.calloc(count, stack);
            for (int i = 1; i < count; i++) {
                for (int c = 0; c < 4; c++) clears.get(i).color().float32(c, dynamicClearValues[(i - 1) * 4 + c]);
            }
            VkRenderPassBeginInfo info = VkRenderPassBeginInfo.calloc(stack)
                .sType(VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO)
                .renderPass(attachments.pass().renderPass()).framebuffer(attachments.pass().framebuffer())
                .pClearValues(clears);
            info.renderArea().offset().set(0, 0);
            info.renderArea().extent().set(attachments.width, attachments.height);
            vkCmdBeginRenderPass(command, info, VK_SUBPASS_CONTENTS_INLINE);
            recording = true;
            renderer.setBoundFramebuffer(target);
            renderer.setBoundRenderPass(this);
        }
    }

    @Override public void endRenderPass(VkCommandBuffer command) {
        checkOpen();
        if (!recording || command != Renderer.getInstance().getCommandBuffer())
            throw new IllegalStateException("Pass not active on current command buffer");
        vkCmdEndRenderPass(command);
        recording = false;
        Renderer.getInstance().setBoundRenderPass(null);
        // The parent renderer clears its bound framebuffer after this callback.
        // Main/depth final layouts equal their validated initial tracked layouts.
    }

    private void checkOpen() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Render thread required");
        if (closed) throw new IllegalStateException("Pass closed");
    }
    /** Caller must retire cached pipeline variants and wait for all GPU uses. */
    @Override public void close() {
        checkOpen();
        if (recording) throw new IllegalStateException("Pass is recording");
        closed = true;
        super.cleanUp();
    }
}
