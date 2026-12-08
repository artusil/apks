// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.render;

import net.vulkanmod.vulkan.Vulkan;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkSamplerCreateInfo;

import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL14.GL_COMPARE_R_TO_TEXTURE;
import static org.lwjgl.vulkan.VK10.*;

/** Samplers the target fork cannot express with its flag-only sampler cache. */
public final class PackSamplerCache {
    private static final Map<SamplerKey, Long> SAMPLERS = new HashMap<>();
    private static final Map<Long, SamplerKey> KEYS = new HashMap<>();
    private PackSamplerCache() {}

    public static synchronized long get(SamplerKey key) {
        Long existing = SAMPLERS.get(key);
        if (existing != null) return existing;
        int min = minFilter(key.minFilter());
        int mag = magFilter(key.magFilter());
        int mip = mipFilter(key.minFilter());
        int u = wrap(key.wrapS()), v = wrap(key.wrapT()), w = wrap(key.wrapR());
        int compare = compare(key.compareFunc());
        if (key.compareMode() != GL_NONE && key.compareMode() != GL_COMPARE_R_TO_TEXTURE)
            throw new IllegalArgumentException("Unsupported compare mode: " + key.compareMode());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkSamplerCreateInfo info = VkSamplerCreateInfo.calloc(stack).sType$Default()
                    .minFilter(min).magFilter(mag).mipmapMode(mip)
                    .addressModeU(u).addressModeV(v).addressModeW(w)
                    .mipLodBias(key.lodBias()).minLod(key.minLod()).maxLod(key.maxLod())
                    .anisotropyEnable(false).unnormalizedCoordinates(false)
                    .compareEnable(key.compareMode() == GL_COMPARE_R_TO_TEXTURE).compareOp(compare)
                    .borderColor(VK_BORDER_COLOR_FLOAT_OPAQUE_WHITE);
            LongBuffer result = stack.mallocLong(1);
            int status = vkCreateSampler(Vulkan.getVkDevice(), info, null, result);
            if (status != VK_SUCCESS) throw new IllegalStateException("vkCreateSampler: " + status);
            long handle = result.get(0);
            SAMPLERS.put(key, handle);
            KEYS.put(handle, key);
            return handle;
        }
    }

    public static synchronized SamplerKey keyOf(long handle) { return KEYS.get(handle); }

    /** Called during VulkanMod's sampler teardown, after its device-wide idle wait. */
    public static synchronized void cleanUp() {
        for (long handle : SAMPLERS.values()) vkDestroySampler(Vulkan.getVkDevice(), handle, null);
        SAMPLERS.clear();
        KEYS.clear();
    }

    static int minFilter(int value) {
        return switch (value) {
            case GL_NEAREST, GL_NEAREST_MIPMAP_NEAREST, GL_NEAREST_MIPMAP_LINEAR -> VK_FILTER_NEAREST;
            case GL_LINEAR, GL_LINEAR_MIPMAP_NEAREST, GL_LINEAR_MIPMAP_LINEAR -> VK_FILTER_LINEAR;
            default -> throw new IllegalArgumentException("Unsupported min filter: " + value);
        };
    }
    static int magFilter(int value) {
        return switch (value) {
            case GL_NEAREST -> VK_FILTER_NEAREST;
            case GL_LINEAR -> VK_FILTER_LINEAR;
            default -> throw new IllegalArgumentException("Unsupported mag filter: " + value);
        };
    }
    static int mipFilter(int value) {
        return switch (value) {
            case GL_NEAREST, GL_LINEAR, GL_NEAREST_MIPMAP_NEAREST, GL_LINEAR_MIPMAP_NEAREST -> VK_SAMPLER_MIPMAP_MODE_NEAREST;
            case GL_NEAREST_MIPMAP_LINEAR, GL_LINEAR_MIPMAP_LINEAR -> VK_SAMPLER_MIPMAP_MODE_LINEAR;
            default -> throw new IllegalArgumentException("Unsupported min filter: " + value);
        };
    }
    static int wrap(int value) {
        return switch (value) {
            case GL_REPEAT -> VK_SAMPLER_ADDRESS_MODE_REPEAT;
            case GL_CLAMP_TO_EDGE -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            default -> throw new IllegalArgumentException("Unsupported wrap: " + value);
        };
    }
    static int compare(int value) {
        return switch (value) {
            case GL_NEVER -> VK_COMPARE_OP_NEVER;
            case GL_LESS -> VK_COMPARE_OP_LESS;
            case GL_EQUAL -> VK_COMPARE_OP_EQUAL;
            case GL_LEQUAL -> VK_COMPARE_OP_LESS_OR_EQUAL;
            case GL_GREATER -> VK_COMPARE_OP_GREATER;
            case GL_NOTEQUAL -> VK_COMPARE_OP_NOT_EQUAL;
            case GL_GEQUAL -> VK_COMPARE_OP_GREATER_OR_EQUAL;
            case GL_ALWAYS -> VK_COMPARE_OP_ALWAYS;
            default -> throw new IllegalArgumentException("Unsupported comparison: " + value);
        };
    }
}
