// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.render;

/** Immutable OpenGL-style sampling parameters independent of VulkanMod's sampler cache. */
public record SamplerKey(int minFilter, int magFilter, int wrapS, int wrapT, int wrapR,
                         float minLod, float maxLod, float lodBias, int compareMode, int compareFunc) {}
