package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Starts the render-thread watchdog from the one method that provably runs on
 * the render thread, once per frame.
 *
 * <p>Why a vanilla target and not Veil's: the 0.6.6 log shows the resize
 * completing and then a native fault with no Java frame, and {@code VeilRenderer}
 * has no {@code beginFrame} in 4.3.2 at all, so the bridge had no marker that
 * runs per frame. {@code LevelRenderer.renderLevel} is called by
 * {@code GameRenderer.renderLevel} on the render thread every frame, before any
 * of the level's GL work.
 *
 * <p>The watchdog is diagnosis, not emulation: it prints the render thread's
 * stack when the thread stops rotating inside one call for over a second
 * (see {@code VeilGlShim.watch}).
 */
@Mixin(targets = "net.minecraft.client.renderer.LevelRenderer", remap = false)
public abstract class VbFrameWatchdog {

    private static boolean veil$watchdogStarted;

    @Inject(method = "renderLevel", at = @At("HEAD"), require = 0, remap = false)
    private void veil$frame$head(CallbackInfo ci) {
        veilbridge.VeilGlShim.activity();
        if (!veil$watchdogStarted) {
            veil$watchdogStarted = true;
            veilbridge.VeilGlShim.startRenderThreadWatchdog("LevelRenderer.renderLevel");
            System.out.println("[veil_gl_bridge] frame loop reached: LevelRenderer.renderLevel");
        }
    }

    @Inject(method = "renderLevel", at = @At("RETURN"), require = 0, remap = false)
    private void veil$frame$return(CallbackInfo ci) {
        veilbridge.VeilGlShim.activity();
    }
}
