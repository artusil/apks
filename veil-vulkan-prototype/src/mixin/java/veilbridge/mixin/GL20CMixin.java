package veilbridge.mixin;

import org.lwjgl.opengl.GL20C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import veilbridge.VeilGlShim;

/** Program creation goes to VulkanMod's program registry so both share names. */
@Mixin(value = GL20C.class, remap = false)
public abstract class GL20CMixin {
    @Inject(method = "glCreateProgram()I", at = @At("HEAD"), cancellable = true)
    private static void veilbridge$createProgram(CallbackInfoReturnable<Integer> info) {
        info.setReturnValue(VeilGlShim.glCreateProgram());
    }
}
