package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Generated from the embedded Veil/Sable jars: sends this class's direct LWJGL
 * OpenGL calls to VulkanMod's GL emulation. Calls without a real VulkanMod
 * counterpart are left untouched and still hit the null OpenGL function table.
 * Never verified in a client.
 */
@Mixin(targets = "foundry.veil.api.client.necromancer.render.Skin", remap = false)
public abstract class VbSkin {
    @Redirect(method = "render(Lnet/minecraft/client/renderer/RenderType;Ljava/util/List;Ljava/util/List;ILcom/mojang/blaze3d/vertex/ByteBufferBuilder;ILfoundry/veil/api/client/render/shader/block/DynamicShaderBlock;Lit/unimi/dsi/fastutil/floats/FloatList;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$render$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
}
