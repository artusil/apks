package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@code VeilRenderSystem.init()} ends with four calls that cannot work on a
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
 * and is only used to size a sampler array, so a fixed value is a deliberate
 * stand-in rather than a measured cap.
 *
 * <p>{@code maxCombinedTextureUnits} is {@code public static int} in Veil 4.3.2
 * (tag {@code mc1.21.1-4.3.2-neoforge}, line 738), and an {@code @Overwrite}
 * must repeat the exact modifiers - the 0.4.0 build declared it as an instance
 * method and Mixin refused to apply at all with
 * {@code STATIC modifier of @Overwrite method ... does not match the target}.
 * The CI build now aborts if this method is ever declared non-static again.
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
    public static int maxCombinedTextureUnits() {
        return 16;
    }
}
