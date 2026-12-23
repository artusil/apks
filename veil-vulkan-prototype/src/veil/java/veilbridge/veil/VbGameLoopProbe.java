package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 4: the heartbeat of the game loop itself.
 *
 * <p>Counts {@code Minecraft.runTick} calls per second - one per frame - so
 * every other census number has a scale: {@code vk.recreateSwapChain=60} next
 * to {@code mc.runTick=60} is a recreate per frame, {@code =1} is healthy;
 * {@code loadingOverlay.render=60} next to {@code mc.runTick=60} is a stuck
 * overlay; a missing {@code mc.runTick} line altogether would mean the render
 * loop is not running at all.
 *
 * <p>Diagnostic only, {@code require = 0} everywhere.
 */
@Mixin(targets = "net.minecraft.client.Minecraft", remap = false)
public abstract class VbGameLoopProbe {

    @Inject(method = "runTick", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$runTick(CallbackInfo ci) {
        veilbridge.VeilGlShim.census("mc.runTick");
    }
}
