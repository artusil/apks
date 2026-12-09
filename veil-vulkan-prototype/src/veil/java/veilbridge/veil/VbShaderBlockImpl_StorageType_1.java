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
@Mixin(targets = "foundry.veil.impl.client.render.shader.block.ShaderBlockImpl$StorageType$1", remap = false)
public abstract class VbShaderBlockImpl_StorageType_1 {
    @Redirect(method = "createBuffer(I)I", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glGenBuffers()I"), require = 0, remap = false)
    private static int veil$createBuffer$glGenBuffers() {
        return veilbridge.VeilGlShim.glGenBuffer();
    }
    @Redirect(method = "resize(IIJ)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(IJI)V"), require = 0, remap = false)
    private static void veil$resize$glBufferData(int a0, long a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
}
