package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * {@code VeilDebug.get()} picks between its DISABLED and ENABLED enum constants
 * by reading {@code GL.getCapabilities()}. On a Vulkan window there is no
 * GLCapabilities instance, so the KHR_debug path can never be selected and the
 * lookup itself throws. Answering DISABLED before the lookup keeps the rest of
 * {@code VeilRenderSystem.init} running; the debug labels Veil would emit are
 * cosmetic and have no Vulkan counterpart anyway.
 */
@Mixin(targets = "foundry.veil.api.client.render.ext.VeilDebug", remap = false)
public abstract class VbVeilDebug {
    @Overwrite(remap = false)
    public static foundry.veil.api.client.render.ext.VeilDebug get() {
        return foundry.veil.api.client.render.ext.VeilDebug.DISABLED;
    }
}
