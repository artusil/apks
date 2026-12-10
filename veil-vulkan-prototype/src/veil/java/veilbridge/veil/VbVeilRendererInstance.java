package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a reference to the live {@code VeilRenderer}.
 *
 * <p>{@code VeilRenderer} has no static accessor in 4.3.2 - no {@code getInstance},
 * no {@code instance} field - so a mixin on its {@code resize} cannot reach the
 * object it is running inside. Handing the instance over once is enough, and only
 * for diagnostics: {@link VbVeilResizeTail} uses it to name the managers the
 * rebuild calls after the resize returns.
 */
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderer", remap = false)
public abstract class VbVeilRendererInstance {

    // No @Unique field here: a static field in a mixin is merged into the target
    // class, and Mixin refuses the shape for helpers that other mixins then have to
    // reach. The reference lives in VeilGlShim, which is a normal class.
    @Inject(method = "<init>*", at = @At("RETURN"), require = 0, remap = false)
    private void veil$captureInstance(CallbackInfo ci) {
        veilbridge.VeilGlShim.setRenderer(this);
        veilbridge.VeilGlShim.now("VeilRenderer constructed");
    }
}
