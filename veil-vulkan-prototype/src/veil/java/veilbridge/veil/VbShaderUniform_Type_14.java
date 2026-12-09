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
@Mixin(targets = "foundry.veil.api.client.render.shader.uniform.ShaderUniform$Type$14", remap = false)
public abstract class VbShaderUniform_Type_14 {
    @Redirect(method = "uploadAsMatrix(IIZLjava/nio/ByteBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30C;glUseProgram(I)V", require = 0), remap = false)
    private static void veil$uploadAsMatrix$glUseProgram(int a0) {
        veilbridge.VeilGlShim.glUseProgram(a0);
    }
}
