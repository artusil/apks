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
@Mixin(targets = "foundry.veil.mixin.shader_recompile.client.ShaderRecompileShaderInstanceMixin", remap = false)
public abstract class VbShaderRecompileShaderInstanceMixin {
    @Redirect(method = "veil$applyCompile()Z", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL20C;glCreateProgram()I"), remap = false)
    private static int veil$veil_applyCompile$glCreateProgram() {
        return veilbridge.VeilGlShim.glCreateProgram();
    }
}
