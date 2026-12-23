package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 3: is the loading screen still being drawn?
 *
 * <p>The window never leaves the loading screen even though the log shows the
 * title screen constructed ("Game took ... to start", Seamless buttons added
 * to TitleScreen). Two possible shapes: the vanilla {@code LoadingOverlay}
 * never dismissed and is still drawn on top every frame (its fade animation
 * restarting would read as exactly the reported "мерцает яркость, постоянно"),
 * or the overlay is gone and the presented frame itself is stale. Counting
 * {@code LoadingOverlay.render} per second decides between the two: a count
 * equal to the frame count means the overlay is still alive; a count of zero
 * means the present path is showing an old image.
 *
 * <p>Diagnostic only, {@code require = 0} everywhere.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.LoadingOverlay", remap = false)
public abstract class VbLoadingOverlayProbe {

    @Inject(method = "render", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$overlayRender(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("loadingOverlay.render");
    }
}
