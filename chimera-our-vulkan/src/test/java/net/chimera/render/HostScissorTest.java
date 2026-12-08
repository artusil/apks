// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.render;

import net.chimera.shaderpack.MixinBytecode;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reforged reapplies the GL scissor box where a pass begins (Renderer.applyScissor), so Chimera's own
 * passes reapply the box the game set instead of overwriting it.
 */
final class HostScissorTest {
    private static final String RENDERER = "net/vulkanmod/vulkan/Renderer";

    @Test
    void chimeraReappliesTrackedScissorAndInitializesNewPass() throws IOException {
        var restore = MixinBytecode.instructionsThrough(
                MixinBytecode.nativeClass("net/chimera/render/ChimeraMainPass"), "restorePackRenderState");
        assertTrue(restore.stream().anyMatch(i -> i instanceof MethodInsnNode call
                && call.owner.equals("net/chimera/render/WorldViewportScale") && call.name.equals("applyScissor")));
        var begin = MixinBytecode.instructionsThrough(
                MixinBytecode.nativeClass("net/chimera/mixin/ChimeraFramebufferRenderPassMixin"),
                "chimera$beginPackGeometry");
        assertTrue(calls(begin, "setScissor"), "new pass begins with full framebuffer scissor like the host");
    }

    private static boolean calls(List<AbstractInsnNode> instructions, String name) {
        return instructions.stream().anyMatch(instruction -> instruction instanceof MethodInsnNode call
                && call.owner.equals(RENDERER) && call.name.equals(name));
    }
}
