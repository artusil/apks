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
@Mixin(targets = "dev.ryanhcode.sable.sublevel.render.fancy.FancySubLevelCommandBuilder", remap = false)
public abstract class VbFancySubLevelCommandBuilder {
    @Redirect(method = "<init>(Ldev/ryanhcode/sable/sublevel/render/staging/StagingBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$_init_$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
    @Redirect(method = "<init>(Ldev/ryanhcode/sable/sublevel/render/staging/StagingBuffer;)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBufferData(IJI)V", require = 0), remap = false)
    private static void veil$_init_$glBufferData(int a0, long a1, int a2) {
        veilbridge.VeilGlShim.glBufferData(a0, a1, a2);
    }
    @Redirect(method = "setup()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$setup$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
    @Redirect(method = "clear()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL15C;glBindBuffer(II)V", require = 0), remap = false)
    private static void veil$clear$glBindBuffer(int a0, int a1) {
        veilbridge.VeilGlShim.glBindBuffer(a0, a1);
    }
}
