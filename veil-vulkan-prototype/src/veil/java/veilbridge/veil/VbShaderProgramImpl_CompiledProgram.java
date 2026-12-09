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
@Mixin(targets = "foundry.veil.impl.client.render.shader.program.ShaderProgramImpl$CompiledProgram", remap = false)
public abstract class VbShaderProgramImpl_CompiledProgram {
    @Redirect(method = "create(Lnet/minecraft/resources/ResourceLocation;I)Lfoundry/veil/impl/client/render/shader/program/ShaderProgramImpl$CompiledProgram;", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL20C;glCreateProgram()I"), require = 0, remap = false)
    private static int veil$create$glCreateProgram() {
        return veilbridge.VeilGlShim.glCreateProgram();
    }
}
