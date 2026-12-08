// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.render;

import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;

/**
 * The game's window-pixel viewports and scissor boxes on the world target while it renders smaller. VulkanMod
 * scales viewports from a logical size until the pass ends, so each world-target bind sets it; Chimera scales the
 * scissor and VulkanMod's viewport reset, which VulkanMod leaves unscaled.
 */
public final class WorldViewportScale {
    private WorldViewportScale() {}

    public static boolean isWorldTarget(Framebuffer framebuffer) {
        ChimeraMainPass pass = ChimeraRenderer.getMainPass();
        return framebuffer != null && pass != null && framebuffer == pass.targets.hdrFramebuffer;
    }

    /**
     * Under Chimera's pass VulkanMod scales viewports only onto the world target, since it restores a logical size
     * around other passes. VulkanMod's own pass keeps its scaling.
     */
    public static boolean mayScale(Framebuffer framebuffer) {
        ChimeraMainPass pass = ChimeraRenderer.getMainPass();
        return mayScale(pass != null && Renderer.getInstance().getMainPass() == pass, isWorldTarget(framebuffer));
    }

    static boolean mayScale(boolean chimeraPassDraws, boolean worldTarget) {
        return !chimeraPassDraws || worldTarget;
    }

    // The host has no viewport/scissor snapshot API. These values track calls made on its render thread.
    private static boolean scissorEnabled;
    private static int scissorX, scissorY, scissorWidth, scissorHeight;

    public static void recordScissor(int x, int y, int width, int height) {
        scissorEnabled = true;
        scissorX = x;
        scissorY = y;
        scissorWidth = width;
        scissorHeight = height;
    }

    public static void clearScissor() { scissorEnabled = false; }

    public static void applyScissor() {
        if (scissorEnabled) Renderer.setScissor(scissorX, scissorY, scissorWidth, scissorHeight);
        else Renderer.resetScissor();
    }

    private static Framebuffer logicalTarget(Framebuffer framebuffer) {
        ChimeraMainPass pass = ChimeraRenderer.getMainPass();
        return pass != null && pass.targets.rendersBelowOutput(framebuffer)
                ? pass.targets.compositeFramebuffer : framebuffer;
    }

    public static void afterBind(Framebuffer framebuffer) {
        if (logicalTarget(framebuffer) == framebuffer) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            setFullViewport(framebuffer, stack);
        }
        // A framebuffer bind starts with its full scissor in the target implementation.
        Renderer.resetScissor();
    }

    public static void setFullViewport(Framebuffer framebuffer, MemoryStack stack) {
        Framebuffer logical = logicalTarget(framebuffer);
        Renderer.setViewport(0, 0, logical.getWidth(), logical.getHeight(), stack);
    }

    /** Scale the host's already inverted viewport, preserving its row orientation. */
    public static void scaleViewport(VkViewport viewport) {
        Framebuffer bound = ChimeraMainPass.boundFramebuffer();
        if (bound == null) return;
        Framebuffer logical = logicalTarget(bound);
        if (logical == bound || !scales(bound.getWidth(), bound.getHeight(), logical.getWidth(), logical.getHeight())) {
            return;
        }
        viewport.x(scale(Math.round(viewport.x()), logical.getWidth(), bound.getWidth()))
                .y(scale(Math.round(viewport.y()), logical.getHeight(), bound.getHeight()))
                .width(scale(Math.round(viewport.width()), logical.getWidth(), bound.getWidth()))
                .height(scale(Math.round(viewport.height()), logical.getHeight(), bound.getHeight()));
    }

    /** Rebuild a host scissor from the original GL rectangle, scaled only for the world target. */
    public static void scaleScissor(VkRect2D target, int x, int y, int width, int height, boolean glOriented) {
        Framebuffer bound = ChimeraMainPass.boundFramebuffer();
        if (bound == null) return;
        Framebuffer logical = logicalTarget(bound);
        if (logical == bound && !glOriented) return;
        int[] rect = scissor(x, y, width, height, logical.getWidth(), logical.getHeight(),
                bound.getWidth(), bound.getHeight(), glOriented);
        target.offset().set(rect[0], rect[1]);
        target.extent().set(rect[2], rect[3]);
    }

    /** VulkanMod's test for scaling viewports from a logical size onto a framebuffer. */
    static boolean scales(int framebufferWidth, int framebufferHeight, int logicalWidth, int logicalHeight) {
        return logicalWidth > 0 && logicalHeight > 0
                && (framebufferWidth != logicalWidth || framebufferHeight != logicalHeight);
    }

    /**
     * One coordinate from logical to framebuffer pixels, rounded as VulkanMod rounds viewports but half away from
     * zero, so a flipped viewport's y and height stay opposite.
     */
    static int scale(long value, int logical, int framebuffer) {
        int magnitude = Math.round(Math.abs((float) value) * ((float) framebuffer / (float) logical));
        return value < 0 ? -magnitude : magnitude;
    }

    /** VulkanMod's applyScissor for a logical-pixel GL box, each edge scaled and clamped: Vulkan offset and extent. */
    static int[] scissor(int x, int y, int width, int height, int logicalWidth, int logicalHeight,
                         int framebufferWidth, int framebufferHeight, boolean rowsBottomUp) {
        int left = edge(x, logicalWidth, framebufferWidth);
        int right = edge((long) x + Math.max(0, width), logicalWidth, framebufferWidth);
        int bottom = edge(y, logicalHeight, framebufferHeight);
        int top = edge((long) y + Math.max(0, height), logicalHeight, framebufferHeight);
        return new int[] {left, rowsBottomUp ? bottom : framebufferHeight - top,
                Math.max(0, right - left), Math.max(0, top - bottom)};
    }

    private static int edge(long value, int logical, int framebuffer) {
        return Math.max(0, Math.min(framebuffer, scale(value, logical, framebuffer)));
    }
}
