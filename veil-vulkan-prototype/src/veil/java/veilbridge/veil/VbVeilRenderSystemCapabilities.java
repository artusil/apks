package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * {@code VeilRenderSystem.init} builds {@code ShaderManager}, which asks every
 * {@code ShaderFeature} whether it is supported. Each probe runs the boolean
 * lambda in this anonymous class, and that lambda calls
 * {@code GL.getCapabilities()}, which throws on a Vulkan window:
 *
 * <pre>
 * IllegalStateException: No GLCapabilities instance set for the current thread
 *   org.lwjgl.opengl.GL.checkCapabilities(GL.java:231)
 *   foundry.veil.api.client.render.VeilRenderSystem$1.getAsBoolean(VeilRenderSystem.java:279)
 * </pre>
 *
 * There is no GLCapabilities object on this stack at all, and faking one would
 * mean fabricating extension strings for a driver that has no OpenGL context.
 * Reporting "unsupported" is the honest answer: Veil then skips the GL-specific
 * shader features instead of probing a context that does not exist.
 */
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderSystem$1", remap = false)
public abstract class VbVeilRenderSystemCapabilities {
    @Overwrite(remap = false)
    public boolean getAsBoolean() {
        return false;
    }
}
