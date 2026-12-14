#!/usr/bin/env python3
"""Fail the build when an @Overwrite does not repeat the target's modifiers.

Mixin compares an @Overwrite method against the method it replaces and aborts
the whole launch on a mismatch:

    InvalidMixinException: STATIC modifier of @Overwrite method
    maxCombinedTextureUnits in veilbridge.mixins.json:VbVeilRenderSystemInit
    does not match the target

That is exactly how the 0.4.0 build died, before any GL call, so the published
jar must not be able to contain that shape. This script walks the compiled
mixin classes, finds every method annotated with
org.spongepowered.asm.mixin.Overwrite, and compares its static-ness with the
target method's static-ness.

The expected values below are read from the Veil sources at tag
mc1.21.1-4.3.2-neoforge (the version this bridge is built against):

  common/src/main/java/foundry/veil/api/client/render/VeilRenderSystem.java:738
      public static int maxCombinedTextureUnits()
  common/src/main/java/foundry/veil/api/client/render/ext/VeilDebug.java:116
      public static VeilDebug get()
  anonymous class VeilRenderSystem$1 implements BooleanSupplier
      public boolean getAsBoolean()          (an instance method)
  common/src/main/java/foundry/veil/api/quasar/particle/RenderStyle.java:58
      public void init()                     (an instance method)
  common/src/main/java/foundry/veil/api/quasar/particle/RenderStyle.java:174
      public void free()                     (an instance method)

They cannot be read from the jar here because the build does not have Veil on
its classpath - it compiles against stubs only. An @Overwrite on a class that
is missing from this table therefore fails the build, so adding one forces a
deliberate check against the target's bytecode.

Usage: guard_overwrites.py <glob of compiled mixin classes>
"""

import glob
import re
import subprocess
import sys

# mixin class simple name -> {method name: is_static in the target}
TARGET_MODIFIERS = {
    "VbVeilRenderSystemInit": {"maxCombinedTextureUnits": True},
    "VbVeilDebug": {"get": True},
    "VbVeilRenderSystemCapabilities": {"getAsBoolean": False},
    # RenderStyle.init() is a plain public instance method (RenderStyle.java:58).
    "VbRenderStyleInit": {"init": False, "free": False},
    # LWJGL's GL15/GL30 buffer entry points are plain public static methods
    # (modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL15.java:464,
    # GL30.java:2123 at tag 3.3.3), and these overwrites replace them wholesale.
    "VbGlBufferBindingTargets": {"glBindBufferBase": True, "glBindBufferRange": True},
    "VbGl15BufferSubData": {"glBufferSubData": True},
    # GL.getCapabilities() is public static (GL.java:225 at tag 3.3.3); the
    # overwrite rethrows the same IllegalStateException after logging the
    # caller, so the modifier check pins the same shape as the target.
    "VbGlNoCapsProbe": {"getCapabilities": True},
}

# javap prints each method as a header line, then descriptor/flags/annotations.
HEADER = re.compile(r"^  (?P<head>\S[^\n]*\([^\n]*\);)\s*$")


def overwrites(dump):
    """Yield (name, is_static) for every @Overwrite method in a javap dump."""
    head, block, blocks = None, [], []
    for line in dump.splitlines() + ["  END();"]:
        match = HEADER.match(line)
        if match:
            if head is not None:
                blocks.append((head, "\n".join(block)))
            head, block = match.group("head"), []
        elif head is not None:
            block.append(line)

    for head, block in blocks:
        if "mixin.Overwrite" not in block:
            continue
        flags = re.search(r"flags: \(([^)]*)\)", block)
        name = head.split("(")[0].split()[-1]
        is_static = "static" in head.split("(")[0] or bool(
            flags and "static" in flags.group(1)
        )
        yield name, is_static


def main():
    pattern = sys.argv[1] if len(sys.argv) > 1 else "/tmp/veil-classes/veilbridge/veil/*.class"
    bad, checked = [], 0
    for path in sorted(glob.glob(pattern)):
        simple = path.rsplit("/", 1)[-1].removesuffix(".class")
        try:
            dump = subprocess.run(
                ["javap", "-v", "-p", path], capture_output=True, text=True, check=True
            ).stdout
        except (OSError, subprocess.CalledProcessError) as error:
            bad.append(f"{simple}: javap failed ({error})")
            continue
        for name, is_static in overwrites(dump):
            checked += 1
            expected = TARGET_MODIFIERS.get(simple, {}).get(name)
            if expected is None:
                bad.append(f"{simple}.{name}: no recorded target modifiers, check Veil's bytecode and add it here")
            elif expected != is_static:
                want = "static" if expected else "instance"
                bad.append(f"{simple}.{name}: @Overwrite is {'static' if is_static else 'instance'}, target is {want}")

    if bad:
        for message in bad:
            print(f"::error::GUARD {message}")
        sys.exit(1)
    print(f"guard ok: {checked} @Overwrite methods match their target modifiers")


if __name__ == "__main__":
    main()
