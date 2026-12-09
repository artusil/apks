package veilbridge.mixin;

import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.PipelineState;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import veilbridge.VulkanModDynamicPass;

/** Experimental pipeline hook; only applies to the explicitly selected Veil pass. */
@Mixin(value = GraphicsPipeline.class, remap = false)
public abstract class GraphicsPipelineMrtMixin {
    @Unique private int veilbridge$attachmentCount = 1;
    @Unique private VulkanModDynamicPass veilbridge$dynamicPass;

    @Inject(method = "createGraphicsPipeline", at = @At("HEAD"), remap = false)
    private void veilbridge$selectPass(PipelineState state, CallbackInfoReturnable<Long> callback) {
        RenderPass pass = ((PipelineStateAccessor) (Object) state).veilbridge$renderPass();
        veilbridge$dynamicPass = pass instanceof VulkanModDynamicPass dynamic ? dynamic : null;
        veilbridge$attachmentCount = veilbridge$dynamicPass == null ? 1 : veilbridge$dynamicPass.colorAttachmentCount();
    }

    @Redirect(method = "createGraphicsPipeline", at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/vulkan/VkPipelineColorBlendAttachmentState;calloc(ILorg/lwjgl/system/MemoryStack;)Lorg/lwjgl/vulkan/VkPipelineColorBlendAttachmentState$Buffer;"), remap = false)
    private VkPipelineColorBlendAttachmentState.Buffer veilbridge$allocate(int originalCount, MemoryStack stack) {
        return VkPipelineColorBlendAttachmentState.calloc(veilbridge$attachmentCount == 1 ? originalCount : veilbridge$attachmentCount, stack);
    }

    @ModifyArg(method = "createGraphicsPipeline", at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/vulkan/VkPipelineColorBlendStateCreateInfo;pAttachments(Lorg/lwjgl/vulkan/VkPipelineColorBlendAttachmentState$Buffer;)Lorg/lwjgl/vulkan/VkPipelineColorBlendStateCreateInfo;"), index = 0, remap = false)
    private VkPipelineColorBlendAttachmentState.Buffer veilbridge$copyHostBlend(VkPipelineColorBlendAttachmentState.Buffer states) {
        if (veilbridge$attachmentCount > 1) {
            if (states.get(0).blendEnable()) veilbridge$dynamicPass.requireBlendSupport();
            for (int i = 1; i < states.capacity(); i++) states.get(i).set(states.get(0));
        }
        return states;
    }
}
