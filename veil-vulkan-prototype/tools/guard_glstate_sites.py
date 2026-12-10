#!/usr/bin/env python3
"""Fail the build when Veil makes a texture-upload call the bridge does not cover.

0.4.3 died on the client with

    java.lang.IllegalStateException: Unexpected type: 5125
        at net.vulkanmod.gl.GlUtil.vulkanFormat
        at net.vulkanmod.gl.VkGlTexture.updateParams
        at ...DynamicBufferManager$DynamicBuffer.resize

The bridge redirected `GlStateManager._texImage2D` in `DynamicBuffer.init`
only. `resize` makes the same call and was never redirected, so the first
window resize went straight into VulkanMod's format switch, which has no
mapping for GL_UNSIGNED_INT (5125), and crashed the client.

The compile step cannot catch this: it builds against stubs, so an unbridged
call site is invisible there. This guard reads the real Veil jar that ships
inside `release/sable-vulkan-v10-vertex-label-experimental.jar`, lists every
`GlStateManager` texture-upload call site, and requires each one to be listed
below together with the bridge mixin that redirects it. A new call site, or a
mixin that stops redirecting its method, fails the build instead of the client.

Usage: guard_glstate_sites.py [path to the wrapper jar]
Requires jawa (`pip install jawa`).
"""

import io
import os
import re
import sys
import zipfile

from jawa.cf import ClassFile

DEFAULT_JAR = "release/sable-vulkan-v10-vertex-label-experimental.jar"
NESTED = "META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar"
GL_STATE_MANAGER = "com/mojang/blaze3d/platform/GlStateManager"
WATCHED = ("_texImage2D", "_texSubImage2D")

# The two `DynamicBuffer` uploads used to need hand-written mixins; both are now
# covered by the generated guard layer (`VbGuard_*`), which owns every
# GlStateManager upload site. This table is kept as the historical record of
# what a *format-level* degradation would have to preserve, and the check below
# only runs for entries that name a mixin.
COVERED = {
    (
        "foundry/veil/impl/client/render/dynamicbuffer/DynamicBufferManager$DynamicBuffer",
        "init",
        "(II)V",
    ): "VbGuard_foundry_veil_impl_client_render_dynamicbuffer_DynamicBufferManager_DynamicBuffer",
    (
        "foundry/veil/impl/client/render/dynamicbuffer/DynamicBufferManager$DynamicBuffer",
        "resize",
        "(II)V",
    ): "VbGuard_foundry_veil_impl_client_render_dynamicbuffer_DynamicBufferManager_DynamicBuffer",
    # Cubemap uploads are already covered by the generic LWJGL redirect path;
    # recorded here so a change in shape is noticed rather than assumed.
    (
        "foundry/veil/api/client/render/texture/DynamicCubemapTexture",
        "upload",
        "(Lcom/mojang/blaze3d/platform/NativeImage;)V",
    ): "VbGuard_foundry_veil_api_client_render_texture_DynamicCubemapTexture",
    (
        "foundry/veil/api/client/render/texture/DynamicCubemapTexture",
        "upload",
        "(ILcom/mojang/blaze3d/platform/NativeImage;)V",
    ): "VbGuard_foundry_veil_api_client_render_texture_DynamicCubemapTexture",
}

MIXIN_DIRS = ("veil-vulkan-prototype/src/veil/java/veilbridge/veil",
              "veil-vulkan-prototype/src/veil/java/veilbridge/veil/guard")


def veil_jar(path):
    with zipfile.ZipFile(path) as wrapper:
        if NESTED not in wrapper.namelist():
            raise SystemExit(f"::error::GUARD {path} does not contain {NESTED}")
        return zipfile.ZipFile(io.BytesIO(wrapper.read(NESTED)))


def call_sites(inner):
    """Yield (class, method, descriptor, entry point) for each watched call."""
    for name in inner.namelist():
        if not name.endswith(".class"):
            continue
        cls = name[:-len(".class")]
        cf = ClassFile(io.BytesIO(inner.read(name)))
        for method in cf.methods:
            if not method.code:
                continue
            for insn in method.code.disassemble():
                if insn.mnemonic != "invokestatic":
                    continue
                try:
                    ref = cf.constants.get(insn.operands[0].value)
                    owner = ref.class_.name.value
                    entry = ref.name_and_type.name.value
                except Exception:
                    continue
                if owner != GL_STATE_MANAGER or entry not in WATCHED:
                    continue
                yield cls, method.name.value, method.descriptor.value, entry


def mixin_covers(mixin, method, entry):
    path = next((os.path.join(d, f"{mixin}.java") for d in MIXIN_DIRS
                 if os.path.exists(os.path.join(d, f"{mixin}.java"))), None)
    if path is None:
        return f"mixin source missing for {mixin} in {MIXIN_DIRS}"
    source = open(path, encoding="utf-8").read()
    if f'method = "{method}' not in source:
        return f"{mixin} has no @Redirect for {method}"
    if entry not in source:
        return f"{mixin} never mentions {entry} although its target calls it"
    return None


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_JAR
    sites = sorted(set(call_sites(veil_jar(path))))
    problems, checked = [], 0
    for cls, method, descriptor, entry in sites:
        checked += 1
        mixin = COVERED.get((cls, method, descriptor))
        if mixin is None:
            problems.append(
                f"UNCOVERED {cls}.{method}{descriptor} calls {entry} but no bridge mixin is recorded for it"
            )
            continue
        problem = mixin_covers(mixin, method, entry)
        if problem:
            problems.append(f"BROKEN {cls}.{method}{descriptor}: {problem}")

    if problems:
        for problem in problems:
            print(f"::error::GUARD {problem}")
        sys.exit(1)
    print(f"guard ok: {checked} GlStateManager upload sites are covered by a recorded bridge mixin")


if __name__ == "__main__":
    main()
