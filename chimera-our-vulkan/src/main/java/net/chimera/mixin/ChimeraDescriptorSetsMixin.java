// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.chimera.render.ChimeraTextureBindingState;
import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.At;

/** Apply pack sampler overrides both when checking and when updating descriptor sets. */
@Mixin(targets = "net.vulkanmod.vulkan.shader.Pipeline$DescriptorSets", remap = false)
public abstract class ChimeraDescriptorSetsMixin {
    @Shadow private Pipeline pipeline;

    /** The target pool hardcodes uniform and sampled-image types; storage descriptors need their real type. */
    @ModifyArg(method = "createDescriptorPool", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/vulkan/VkDescriptorPoolSize;type(I)Lorg/lwjgl/vulkan/VkDescriptorPoolSize;",
            ordinal = 0), index = 0, require = 1)
    private int chimera$bufferPoolType(int ignored, @Local(index = 4) int index) {
        return ((ChimeraPipelineBuffersAccessor) pipeline).chimera$getBuffers().get(index).getType();
    }

    @ModifyArg(method = "createDescriptorPool", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/vulkan/VkDescriptorPoolSize;type(I)Lorg/lwjgl/vulkan/VkDescriptorPoolSize;",
            ordinal = 1), index = 0, require = 1)
    private int chimera$imagePoolType(int ignored, @Local(index = 4) int index) {
        int bufferCount = ((ChimeraPipelineBuffersAccessor) pipeline).chimera$getBuffers().size();
        return pipeline.getImageDescriptors().get(index - bufferCount).getType();
    }

    @WrapOperation(method = {"needsUpdate", "updateDescriptorSet"},
            at = @At(value = "INVOKE", target = "Lnet/vulkanmod/vulkan/texture/VulkanImage;getSampler()J"),
            require = 2)
    private long chimera$packSampler(VulkanImage image, Operation<Long> original,
                                     @Local ImageDescriptor descriptor) {
        int slot = ((ChimeraImageDescriptorAccessor) descriptor).chimera$imageIndex();
        return ChimeraTextureBindingState.samplerForDescriptor(slot, image, original.call(image));
    }
}
