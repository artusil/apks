// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import java.nio.ByteBuffer;
import net.chimera.render.shader.PackHostDraws;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.render.VBO;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs vertex-buffer host draws, such as the sky, under the pack program that serves them. The hook sits on
 * VulkanMod's VBO, since only it knows the uploaded format.
 */
@Mixin(value = VBO.class, remap = false)
public abstract class ChimeraVertexBufferMixin {
    @Unique
    private VertexFormat chimera$format;

    @Inject(method = "uploadVertexBuffer", at = @At("HEAD"), require = 1)
    private void chimera$rememberFormat(MeshData.DrawState state, ByteBuffer data, CallbackInfo ci) {
        chimera$format = state.format();
    }

    @WrapMethod(method = "drawWithShader(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;"
            + "Lnet/minecraft/client/renderer/ShaderInstance;)V")
    private void chimera$packProgram(Matrix4f modelView, Matrix4f projection, ShaderInstance shader,
                                     Operation<Void> original) {
        PackHostDraws.draw(shader, this.chimera$format, () -> original.call(modelView, projection, shader), () -> {});
    }
}
