"""CPU reference for the experimental interpolation kernel; no GPU or Minecraft integration.

SPDX-License-Identifier: GPL-3.0-only
"""
import math


def phases(multiplier):
    """Synthetic instants preceding the real current frame, in display order."""
    if multiplier not in (2, 4, 8, 16):
        raise ValueError("mode must be 2x, 4x, 8x or 16x")
    return tuple(i / multiplier for i in range(1, multiplier))


def sample_bilinear(image, uv):
    height, width = len(image), len(image[0])
    x, y = uv[0] * width - .5, uv[1] * height - .5
    x0, y0 = math.floor(x), math.floor(y)
    fx, fy = x - x0, y - y0
    def at(px, py):
        return image[min(max(py, 0), height - 1)][min(max(px, 0), width - 1)]
    a, b, c, d = at(x0, y0), at(x0 + 1, y0), at(x0, y0 + 1), at(x0 + 1, y0 + 1)
    return tuple((1 - fy) * ((1 - fx) * a[i] + fx * b[i])
                 + fy * ((1 - fx) * c[i] + fx * d[i]) for i in range(4))


def interpolate_pixel(previous, current, full, uv, motion, phase, *, ui=False,
                      low=.1, high=.4, max_motion=.5):
    """Emulates one shader invocation. Values/colors must already be in a common linear space."""
    if not 0 <= low < high:
        raise ValueError("color thresholds must be ordered")
    fallback = sample_bilinear(full, uv)
    if ui:
        return fallback
    dx, dy, confidence, valid = motion
    phase = min(1., max(0., phase))
    p = (uv[0] - phase * dx, uv[1] - phase * dy)
    q = (uv[0] + (1. - phase) * dx, uv[1] + (1. - phase) * dy)
    half = (.5 / len(full[0]), .5 / len(full))
    def inside(xy):
        return all(half[i] <= xy[i] <= 1. - half[i] for i in range(2))
    if valid <= .5 or confidence <= 0 or math.hypot(dx, dy) > max_motion or not inside(p) or not inside(q):
        return fallback
    a, b = sample_bilinear(previous, p), sample_bilinear(current, q)
    difference = max(abs(a[i] - b[i]) for i in range(3))
    t = min(1., max(0., (difference - low) / (high - low)))
    reject = t * t * (3. - 2. * t)
    weight = min(1., max(0., confidence)) * (1. - reject)
    return tuple(fallback[i] * (1 - weight) + (a[i] * (1 - phase) + b[i] * phase) * weight for i in range(4))
