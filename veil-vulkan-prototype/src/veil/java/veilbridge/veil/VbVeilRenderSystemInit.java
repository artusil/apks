package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@code VeilRenderSystem.init()} ends with three calls that cannot work on a
 * Vulkan window, and the 0.3.0 run proved they are reached in order:
 *
 * <pre>
 * 1. directStateAccessSupported()      - now false, so the DSA branch is skipped
 * 2. GL43C.glGenVertexArrays()         - native, no OpenGL function table
 * 3. VeilDebug.get().objectLabel(...)  - reads GLCapabilities
 * 4. maxCombinedTextureUnits()         - GL11C.glGetInteger, also native
 * </pre>
 *
 * VulkanMod does not emulate vertex arrays at all - {@code GlStateManagerM._glGenVertexArrays}
 * simply returns 0 - so the only honest answer here is to hand Veil the same
 * dummy VAO id. The texture-unit count is a hard limit the emulation never
 * exposes; 16 matches what a Vulkan backend can offer through its descriptors
 * and is only used to size a sampler array.
 */
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderSystem", remap = false)
public abstract class VbVeilRenderSystemInit {
    @Redirect(method = "init()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL43C;glGenVertexArrays()I"), require = 0, remap = false)
    private static int veil$init$glGenVertexArrays() {
        return 0;
    }
    @Redirect(method = "init()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/ARBDirectStateAccess;glCreateVertexArrays()I"), require = 0, remap = false)
    private static int veil$init$glCreateVertexArrays() {
        return 0;
    }
    @Overwrite(remap = false)
    public int maxCombinedTextureUnits() {
        return 16;
    }
}
