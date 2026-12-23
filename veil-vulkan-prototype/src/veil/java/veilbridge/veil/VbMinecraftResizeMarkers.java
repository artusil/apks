package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The outermost bracket of a window resize.
 *
 * <p>{@code Minecraft.resizeDisplay} is what the window callback runs; it resizes
 * the main target and then {@code GameRenderer.resize}, whose {@code TAIL} is
 * where Veil's own listener hangs. The 0.6.8 log shows Veil's half of this
 * finishing, so this marker pair says whether the fault happens before the
 * vanilla resize display returns or after it - the last boundary the bridge
 * cannot otherwise see.
 */
@Mixin(targets = "net.minecraft.client.Minecraft", remap = false)
public abstract class VbMinecraftResizeMarkers {

    @Inject(method = "resizeDisplay()V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$mark$resizeDisplay$head(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("mc.resizeDisplay");
        veilbridge.VeilGlShim.caller("Minecraft.resizeDisplay head");
    }

    @Inject(method = "resizeDisplay()V", at = @At("RETURN"), require = 0, remap = false)
    private void veil$mark$resizeDisplay$return(CallbackInfo ci) {
        veilbridge.VeilGlShim.now("Minecraft.resizeDisplay returned");
    }
}
