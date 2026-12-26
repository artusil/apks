package veilbridge.veil;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flicker probe, part 7: DefaultMainPass, the Vulkan pass the game draws into.
 *
 * <p>{@code Renderer.mainPass} holds a {@code DefaultMainPass} whose fields
 * decide where the frame content lands: {@code mainTarget} (the vanilla
 * RenderTarget), {@code mainFramebuffer} (the Vulkan framebuffer) and the
 * render passes. Run 4 proved the frame cycle runs at 60 fps; this probe
 * answers whether the MAIN pass still begins/ends each frame and whether the
 * framebuffer it binds is stable:
 *
 * <ul>
 *   <li>{@code vk.mainPassBegin=60} with a single stable
 *       {@code mp.mainFramebuffer} identity - the game keeps drawing into the
 *       main target every frame, so a stuck screen means the copy/present side
 *       dropped it;</li>
 *   <li>{@code vk.mainPassBegin=0} - the wall is named: the main pass never
 *       runs, nothing new is ever rendered;</li>
 *   <li>several identities per second - something rebinds the main pass every
 *       frame, likely the flicker actor itself.</li>
 * </ul>
 *
 * <p>{@code DefaultMainPass.begin} overrides {@code MainPass.begin} and is the
 * concrete instance VulkanMod stores (its static {@code create} builds one),
 * so the probe targets the subclass. Fields are read via reflection so a
 * renamed field degrades to silence instead of failing the launch.
 */
@Mixin(targets = "net.vulkanmod.vulkan.pass.DefaultMainPass", remap = false)
public abstract class VbMainPassProbe {

    @Inject(method = "begin(Lorg/lwjgl/vulkan/VkCommandBuffer;Lorg/lwjgl/system/MemoryStack;)V",
            at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$mainPassBegin(VkCommandBuffer cmd, MemoryStack stack, CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.mainPassBegin");
        String h = "net.vulkanmod.vulkan.pass.DefaultMainPass";
        veilbridge.VeilGlShim.censusValue("mp.mainTarget", veilbridge.VeilGlShim.readField(h, "mainTarget", this));
        veilbridge.VeilGlShim.censusValue("mp.mainFramebuffer", veilbridge.VeilGlShim.readField(h, "mainFramebuffer", this));
        veilbridge.VeilGlShim.censusValue("mp.mainRenderPass", veilbridge.VeilGlShim.readField(h, "mainRenderPass", this));
    }

    @Inject(method = "end(Lorg/lwjgl/vulkan/VkCommandBuffer;)V", at = @At("HEAD"), require = 0, remap = false)
    private void veil$flicker$mainPassEnd(VkCommandBuffer cmd, CallbackInfo ci) {
        veilbridge.VeilGlShim.census("vk.mainPassEnd");
    }
}
