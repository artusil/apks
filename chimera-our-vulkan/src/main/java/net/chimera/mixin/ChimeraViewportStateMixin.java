// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.chimera.render.ChimeraRasterOrientation;
import net.chimera.render.WorldViewportScale;
import net.vulkanmod.vulkan.Renderer;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adapts target VulkanMod's actual VK12 viewport/scissor calls to Chimera's world target. */
@Mixin(value = Renderer.class, remap = false)
public abstract class ChimeraViewportStateMixin {
    @WrapOperation(method = "setViewport(IIIILorg/lwjgl/system/MemoryStack;)V",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/vulkan/VK12;vkCmdSetViewport("
                    + "Lorg/lwjgl/vulkan/VkCommandBuffer;ILorg/lwjgl/vulkan/VkViewport$Buffer;)V"), require = 1)
    private static void chimera$viewport(VkCommandBuffer commandBuffer, int first, VkViewport.Buffer viewports,
                                         Operation<Void> original) {
        VkViewport viewport = viewports.get(0);
        WorldViewportScale.scaleViewport(viewport);
        if (ChimeraRasterOrientation.boundPassGlOriented()) {
            viewport.y(viewport.y() + viewport.height()).height(-viewport.height());
        }
        original.call(commandBuffer, first, viewports);
    }

    @Inject(method = "setScissor(IIII)V", at = @At("HEAD"), require = 1)
    private static void chimera$rememberScissor(int x, int y, int width, int height, CallbackInfo ci) {
        WorldViewportScale.recordScissor(x, y, width, height);
    }

    @Inject(method = "resetScissor()V", at = @At("HEAD"), require = 1)
    private static void chimera$forgetScissor(CallbackInfo ci) {
        WorldViewportScale.clearScissor();
    }

    @WrapOperation(method = "setScissor(IIII)V", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/vulkan/VK12;vkCmdSetScissor("
                    + "Lorg/lwjgl/vulkan/VkCommandBuffer;ILorg/lwjgl/vulkan/VkRect2D$Buffer;)V"), require = 1)
    private static void chimera$scissor(VkCommandBuffer commandBuffer, int first, VkRect2D.Buffer scissors,
                                        Operation<Void> original,
                                        @Local(argsOnly = true, ordinal = 0) int x,
                                        @Local(argsOnly = true, ordinal = 1) int y,
                                        @Local(argsOnly = true, ordinal = 2) int width,
                                        @Local(argsOnly = true, ordinal = 3) int height) {
        WorldViewportScale.scaleScissor(scissors.get(0), x, y, width, height,
                ChimeraRasterOrientation.boundPassGlOriented());
        original.call(commandBuffer, first, scissors);
    }
}
