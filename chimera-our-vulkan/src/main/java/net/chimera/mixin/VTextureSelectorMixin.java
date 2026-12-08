// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.mixin;

import net.chimera.shaderpack.SelectorNamespace;
import net.chimera.render.PackImageDescriptor;
import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Backs the extended selector slots with Chimera's own images and resolves their {@code SamplerN} names. */
@Mixin(value = VTextureSelector.class, remap = false)
public abstract class VTextureSelectorMixin {
    @Unique
    private static final VulkanImage[] chimera$extendedTextures =
            new VulkanImage[SelectorNamespace.EXTENDED_CAPACITY];

    /** Pack-bound slots must not be overwritten by vanilla shader texture units. */
    @WrapOperation(method = "bindShaderTextures", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShaderTexture(I)I"), require = 1)
    private static int chimera$packTextureLookup(int index, Operation<Integer> original,
                                                  @Local ImageDescriptor descriptor) {
        return descriptor instanceof PackImageDescriptor ? 0 : original.call(index);
    }

    @WrapOperation(method = "bindShaderTextures", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/vulkan/texture/VTextureSelector;bindTexture(ILnet/vulkanmod/vulkan/texture/VulkanImage;)V"),
            require = 2)
    private static void chimera$keepPackTexture(int index, VulkanImage image, Operation<Void> original,
                                                @Local ImageDescriptor descriptor) {
        if (!(descriptor instanceof PackImageDescriptor)) original.call(index, image);
    }

    @Inject(method = "getTextureIdx", at = @At("HEAD"), cancellable = true)
    private static void chimera$extendedSampler(String name, CallbackInfoReturnable<Integer> cir) {
        if (name != null && name.startsWith("Sampler")) {
            try {
                int index = Integer.parseInt(name.substring("Sampler".length()));
                if (SelectorNamespace.extendedIndex(index) >= 0) {
                    cir.setReturnValue(index);
                }
            } catch (NumberFormatException ignored) {
                // not a numbered sampler; VulkanMod resolves it
            }
        }
    }

    @Inject(method = "bindTexture(ILnet/vulkanmod/vulkan/texture/VulkanImage;)V",
            at = @At("HEAD"), cancellable = true)
    private static void chimera$bindExtendedTexture(int index, VulkanImage texture,
            CallbackInfo ci) {
        int extended = SelectorNamespace.extendedIndex(index);
        if (extended >= 0) {
            chimera$extendedTextures[extended] = texture;
            ci.cancel();
        }
    }

    @Inject(method = "getImage", at = @At("HEAD"), cancellable = true)
    private static void chimera$getExtendedImage(int index, CallbackInfoReturnable<VulkanImage> cir) {
        int extended = SelectorNamespace.extendedIndex(index);
        if (extended >= 0) {
            cir.setReturnValue(chimera$extendedTextures[extended]);
        }
    }

    @Inject(method = "getBoundTexture(I)Lnet/vulkanmod/vulkan/texture/VulkanImage;",
            at = @At("HEAD"), cancellable = true)
    private static void chimera$getExtendedBoundTexture(int index,
            CallbackInfoReturnable<VulkanImage> cir) {
        int extended = SelectorNamespace.extendedIndex(index);
        if (extended >= 0) {
            cir.setReturnValue(chimera$extendedTextures[extended]);
        }
    }
}
