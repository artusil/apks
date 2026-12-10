package veilbridge.veil;

import java.nio.IntBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * One line in VulkanMod calls a real OpenGL function, and Veil walks straight
 * into it.
 *
 * <p>{@code net.vulkanmod.mixin.render.GlStateManagerM._glDeleteRenderbuffers}
 * is the only method in the whole VulkanMod jar that is not emulation: its body
 * is
 *
 * <pre>
 *   RenderSystem.assertOnRenderThreadOrInit();
 *   GL30.glDeleteRenderbuffers(id);
 * </pre>
 *
 * while every sibling ({@code _glBindRenderbuffer},
 * {@code _glRenderbufferStorage}, {@code glGenRenderbuffers}) goes through
 * {@code VkGlRenderbuffer}. On a Vulkan window {@code org.lwjgl.opengl.GL30} is
 * the real LWJGL class, so that call executes a native body with a null function
 * table and kills the JVM inside {@code lwjgl_opengl.dll} - which is the frame
 * the client has reported since 0.4.x and the reason no hint line ever appeared:
 * nothing in the bridge was involved.
 *
 * <p>Veil reaches it from {@code AdvancedFboRenderAttachment.free()}. That call
 * is guarded (the guard layer redirects {@code GL30.glDeleteRenderbuffers} to the
 * sink), but the guarded path only finds {@code GL30M.glDeleteRenderbuffers} -
 * an {@code @Overwrite} that looks up
 * {@code VkGlRenderbuffer.deleteRenderbuffer} by reflection and, when that fails,
 * returns <em>without deleting anything</em>. The leak is preferable to a crash
 * but not to doing it right, and the vanilla path is the only one that deletes.
 *
 * <p>So this mixin does the two things neither layer could:
 *
 * <ul>
 *   <li>it wraps {@code _glDeleteRenderbuffers} itself, so any caller - Veil,
 *       Sable or vanilla - reaches {@code VkGlRenderbuffer.deleteRenderbuffer}
 *       directly instead of the native call;</li>
 *   <li>it records every renderbuffer call by name, expanding the id arrays, so
 *       {@code veil-gl-bridge-last-calls.log} and the log show the renderbuffer
 *       sequence that precedes the fault.</li>
 * </ul>
 *
 * <p>Registered in {@code veilbridge.mixins.json}, which needs VulkanMod anyway.
 */
@Mixin(targets = "com.mojang.blaze3d.platform.GlStateManager", remap = false)
public abstract class VbGlStateManagerRenderbuffer {

    /** The one VulkanMod entry point here that calls real OpenGL. */
    @Inject(method = "_glDeleteRenderbuffers(I)V", at = @At("HEAD"), cancellable = true,
            require = 0, remap = false)
    private static void veil$deleteRenderbuffer(int id, CallbackInfo ci) {
        String crumb = "GlStateManager._glDeleteRenderbuffers(" + id + ")";
        veilbridge.VeilGlShim.crumb(crumb);
        net.vulkanmod.gl.VkGlRenderbuffer.deleteRenderbuffer(id);
        ci.cancel();
    }

    /** Vanilla's bulk form; there is no VulkanMod entry point for the array. */
    @Inject(method = "_glDeleteRenderbuffers(Ljava/nio/IntBuffer;)V", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private static void veil$deleteRenderbuffers(IntBuffer ids, CallbackInfo ci) {
        if (ids == null) {
            ci.cancel();
            return;
        }
        for (int i = ids.position(); i < ids.limit(); i++) {
            int id = ids.get(i);
            veilbridge.VeilGlShim.crumb("GlStateManager._glDeleteRenderbuffers[" + i + "](" + id + ")");
            net.vulkanmod.gl.VkGlRenderbuffer.deleteRenderbuffer(id);
        }
        ci.cancel();
    }

    @Inject(method = "_glBindRenderbuffer(II)V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$bindRenderbuffer(int target, int renderbuffer, CallbackInfo ci) {
        veilbridge.VeilGlShim.crumb("GlStateManager._glBindRenderbuffer(" + target + ", " + renderbuffer + ")");
    }

    @Inject(method = "_glRenderbufferStorage(IIII)V", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$renderbufferStorage(int target, int format, int width, int height,
                                                 CallbackInfo ci) {
        veilbridge.VeilGlShim.crumb("GlStateManager._glRenderbufferStorage(" + target + ", " + format
                + ", " + width + "x" + height + ")");
    }

    @Inject(method = "glGenRenderbuffers()I", at = @At("HEAD"), require = 0, remap = false)
    private static void veil$genRenderbuffer(CallbackInfoReturnable<Integer> cir) {
        veilbridge.VeilGlShim.crumb("GlStateManager.glGenRenderbuffers");
    }
}
