package com.mojang.blaze3d.platform;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Compile-only declaration of the two upload entry points the bridge redirects.
 * A @Redirect only names these in an annotation string, but javac still parses
 * the descriptor, and the mixin also passes an IntBuffer/ByteBuffer through, so
 * the type has to exist. Never ship this stub with the mod: the real class comes
 * from Minecraft at runtime.
 */
public class GlStateManager {
    public static void _texImage2D(int target, int level, int internalFormat, int width, int height,
                                   int border, int format, int type, IntBuffer pixels) {
        throw new UnsupportedOperationException();
    }

    public static void _texSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height,
                                      int format, int type, ByteBuffer pixels) {
        throw new UnsupportedOperationException();
    }

    // The renderbuffer family: VulkanMod mixes into these, and the bridge guards
    // `_glDeleteRenderbuffers` because VulkanMod's own body calls real GL there.
    public static void _glDeleteRenderbuffers(int id) { throw new UnsupportedOperationException(); }
    public static void _glDeleteRenderbuffers(IntBuffer ids) { throw new UnsupportedOperationException(); }
    public static void _glBindRenderbuffer(int target, int renderbuffer) { throw new UnsupportedOperationException(); }
    public static void _glRenderbufferStorage(int target, int format, int width, int height) {
        throw new UnsupportedOperationException();
    }
    public static int glGenRenderbuffers() { throw new UnsupportedOperationException(); }
}
