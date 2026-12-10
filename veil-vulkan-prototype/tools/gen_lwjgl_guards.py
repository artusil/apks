#!/usr/bin/env python3
"""Generate the guard mixins that sit between Veil and LWJGL's native GL entry points.

Why this exists
---------------
Every client crash this project has hit has the same shape:

    Problematic frame:
    C  [lwjgl_opengl.dll+0xe5f5]

    Java frames:
    j  org.lwjgl.opengl.GL11C.nglGenTextures(IJ)V+0
    j  org.lwjgl.opengl.GL11C.glGenTextures(Ljava/nio/IntBuffer;)V+8
    j  foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager.<init>(II)V+112

A Vulkan window has no OpenGL function table, so the `native` body of every
LWJGL GL method dereferences a null pointer. The JVM dies inside native code
before any Java exception can be thrown, so 0.4.1 -> 0.4.4 kept moving the crash
one call site at a time: fix `DynamicBuffer.init`, crash in `resize`; fix that,
crash in `DynamicBufferManager.<init>`. Patching individually cannot converge -
Veil makes 792 direct LWJGL GL calls from 113 classes.

What this generates
-------------------
One `@Redirect` per call site, on the Veil class that makes it. The handler does
exactly one of two things and never reaches LWJGL:

  * forwards to VulkanMod's emulation when the bridge has a counterpart that is
    known to be equivalent for that call shape, or
  * records the call once as `[veil_gl_bridge] hint: <class>.<method> -> <GL
    entry>` and returns a neutral value (`0`, `false`, `null`).

The result is that Veil can no longer fault a native call: unsupported work is
skipped with a named log line, which is the degradation policy this project
promised - "disable the unsupported feature, do not let it crash". The log line
is also the measurement: it names which GL entry point the next real
implementation has to provide.

Determinism
-----------
The generator reads two real jars - the Veil jar embedded in the Sable wrapper
and VulkanMod's own jar - and is fully deterministic, so CI regenerates into a
temporary directory and fails when the committed output differs.

    python3 veil-vulkan-prototype/tools/gen_lwjgl_guards.py [--check]
"""

from __future__ import annotations

import collections
import io
import os
import re
import shutil
import sys
import tempfile
import zipfile

from jawa.cf import ClassFile

# org.spongepowered.asm.mixin.extensibility.IMixinConfig.DEFAULT_PRIORITY, the
# priority Mixin gives a mixin that does not state one.
DEFAULT_MIXIN_PRIORITY = 1000

VEIL_WRAPPER = "release/sable-vulkan-v10-vertex-label-experimental.jar"
VEIL_NESTED = "META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar"
VULKANMOD_JAR = "vulkanmod-0.5.5-dev+3.1.jar"
# Sable ships its own GL code next to Veil in the same wrapper jar. Until 0.6.4
# only the nested Veil jar was scanned, so Sable's 34 LWJGL calls in 8 classes
# (DSAStagingBuffer, FancySubLevelCommandBuilder, WaterOcclusionRenderer,
# BucketRenderBuffer, ...) ran unguarded - a native call in lwjgl_opengl.dll with
# no Java frame, which is exactly the crash that survived every guard fix.
SABLE_ROOTS = ("dev/ryanhcode/sable/",)
# (class, method, descriptor) that the hand-written layer replaces wholesale with
# `@Overwrite`. The generated guard must not touch them: 0.5.1 died with
#   "@At(INVOKE) ... cannot inject into VeilRenderSystem$1::getAsBoolean()Z"
# because `VbVeilRenderSystemCapabilities` overwrote that method - deleting the
# only `GL.getCapabilities()` in it - while the guard layer still tried to wrap
# that call. Mixin treats a missing injection point as a hard error, not a skip,
# so the pair has to be excluded here and the exclusion is what the guard checks.
OVERWRITTEN = {
    ("foundry/veil/api/client/render/VeilRenderSystem$1", "getAsBoolean", "()Z"),
    ("foundry/veil/api/client/render/VeilRenderSystem", "maxCombinedTextureUnits", "()I"),
    ("foundry/veil/api/client/render/ext/VeilDebug", "get", "()Lfoundry/veil/api/client/render/ext/VeilDebug;"),
    ("foundry/veil/api/quasar/particle/RenderStyle", "init", "()V"),
    ("foundry/veil/api/quasar/particle/RenderStyle", "free", "()V"),
}
SHIM_PKG = "veilbridge"
GUARD_PACKAGE = "veilbridge.guard"
OUT_DIR = "veil-vulkan-prototype/src/veil/java/veilbridge/guard"
GUARD_CONFIG = "veil-vulkan-prototype/src/main/resources/veilbridge.guard.mixins.json"
# Veil's own mixins copy GL calls into vanilla classes, so the guard layer cannot
# reach them from the side of the Veil class that makes the call: Mixin refuses a
# mixin on a mixin. They are guarded instead by a mixin at lower priority on the
# same *vanilla* target, which by then contains the copied handler. That is the
# remaining hole 0.5.1 and 0.5.2 left open - 55 call sites across 9 Veil mixins,
# including every call in PerformanceRenderTargetMixin, which is exactly the
# code that runs when the client dies right after VeilRenderer.resize.
VEIL_MIXIN_PACKAGE = "foundry.veil.guard"
VEIL_MIXIN_DIR = "veil-vulkan-prototype/src/veil/java/foundry/veil/guard"
VEIL_MIXIN_CONFIG = "veil-vulkan-prototype/src/main/resources/veilbridge.veil.guard.mixins.json"
MIXIN_PLUGIN = "veilbridge.VbVeilGuardPlugin"

# Sable's own mixins (not its classes) reach GL20C/GL30C/GL43C as well, and Mixin
# refuses a mixin on a mixin, so these guards sit on the vanilla targets too. A
# separate package and config keeps them out of Veil's plugin, whose whole job is
# the Veil-mixin handshake.
SABLE_MIXIN_PACKAGE = "dev.ryanhcode.sable.guard"
SABLE_MIXIN_DIR = "veil-vulkan-prototype/src/sable/java/dev/ryanhcode/sable/guard"
SABLE_MIXIN_CONFIG = "veil-vulkan-prototype/src/main/resources/veilbridge.sable.guard.mixins.json"

# ---------------------------------------------------------------------------
# Third-party mods: the hole the first twenty jars never touched.
#
# Every guard so far sits on Veil and Sable classes. The 0.6.6 log ends at
# `VeilRenderer.resize done 925x530` and then dies natively with no Java frame,
# which means the faulting call is not a Veil call - so the remaining unguarded
# direct LWJGL calls in the *pack* had to be measured instead of guessed. A scan
# of every NeoForge jar in this repository for `invokestatic org/lwjgl/opengl/*`,
# minus the entry points VulkanMod's own `compatibility.gl.GLxxM` mixins
# overwrite, leaves exactly these holes:
#
#   aeronautics (Create: Aeronautics)
#     GL30.glCullFace(I)V            ClientBalloonEffectRenderer.renderBalloonEffects
#     GL11.glReadPixels(IIIIII[I)V   DiagramScreen.aabbInFramebuffer
#   vss (Valkyrien Skies-style far players)
#     GL11.glGetBoolean(I)Z          FarPlayerClientRenderer.renderFarPlayers
#                                    NormalRenderPipelineDepthMaskMixin (target is
#                                    me.cortex.voxy's NormalRenderPipeline)
#
# `glCullFace`, `glReadPixels` and `glGetBoolean` have no VulkanMod overwrite and
# no emulation, so each of them executes a native body against a null function
# table. Aeronautics' renderer runs per frame on the render thread - the same
# window as the crash. The handlers are not per-site guesses: `glCullFace` is
# forwarded to the same LWJGL call, which VulkanMod's `glEnable`/`glDisable`
# overwrites make a no-op, while the two read-backs are answered with the neutral
# value so the caller's logic continues instead of dying.
#
# Mixin refuses a mixin on a mixin, so VSS's GL calls (inside its own mixin) are
# redirected on the vanilla *target* it merges into - the same mechanism as the
# Sable layer. A target from a mod that is not installed is harmless: every
# handler is `require = 0`, and the config is not `required`.
PACK_JARS = (
    ("release/aeronautics-vulkan-experimental.jar", "aeronautics"),
    ("vss-0.2.12-neoforge-1.21.1.jar", "vss"),
)
# Entry points VulkanMod genuinely has no body for. Everything else a pack mod
# calls is already overwritten by its `compatibility.gl.GLxxM` mixins.
PACK_HOLES = {
    ("GL30", "glCullFace", "(I)V"),
    ("GL11", "glReadPixels", "(IIIIII[I)V"),
    ("GL11", "glGetBoolean", "(I)Z"),
}
# Nested jars: the jarjar layout of a NeoForge wrapper.
PACK_NESTED_PREFIX = "META-INF/jarjar/"
PACK_MIXIN_PACKAGE = "veilbridge.pack.guard"
PACK_MIXIN_DIR = "veil-vulkan-prototype/src/pack/java/veilbridge/pack/guard"
PACK_MIXIN_CONFIG = "veil-vulkan-prototype/src/main/resources/veilbridge.pack.guard.mixins.json"

# ---------------------------------------------------------------------------
# Forwarding table: (GL entry, descriptor) -> VeilGlShim method with the same
# descriptor. Only call shapes where VulkanMod's emulation is equivalent to a
# real GL2/GL3 implementation are listed; everything else is degraded.
#
# Deliberately absent and therefore degraded:
#   * every `glGet*` query - VulkanMod has no answers (its own GL11M.glGetInteger
#     returns 0), so inventing a value would be worse than reporting it;
#   * all direct-state-access and ARB entry points - VulkanMod emulates none of
#     them, and its surface is a single bound texture/framebuffer at a time;
#   * cube-map and array targets - `VkGlTexture` tracks one bound texture and
#     would attach the wrong object.
# ---------------------------------------------------------------------------
FORWARD = {
    # textures
    ("glGenTextures", "(I)I"): "glGenTexture",
    ("glGenTextures", "(Ljava/nio/IntBuffer;)V"): "glGenTextures",
    ("glGenTextures", "([I)V"): "glGenTextures",
    ("glDeleteTextures", "(I)V"): "glDeleteTexture",
    ("glDeleteTextures", "(Ljava/nio/IntBuffer;)V"): "glDeleteTextures",
    ("glDeleteTextures", "([I)V"): "glDeleteTextures",
    ("glBindTexture", "(II)V"): "glBindTexture",
    ("glTexParameteri", "(III)V"): "glTexParameteri",
    ("glTexParameterf", "(IIF)V"): "glTexParameterf",
    ("glTexImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"): "glTexImage2D",
    ("glTexSubImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"): "glTexSubImage2D",
    ("glActiveTexture", "(I)V"): "glActiveTexture",
    ("glPixelStorei", "(II)V"): "glPixelStorei",
    # framebuffers and renderbuffers
    ("glGenFramebuffers", "(I)I"): "glGenFramebuffer",
    ("glGenFramebuffers", "(Ljava/nio/IntBuffer;)V"): "glGenFramebuffers",
    ("glBindFramebuffer", "(II)V"): "glBindFramebuffer",
    ("glFramebufferTexture2D", "(IIIII)V"): "glFramebufferTexture2D",
    ("glCheckFramebufferStatus", "(I)I"): "glCheckFramebufferStatus",
    ("glDeleteFramebuffers", "(I)V"): "glDeleteFramebuffer",
    ("glDeleteFramebuffers", "(Ljava/nio/IntBuffer;)V"): "glDeleteFramebuffers",
    ("glGenRenderbuffers", "(I)I"): "glGenRenderbuffer",
    ("glBindRenderbuffer", "(II)V"): "glBindRenderbuffer",
    ("glRenderbufferStorage", "(IIII)V"): "glRenderbufferStorage",
    ("glFramebufferRenderbuffer", "(IIII)V"): "glFramebufferRenderbuffer",
    ("glBlitFramebuffer", "(IIIIIIIIII)V"): "glBlitFramebuffer",
    # buffers
    ("glGenBuffers", "(I)I"): "glGenBuffer",
    ("glGenBuffers", "(Ljava/nio/IntBuffer;)V"): "glGenBuffers",
    ("glBindBuffer", "(II)V"): "glBindBuffer",
    ("glBufferData", "(ILjava/nio/ByteBuffer;I)V"): "glBufferData",
    ("glBufferData", "(IJI)V"): "glBufferData",
    ("glMapBuffer", "(II)Ljava/nio/ByteBuffer;"): "glMapBuffer",
    ("glDeleteBuffers", "(I)V"): "glDeleteBuffer",
    ("glDeleteBuffers", "(Ljava/nio/IntBuffer;)V"): "glDeleteBuffers",
    # programs
    ("glCreateProgram", "()I"): "glCreateProgram",
    ("glUseProgram", "(I)V"): "glUseProgram",
}

# Vanilla's own wrappers. VulkanMod already routes every one of these, so the
# guard layer forwards instead of degrading: a miss here would break vanilla
# texture/framebuffer state that VulkanMod does implement.
GL_STATE_MANAGER = "com/mojang/blaze3d/platform/GlStateManager"
VANILLA_FORWARD = {
    ("_texImage2D", "(IIIIIIIILjava/nio/IntBuffer;)V"): "glTexImage2DIntBuffer",
    ("_texSubImage2D", "(IIIIIIIIJ)V"): "glTexSubImage2DLong",
    ("_bindTexture", "(I)V"): "glBindTexture2DState",
    ("_texParameter", "(III)V"): "glTexParameteriState",
    ("_texParameter", "(IIF)V"): "glTexParameterfState",
    ("_pixelStore", "(II)V"): "glPixelStorei",
    ("_glBindFramebuffer", "(II)V"): "glBindFramebuffer",
    ("_glBindBuffer", "(II)V"): "glBindBuffer",
    ("_glGenBuffers", "()I"): "glGenBuffer",
    ("_glDeleteBuffers", "(I)V"): "glDeleteBuffer",
    ("_glUseProgram", "(I)V"): "glUseProgram",
    # VulkanMod has no vertex arrays at all (its GlStateManager mixin returns 0),
    # so there is nothing to forward to; the call becomes a logged no-op.
}

DEFAULTS = {"V": "", "I": "0", "J": "0L", "F": "0.0F", "D": "0.0D",
            "Z": "false", "B": "(byte) 0", "S": "(short) 0", "C": "(char) 0"}


class Desc:
    """A JVM method descriptor, split into source-level pieces."""

    def __init__(self, desc: str):
        self.desc = desc
        close = desc.index(")")
        self.params = split_params(desc[1:close])
        self.ret = desc[close + 1:]

    def param_source(self):
        return ", ".join(f"{java_type(p)} arg{i}" for i, p in enumerate(self.params))

    def args(self):
        return ", ".join(self.args_list())

    def args_list(self):
        return [f"arg{i}" for i in range(len(self.params))]

    def return_source(self):
        return java_type(self.ret)

    def default(self):
        if self.ret in DEFAULTS:
            return DEFAULTS[self.ret]
        return "null"


def split_params(text: str):
    out, i = [], 0
    while i < len(text):
        start = i
        while text[i] == "[":
            i += 1
        if text[i] == "L":
            i = text.index(";", i)
        i += 1
        out.append(text[start:i])
    return out


PRIMS = {"I": "int", "J": "long", "F": "float", "D": "double",
         "Z": "boolean", "B": "byte", "S": "short", "C": "char", "V": "void"}


def java_type(desc: str) -> str:
    if desc in PRIMS:
        return PRIMS[desc]
    if desc.startswith("["):
        return java_type(desc[1:]) + "[]"
    if desc.startswith("L") and desc.endswith(";"):
        return desc[1:-1].replace("/", ".")
    raise SystemExit(f"::error::generator: cannot render type {desc!r}")


def veil_mixins(nested: zipfile.ZipFile):
    return {n[:-6] for n in nested.namelist()
            if n.endswith(".class") and "/mixin/" in n}


# Filled by collect_sites(); used by the per-site filter below.
VULKANMOD_HANDLED = set()
SKIPPED_PASSTHROUGH = [0]


# GlStateManager entry points VulkanMod rewrites but whose rewrite is itself the
# problem: `_texImage2D`/`_texSubImage2D` run the unsupported-format switch that
# threw `Unexpected type: 5125` in 0.4.3, and the bridge answers those two by
# allocating an RGBA8 texture instead. They stay guarded even though VulkanMod
# "handles" them - the handling is what used to kill the launch.
BRIDGED_DESPITE_VULKANMOD = {"_texImage2D", "_texSubImage2D"}


# Filled by collect_sites(); VulkanMod's @Overwrite set on the LWJGL classes.
GL_OVERWRITES = set()


def gl_passthrough(owner_simple: str, entry: str, desc: str) -> bool:
    """True when VulkanMod already replaces the body of this LWJGL entry point.

    `GL11C` is the callable facade of `GL11` and inherits every one of its
    methods, so an `@Overwrite` on `GL11.glBindTexture` is the body that runs for
    a `GL11C.glBindTexture` call. Guarding such a call replaces VulkanMod's
    working emulation with a reflective lookup that may find nothing.

    Textures stay guarded where VulkanMod's rewrite is the problem
    (`glTexImage2D`/`glTexSubImage2D` with the unsupported formats), same rule as
    for `GlStateManager`.
    """
    target = GL_FACADE.get(owner_simple)
    if target is None:
        return False
    if entry in GL_ENTRY_STAYS_GUARDED:
        return False
    return (target, entry, desc) in GL_OVERWRITES


# VulkanMod overwrites these but its version is what used to kill the launch: the
# format switch in `GL11M.glTexImage2D` throws `Unexpected type: 5125`, which is
# why the bridge allocates an RGBA8 texture instead.
GL_ENTRY_STAYS_GUARDED = {"glTexImage2D", "glTexSubImage2D"}


def passed_through_by_vulkanmod(entry: str) -> bool:
    """True when VulkanMod's own rewrite of this entry point is the right path."""
    return entry in VULKANMOD_HANDLED and entry not in BRIDGED_DESPITE_VULKANMOD


def vulkanmod_gl_wrappers():
    """GlStateManager methods VulkanMod itself redirects to its emulation.

    Read from `net.vulkanmod.mixin.render.GlStateManagerM`: every method in that
    mixin carries a `@Redirect`/`@Overwrite` annotation, i.e. VulkanMod replaces
    the body of that `GlStateManager` entry point with a call into
    `net.vulkanmod.gl.*`. Veil's calls to those same methods therefore already
    reach the emulation - through vanilla's own wrapper, which every other mod in
    the pack uses.

    Guarding them was not neutral: 117 of Veil's 127 `GlStateManager` calls went
    through `VeilGlSink`, which found no counterpart in `net.vulkanmod.gl` (the
    emulation lives in this mixin, not in those classes) and degraded a working
    framebuffer bind, texture parameter set or pitch store into a no-op. That is
    a plausible reason the client kept dying right after `resize done` with every
    call "guarded".
    """
    with zipfile.ZipFile(VULKANMOD_JAR) as jar:
        cf = ClassFile(io.BytesIO(jar.read("net/vulkanmod/mixin/render/GlStateManagerM.class")))
    handled = set()
    for method in cf.methods:
        names = {a.name.value for a in (method.attributes or [])}
        if "RuntimeVisibleAnnotations" in names:
            handled.add(method.name.value)
    return handled


# VulkanMod also rewrites the LWJGL classes themselves, not just vanilla's
# GlStateManager wrapper: `net.vulkanmod.mixin.compatibility.gl.GL11M` carries 33
# `@Overwrite` methods on `org.lwjgl.opengl.GL11`, GL15M nine on GL15, GL30M
# twelve on GL30, GL14M one on GL14. A call from Veil to `GL11C.glBindTexture` is
# a call to an *inherited* method of `GL11`, so VulkanMod's overwrite is the body
# that runs - unless the guard redirects the call first, which is exactly what
# 0.6.2 and 0.6.3 did. `GL12C.glGenTextures(IntBuffer)` is the case that proves
# the cost: `GL11M` overwrites `glGenTextures()I`, but there is no overwrite for
# the buffer form, so the guard took it, the sink had no counterpart, the id array
# stayed zero, and `DynamicBufferManager` allocated texture 0 and then dereferenced
# a null `boundTexture` in `VkGlTexture.texImage2D`.
GL_MIXIN_PREFIX = "net/vulkanmod/mixin/compatibility/gl/"
# `GL11C`/`GL12C`/... are the callable-extensions facade of `GL11`/`GL12`/...,
# and every method a `GLxxC` call names is declared on the matching `GLxx`.
GL_FACADE = {"GL": "GL", **{f"GL{n}C": f"GL{n}" for n in range(11, 47)}}


def vulkanmod_gl_overwrites():
    """{(lwjgl class simple name, method name, descriptor)} VulkanMod overwrites.

    The descriptors are read from the mixin's own methods, which have to match the
    target exactly for `@Overwrite` to apply, so this is the set of LWJGL entry
    points whose body VulkanMod has already replaced with its emulation.
    """
    out = set()
    with zipfile.ZipFile(VULKANMOD_JAR) as jar:
        for name in jar.namelist():
            if not name.startswith(GL_MIXIN_PREFIX) or not name.endswith("M.class"):
                continue
            cf = ClassFile(io.BytesIO(jar.read(name)))
            target = gl_mixin_target(cf)
            if not target:
                continue
            for method in cf.methods:
                if "RuntimeVisibleAnnotations" not in {a.name.value for a in (method.attributes or [])}:
                    continue
                out.add((target, method.name.value, method.descriptor.value))
    return out


def gl_mixin_target(cf):
    """The `org/lwjgl/opengl/GLxx` simple name a VulkanMod GL mixin overwrites."""
    import struct
    for attribute in cf.attributes:
        if attribute.name.value not in ("RuntimeInvisibleAnnotations", "RuntimeVisibleAnnotations"):
            continue
        data = attribute.info
        count = struct.unpack(">H", data[:2])[0]
        offset = 2
        for _ in range(count):
            type_index = struct.unpack(">H", data[offset:offset + 2])[0]
            offset += 2
            pairs = struct.unpack(">H", data[offset:offset + 2])[0]
            offset += 2
            values = {}
            for _ in range(pairs):
                name_index = struct.unpack(">H", data[offset:offset + 2])[0]
                offset += 2
                key = cf.constants.get(name_index).value
                value, offset = _annotation_value(cf, data, offset)
                values[key] = value
            if cf.constants.get(type_index).value != "Lorg/spongepowered/asm/mixin/Mixin;":
                continue
            raw = values.get("value") or []
            if isinstance(raw, tuple):
                raw = [raw]
            for item in raw:
                text = item[1] if isinstance(item, tuple) else item
                if isinstance(text, str) and text.startswith("Lorg/lwjgl/opengl/"):
                    return text[1:-1].split("/")[-1]
    return None


def _annotation_value(cf, data, offset):
    """One annotation element value, advancing past it."""
    import struct
    tag = chr(data[offset])
    offset += 1
    if tag in "BCDFIJSZs":
        index = struct.unpack(">H", data[offset:offset + 2])[0]
        return cf.constants.get(index).value, offset + 2
    if tag == "e":
        return ("enum",), offset + 4
    if tag == "c":
        index = struct.unpack(">H", data[offset:offset + 2])[0]
        return ("class", cf.constants.get(index).value), offset + 2
    if tag == "[":
        count = struct.unpack(">H", data[offset:offset + 2])[0]
        offset += 2
        items = []
        for _ in range(count):
            value, offset = _annotation_value(cf, data, offset)
            items.append(value)
        return items, offset
    raise SystemExit(f"::error::guard: cannot parse annotation element {tag!r}")


VOID_HINT = {"_glBindVertexArray": "_glBindVertexArray: VulkanMod leaves it as a null GL table call; the "
                                   "VAO is not created, this is the layer-2 gap",
             "_getActiveTexture": "_getActiveTexture: VulkanMod does not track the active unit"}


def pack_archives():
    """(label, zipfile) for every class-bearing archive of one pack mod."""
    for path, label in PACK_JARS:
        if not os.path.exists(path):
            raise SystemExit(f"::error::generator: missing {path}")
        with zipfile.ZipFile(path) as jar:
            yield label, path, jar
            for name in sorted(jar.namelist()):
                if not name.startswith(PACK_NESTED_PREFIX) or not name.endswith(".jar"):
                    continue
                inner = zipfile.ZipFile(io.BytesIO(jar.read(name)))
                yield label, path + "!" + name, inner


def pack_class_mixin_paths(label, archive):
    """{class internal name: [vanilla targets]} for one pack mod's own mixins.

    Same rule as for Sable's mixins: Mixin refuses a mixin on a mixin, so a GL
    call made from inside a pack mod's mixin is redirected on the class the mixin
    is applied to. Read from the mod's own mixin configs, because that is what
    decides whether a mixin exists at all (VSS lists Voxy's pipeline as a client
    mixin, and Voxy itself is optional).
    """
    import json
    configs = {}
    for name in sorted(archive.namelist()):
        if not name.endswith(".mixins.json"):
            continue
        try:
            config = json.loads(archive.read(name))
        except Exception:
            continue
        if not isinstance(config, dict):
            continue
        package = config.get("package", "")
        for key in ("client", "server", "mixins"):
            for entry in config.get(key) or []:
                configs[package + "." + entry] = config
    targets = {}
    for cls in sorted(configs):
        path = cls.replace(".", "/") + ".class"
        if path not in archive.namelist():
            continue
        cf = ClassFile(io.BytesIO(archive.read(path)))
        annotation = class_annotation(cf, "Lorg/spongepowered/asm/mixin/Mixin;")
        if not annotation:
            continue
        raw = annotation.get("targets") or annotation.get("value")
        if isinstance(raw, list) and raw and isinstance(raw[0], tuple):
            raw = [v[1] for v in raw]
        elif isinstance(raw, tuple):
            raw = [raw[1]]
        resolved = []
        for value in raw or []:
            text = value
            if text.startswith("L") and text.endswith(";"):
                text = text[1:-1]
            else:
                text = text.replace(".", "/")
            resolved.append(text)
        if resolved:
            targets[path[:-6]] = resolved
    return targets


def collect_pack_sites():
    """Call sites of the measured holes, grouped by the class Mixin can reach.

    Returns {(mixin target, label, where): {(method, method desc): [(owner, name,
    desc, ordinal)]}}, where `where` is the class the call literally lives in - a
    mod class for a direct call, or the mod's mixin for one that Mixin merges
    into a vanilla class.
    """
    sites = collections.defaultdict(lambda: collections.defaultdict(list))
    for label, path, archive in pack_archives():
        mixins = pack_class_mixin_paths(label, archive)
        for name in sorted(archive.namelist()):
            if not name.endswith(".class"):
                continue
            cls = name[:-6]
            cf = ClassFile(io.BytesIO(archive.read(name)))
            for method in cf.methods:
                if not method.code:
                    continue
                seen = collections.Counter()
                for insn in method.code.disassemble():
                    if insn.mnemonic != "invokestatic":
                        continue
                    try:
                        ref = cf.constants.get(insn.operands[0].value)
                        owner = ref.class_.name.value
                        entry = ref.name_and_type.name.value
                        desc = ref.name_and_type.descriptor.value
                    except Exception:
                        continue
                    if not owner.startswith("org/lwjgl/opengl/"):
                        continue
                    simple = owner.split("/")[-1]
                    if (simple, entry, desc) not in PACK_HOLES:
                        continue
                    key = (simple, entry, desc)
                    where = f"{cls.split('/')[-1]}.{method.name.value}"
                    # A mixin's call is guarded on the class it lands in.
                    for target in mixins.get(cls, [cls]):
                        sites[(target, label, where)][(method.name.value, method.descriptor.value)].append(
                            (simple, entry, desc, seen[key]))
                    seen[key] += 1
    return sites


def generate_pack_guards(out_dir: str):
    """One guard mixin per (mixin target, pack mod, class making the call)."""
    sites = collect_pack_sites()
    if not sites:
        raise SystemExit("::error::generator: no pack GL call sites found")
    if os.path.isdir(out_dir):
        shutil.rmtree(out_dir)
    os.makedirs(out_dir)
    names, total = [], 0
    for (target, label, where) in sorted(sites):
        methods = sites[(target, label, where)]
        cls = mixin_class_name(f"{label}_{where}").replace("VbGuard_", "VbPack_")
        names.append(cls)
        body, index = [], 0
        for (method, mdesc) in sorted(methods):
            for owner, name, desc, ordinal in sorted(
                    methods[(method, mdesc)], key=lambda c: (c[1], c[2], c[3])):
                d = Desc(desc)
                total += 1
                body.append(SITE.format(
                    gl=f"{owner}.{name}{desc}",
                    where=where,
                    ordinal=ordinal,
                    selector=escape(method + mdesc), require="0",
                    method=escape(method + mdesc),
                    owner=owner, name=name, desc=escape(desc),
                    target_owner="org/lwjgl/opengl/" + owner,
                    ret=d.return_source(), handler=f"veil$pack$guard${index}",
                    abstract="",
                    params=d.param_source(),
                    body=site_body(owner, name, desc, where),
                ))
                index += 1
        header = FILE_HEADER.format(
            internal=f"{label}: {where} -> {target}", count=index, forwards=index,
            forwarded=", ".join(sorted({f"{n}{d}" for v in methods.values() for (_, n, d, _) in v})),
            target=escape(target.replace("/", ".")), cls=cls, kind="abstract class",
        ).replace("package veilbridge.guard;", f"package {PACK_MIXIN_PACKAGE};")
        # The generated header describes the Veil layer's dispatch; these sites
        # are the measured holes of third-party mods and each one has a named
        # body in `PACK_FORWARD`, so say that instead of claiming the sink.
        header = header.replace(
            " * {{@code VeilGlSink}}, which resolves the entry point at runtime and degrades to\n"
            " * the neutral value only where VulkanMod has no counterpart.",
            " * a named {@code VeilGlShim} body: a query VulkanMod itself answers is\n"
            " * forwarded to VulkanMod's mixin, and only the read-backs VulkanMod does\n"
            " * not implement at all answer with a neutral value.")
        with open(os.path.join(out_dir, cls + ".java"), "w", encoding="utf-8") as handle:
            handle.write(header + "".join(body) + "}\n")
    return names, total


def collect_sites():
    """Return {(veil class, method, method desc): [(owner, name, desc, ordinal)]}."""
    global VULKANMOD_HANDLED, GL_OVERWRITES
    VULKANMOD_HANDLED = vulkanmod_gl_wrappers()
    GL_OVERWRITES = vulkanmod_gl_overwrites()
    sites = collections.defaultdict(list)
    with zipfile.ZipFile(VEIL_WRAPPER) as wrapper:
        nested = zipfile.ZipFile(io.BytesIO(wrapper.read(VEIL_NESTED)))
        own_mixins = veil_mixins(nested)
        sources = [(nested, own_mixins)]
        # Sable's own classes, from the wrapper itself.
        # Sable's own mixins cannot be redirected in place either: the guard for
        # them goes on the vanilla class they merge into, so they are collected
        # with the target substituted below.
        SABLE_MIXIN_TARGET.clear()
        SABLE_MIXIN_TARGET.update(sable_mixin_targets(wrapper))
        sable = set(SABLE_MIXIN_TARGET)
        sources.append((wrapper, sable))
        for archive, own_mixins in sources:
            for name in sorted(archive.namelist()):
                if not name.endswith(".class"):
                    continue
                cls = name[:-6]
                if any(cls.startswith(root) for root in SABLE_ROOTS) and archive is nested:
                    continue
                if archive is wrapper and not any(cls.startswith(root) for root in SABLE_ROOTS):
                    continue
                if cls in own_mixins:
                    # Mixin cannot target a mixin; those classes get their GL calls
                    # through the vanilla/VulkanMod paths anyway.
                    continue
                collect_class_sites(archive, name, cls, sites)
    return sites


def collect_class_sites(archive, name, cls, sites):
    """Every guarded GL call site inside one class file."""
    cf = ClassFile(io.BytesIO(archive.read(name)))
    for method in cf.methods:
        if not method.code:
            continue
        if (cls, method.name.value, method.descriptor.value) in OVERWRITTEN:
            continue
        seen = collections.Counter()
        for insn in method.code.disassemble():
            if insn.mnemonic != "invokestatic":
                continue
            try:
                ref = cf.constants.get(insn.operands[0].value)
                owner = ref.class_.name.value
                entry = ref.name_and_type.name.value
                desc = ref.name_and_type.descriptor.value
            except Exception:
                continue
            if owner == GL_STATE_MANAGER.replace(".", "/"):
                if passed_through_by_vulkanmod(entry):
                    # VulkanMod already redirects this GlStateManager entry
                    # point into net.vulkanmod.gl; leaving Veil's call alone
                    # keeps it on that path. Wrapping it here would replace a
                    # working emulation call with a lookup that has no
                    # counterpart to find.
                    SKIPPED_PASSTHROUGH[0] += 1
                    continue
                simple = GL_STATE_MANAGER
                key = (simple, entry, desc)
                sites[(cls, method.name.value, method.descriptor.value)].append(
                    (simple, entry, desc, seen[key]))
                seen[key] += 1
                continue
            if not owner.startswith("org/lwjgl/opengl/"):
                continue
            simple = owner.split("/")[-1]
            if gl_passthrough(simple, entry, desc):
                # VulkanMod's @Overwrite on the LWJGL class is the body
                # that runs; redirecting would bypass the emulation.
                SKIPPED_PASSTHROUGH[0] += 1
                continue
            key = (simple, entry, desc)
            sites[(cls, method.name.value, method.descriptor.value)].append(
                (simple, entry, desc, seen[key]))
            seen[key] += 1


SABLE_MIXIN_TARGET = {}
# Guards over Sable's own mixins must be applied after Sable merged its handler
# into the vanilla method, which Mixin only allows at a strictly higher priority.
SABLE_MIXIN_PRIORITY = 2000


def sable_mixin_targets(wrapper):
    """{sable mixin internal: target internal} from the shipped mixin configs.

    `dev.ryanhcode.sable.mixin.sublevel_render.fancy.ProgramMixin` reaches
    `GL20C.glGetShaderSource` and, like Veil's mixins, cannot be guarded by
    redirecting inside the mixin itself - so the redirect goes on the vanilla
    class it is applied to, at a priority above Sable's.
    """
    import json
    import struct
    targets = {}
    for name in ("sable.mixins.json", "sable-neoforge.mixins.json"):
        try:
            config = json.loads(wrapper.read(name))
        except KeyError:
            continue
        prefix = config.get("package", "").replace(".", "/")
        listed = []
        for key in ("mixins", "client", "server"):
            listed.extend(config.get(key) or [])
        for entry in listed:
            internal = (prefix + "/" + entry.replace(".", "/")) if prefix else entry
            path = internal + ".class"
            if path not in wrapper.namelist():
                continue
            cf = ClassFile(io.BytesIO(wrapper.read(path)))
            annotation = class_annotation(cf, "Lorg/spongepowered/asm/mixin/Mixin;")
            if not annotation:
                continue
            raw = annotation.get("targets") or annotation.get("value")
            if isinstance(raw, list) and raw and isinstance(raw[0], tuple):
                raw = [v[1] for v in raw]
            elif isinstance(raw, tuple):
                raw = [raw[1]]
            for text in raw or []:
                if text.startswith("L") and text.endswith(";"):
                    text = text[1:-1]
                else:
                    text = text.replace(".", "/")
                targets[internal] = text
    return targets


def veil_mixin_targets(nested):
    """{veil mixin internal name: [vanilla target internal names]}, from the configs.

    Read from the shipped `veil.*.mixins.json` files rather than from the
    `@Mixin` annotation, because the configs are what actually decides whether a
    mixin is applied: the `VeilMixinPluginImpl` disables whole groups (sodium vs
    vanilla compat, iris, three performance incompatibilities).
    """
    import json
    out = collections.defaultdict(list)
    for name in sorted(nested.namelist()):
        if not name.endswith(".mixins.json"):
            continue
        config = json.loads(nested.read(name))
        package = config.get("package", "")
        for key in ("client", "server", "mixins"):
            for entry in config.get(key) or []:
                cls = package + "." + entry
                out[cls] = config
    return out


def collect_veil_mixin_sites(sable=False):
    """Call sites inside third-party mixins, grouped by the vanilla class they land in.

    Returns {(vanilla target, mixin, handler method, handler desc):
             [(owner, name, desc, ordinal)]}.
    """
    with zipfile.ZipFile(VEIL_WRAPPER) as wrapper:
        nested = zipfile.ZipFile(io.BytesIO(wrapper.read(VEIL_NESTED)))
        archive = wrapper if sable else nested
        configs = {}
        for name in sorted(archive.namelist()):
            if not name.endswith(".mixins.json"):
                continue
            if sable and not name.startswith("sable"):
                # Veil's nested jar ships its own configs; those are the first pass.
                continue
            import json
            config = json.loads(archive.read(name))
            package = config.get("package", "")
            for key in ("client", "server", "mixins"):
                for entry in config.get(key) or []:
                    configs[package + "." + entry] = config
        targets = {}
        priorities = {}
        sites = collections.defaultdict(list)
        for cls, config in sorted(configs.items()):
            path = cls.replace(".", "/") + ".class"
            if path not in archive.namelist():
                continue
            cf = ClassFile(io.BytesIO(archive.read(path)))
            annotation = class_annotation(cf, "Lorg/spongepowered/asm/mixin/Mixin;")
            if not annotation:
                continue
            # Mixin does not default the priority to 0: a mixin whose annotation
            # has no `priority` gets the config's `mixinPriority`, which defaults
            # to IMixinConfig.DEFAULT_PRIORITY (1000). Reading 0 here made every
            # guard run *before* the Veil handler it is supposed to patch, and
            # Mixin then refused the injection outright:
            #   "cannot inject into RenderTarget::veil$clearColorBuffer(Z)V merged
            #    by ...PerformanceRenderTargetMixin with priority 1000"
            # A config's `mixinPriority` is the default for its mixins, and it
            # overrides the global one.
            default_priority = config.get("mixinPriority", DEFAULT_MIXIN_PRIORITY)
            if not isinstance(default_priority, int):
                default_priority = DEFAULT_MIXIN_PRIORITY
            priority = annotation.get("priority", default_priority)
            if not isinstance(priority, int):
                priority = default_priority
            raw = annotation.get("targets") or annotation.get("value")
            if isinstance(raw, list) and raw and isinstance(raw[0], tuple):
                raw = [v[1] for v in raw]
            elif isinstance(raw, tuple):
                raw = [raw[1]]
            resolved = []
            for value in raw or []:
                text = value
                if text.startswith("L") and text.endswith(";"):
                    text = text[1:-1]
                else:
                    text = text.replace(".", "/")
                resolved.append(text)
            targets[cls] = resolved
            priorities[cls] = priority
        for cls, target in sorted(targets.items()):
            cf = ClassFile(io.BytesIO(archive.read(cls.replace(".", "/") + ".class")))
            for method in cf.methods:
                if not method.code:
                    continue
                seen = collections.Counter()
                for insn in method.code.disassemble():
                    if insn.mnemonic != "invokestatic":
                        continue
                    try:
                        ref = cf.constants.get(insn.operands[0].value)
                        owner = ref.class_.name.value
                        entry = ref.name_and_type.name.value
                        desc = ref.name_and_type.descriptor.value
                    except Exception:
                        continue
                    if not owner.startswith("org/lwjgl/opengl/") and owner != GL_STATE_MANAGER.replace(".", "/"):
                        continue
                    if (owner == GL_STATE_MANAGER.replace(".", "/")
                            and passed_through_by_vulkanmod(entry)):
                        # Same rule as in the Veil-class group: VulkanMod already
                        # owns this GlStateManager entry point.
                        SKIPPED_PASSTHROUGH[0] += 1
                        continue
                    simple = (GL_STATE_MANAGER if owner == GL_STATE_MANAGER.replace(".", "/")
                              else owner.split("/")[-1])
                    if owner != GL_STATE_MANAGER.replace(".", "/") \
                            and gl_passthrough(simple, entry, desc):
                        SKIPPED_PASSTHROUGH[0] += 1
                        continue
                    key = (simple, entry, desc)
                    for vanilla in target:
                        sites[(vanilla, cls, method.name.value, method.descriptor.value)].append(
                            (simple, entry, desc, seen[key]))
                    seen[key] += 1
        return sites, priorities


def class_annotation(cf, descriptor):
    """The named values of one class-level annotation, or {} if absent."""
    import struct
    for attribute in cf.attributes:
        if attribute.name.value not in ("RuntimeInvisibleAnnotations", "RuntimeVisibleAnnotations"):
            continue
        data = attribute.info
        count = struct.unpack(">H", data[:2])[0]
        offset = 2
        for _ in range(count):
            type_index = struct.unpack(">H", data[offset:offset + 2])[0]
            offset += 2
            pairs = struct.unpack(">H", data[offset:offset + 2])[0]
            offset += 2
            values = {}
            for _ in range(pairs):
                name_index = struct.unpack(">H", data[offset:offset + 2])[0]
                offset += 2
                key = cf.constants.get(name_index).value
                value, offset = _annotation_value(cf, data, offset)
                values[key] = value
            if cf.constants.get(type_index).value == descriptor:
                return values
    return {}


def _annotation_value(cf, data, offset):
    import struct
    tag = chr(data[offset])
    offset += 1
    if tag in "BCDFIJSZs":
        index = struct.unpack(">H", data[offset:offset + 2])[0]
        return cf.constants.get(index).value, offset + 2
    if tag == "e":
        return ("enum",), offset + 4
    if tag == "c":
        index = struct.unpack(">H", data[offset:offset + 2])[0]
        return ("class", cf.constants.get(index).value), offset + 2
    if tag == "@":
        type_index = struct.unpack(">H", data[offset:offset + 2])[0]
        offset += 2
        pairs = struct.unpack(">H", data[offset:offset + 2])[0]
        offset += 2
        values = {}
        for _ in range(pairs):
            name_index = struct.unpack(">H", data[offset:offset + 2])[0]
            offset += 2
            key = cf.constants.get(name_index).value
            value, offset = _annotation_value(cf, data, offset)
            values[key] = value
        return ("annotation", cf.constants.get(type_index).value, values), offset
    if tag == "[":
        count = struct.unpack(">H", data[offset:offset + 2])[0]
        offset += 2
        items = []
        for _ in range(count):
            value, offset = _annotation_value(cf, data, offset)
            items.append(value)
        return items, offset
    raise SystemExit(f"::error::generator: unknown annotation element tag {tag!r}")


# --- where Veil's copied GL code actually ends up -------------------------
#
# Mixin renames every injector handler before merging it: a `@Inject` handler
# declared as `updateLocations` lands in the vanilla class as
# `handler$<hash>$veil$updateLocations`, and the GL calls Veil copied into the
# vanilla class live *in that handler*, not in the vanilla method. A guard whose
# selector names the original method therefore matches nothing at all - which is
# what happened to `ShaderInstance.updateLocations`. The guard existed, its three
# redirects were well formed, every gate was green, and 0.6.9 still died with
#   ShaderInstance.handler$znj000$veil$updateLocations -> GL20C.glGetProgramiv
# because the selector `updateLocations(...)V` describes the vanilla method while
# the crash frame is the renamed handler. `require = 0` hid the miss.
#
# Mixin's pattern selector fixes it: a selector wrapped in `/` is a regular
# expression matched against the full method name, so `/^handler\$.*updateLocations$/`
# matches `handler$znj000$veil$updateLocations` and no vanilla method. Which
# methods are handlers is read off the descriptor rather than the annotations:
# every injector handler has to take a CallbackInfo, and nothing else in a mixin
# does, so this stays correct across `@Inject`, `@Redirect`, `@ModifyVariable` and
# the rest without a second annotation parser here.
CALLBACK_DESC = "org/spongepowered/asm/mixin/injection/callback/"


# Sites whose guard must fail loudly when it stops matching.
#
# `ShaderInstance.updateLocations` is the call that killed 0.6.4 through 0.6.9
# inside `lwjgl_opengl.dll`, and the reason it kept killing them was that the
# guard never applied and never said so.
#
# Empty on purpose, and it took a launch to learn why. 0.7.0 set this to
# `require = 1` and the client aborted at bootstrap:
#   Critical injection failure: @Redirect on veil$veil$guard$0 could not find any
#   targets matching '/^handler\$.*updateLocations$/' in ShaderInstance
# A `require = 1` miss does not inform the user, it kills the launch - and for a
# guard whose whole purpose is to keep the client alive, that is the worse failure.
# The same diagnosis is available from `VbVeilGuardPlugin.postApply`, which runs
# after every pass and reports whether the guard's handlers landed. A miss stays a
# logged skip; the log names it, the client keeps starting.
LOUD_SITES = set()


def veil_method_selector(method: str, mdesc: str) -> str:
    """The `method` selector that reaches the GL code Veil put in `method`."""
    if CALLBACK_DESC in mdesc:
        # An injector handler: Mixin renames it, so it has to be found by pattern.
        # Both names are matched on purpose. Whether the handler is already
        # decorated when another mixin's injectors are prepared depends on the
        # pass, and 0.7.0 shipped a selector for the decorated form only - the
        # guard then reported `could not find any targets matching
        # '/^handler\$.*updateLocations$/'` and took the launch down with it.
        # `/^(handler\$.*)?updateLocations$/` matches either form, and the
        # injection point (the GL call and its ordinal) is what pins the site.
        return "/^(handler\\$.*)?" + method + "$/"
    # Everything else keeps the exact name and descriptor it always had.
    return method + mdesc


def mixin_class_name(internal: str) -> str:
    return "VbGuard_" + re.sub(r"[^A-Za-z0-9_]", "_", internal)


FILE_HEADER = """package veilbridge.guard;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guard layer over {internal} - generated by
 * veil-vulkan-prototype/tools/gen_lwjgl_guards.py, do not edit.
 *
 * <p>{count} direct LWJGL OpenGL call(s) from this class. A Vulkan window has no
 * OpenGL function table, so each one would otherwise execute a {{@code native}}
 * body that dereferences a null pointer and kills the JVM inside
 * {{@code lwjgl_opengl.dll}} with no Java stack - the failure mode of 0.4.1 to
 * 0.4.4. Each one is now routed to VulkanMod's GL emulation through
 * {{@code VeilGlSink}}, which resolves the entry point at runtime and degrades to
 * the neutral value only where VulkanMod has no counterpart.
 */
@Mixin(targets = "{target}", remap = false)
public {kind} {cls} {{
"""

SITE = """
    /** {gl} from {where} (occurrence {ordinal}). */
    @Redirect{abstract}(method = "{selector}", at = @At(value = "INVOKE",
            target = "L{target_owner};{name}{desc}", ordinal = {ordinal}),
            require = {require}, remap = false)
    private static {ret} {handler}({params}) {{
{body}
    }}
"""


# Entry points a pack mod calls that VulkanMod neither overwrites nor emulates,
# and the shim body that answers them. Without this table `dispatch_body` would
# send them to `VeilGlSink`, which finds nothing and returns a neutral value while
# the guard has already taken the call away from VulkanMod - the defect 0.6.3
# fixed for `GlStateManager`. Each entry below is deliberately chosen:
#   * glCullFace - passthrough; VulkanMod's `glEnable`/`glDisable` overwrites make
#     cull state a no-op, and vanilla reaches the same body.
#   * glGetBoolean - derived from VulkanMod's `glIsEnabled`, which it does
#     overwrite; the enable bits are the only thing callers ask for this way.
#   * glReadPixels - no read-back exists on a Vulkan surface; neutral rectangle.
PACK_FORWARD = {
    ("GL30", "glCullFace", "(I)V"): "glCullFacePassthrough",
    ("GL11", "glGetBoolean", "(I)Z"): "glGetBooleanDerived",
    ("GL11", "glReadPixels", "(IIIIII[I)V"): "glReadPixelsNeutral",
}


def crumb(where, owner, name):
    """Every handled call records itself, so a native crash names its culprit."""
    return f'        {SHIM_PKG}.VeilGlShim.crumb("{where} -> {owner.split("/")[-1]}.{name}");'


def dispatch_body(where, owner, name, d):
    """Every site goes to VulkanMod's emulation through VeilGlSink.

    Forwarding used to be decided here, at generation time, by a hand-written
    table of ~40 entries; the other 930 sites were a hint and a neutral return
    value, i.e. Veil lost every texture upload, every framebuffer blit and every
    shader call it made. That is not a bridge, it is a stub with a log line: the
    client still reached the resize and still died in lwjgl_opengl.dll, because
    the calls the stub skipped left objects VulkanMod expected to exist.

    The guard cannot call VulkanMod directly - its classes are not on the guard's
    compile path, and a miss there is a NoSuchMethodError at class load - so it
    calls VeilGlSink, which resolves the entry point reflectively against
    VulkanMod's GL classes and falls back to the neutral value when the shape has
    no counterpart.
    """
    if owner == GL_STATE_MANAGER and (name, d.desc) in VANILLA_FORWARD:
        # Hand-written, because the emulation for these is a semantic conversion
        # (an integer upload becomes an RGBA8 allocation), not a rename.
        shim = VANILLA_FORWARD[(name, d.desc)]
        call = f"{SHIM_PKG}.VeilGlShim.{shim}({d.args()})"
        if d.ret == "V":
            return crumb(where, owner, name) + "\n" + f"        {call};"
        return crumb(where, owner, name) + "\n" + f"        return {call};"

    simple = owner.split("/")[-1]
    if (simple, name, d.desc) in PACK_FORWARD:
        call = f"{SHIM_PKG}.VeilGlShim.{PACK_FORWARD[(simple, name, d.desc)]}({d.args()})"
        if d.ret == "V":
            return crumb(where, owner, name) + "\n" + f"        {call};"
        return crumb(where, owner, name) + "\n" + f"        return {call};"
    handled = hand_written_body(where, simple, name, d)
    if handled is not None:
        return handled
    # Box every argument explicitly: the sink picks an overload by runtime type,
    # and an unboxed int would arrive as Integer only by accident of autoboxing.
    boxed = ", ".join(box(f"arg{i}", p) for i, p in enumerate(d.params))
    call = (f'{SHIM_PKG}.VeilGlSink.call("{simple}", "{name}"'
            f'{", " if boxed else ""}{boxed})')
    if d.ret == "V":
        body = crumb(where, owner, name) + "\n" + f"        {call};"
    elif d.ret in DEFAULTS:
        body = (crumb(where, owner, name) + "\n"
                + f"        Object r = {call};\n"
                + f"        return r instanceof Number ? ((Number) r).{number_getter(d.ret)}"
                + f" : {d.default()};")
    else:
        body = (crumb(where, owner, name) + "\n"
                + f"        Object r = {call};\n"
                + f"        return r == null ? null : ({d.return_source()}) r;")
    return body


# ---------------------------------------------------------------------------
# Hand-written shims for families VulkanMod has no emulation for at all.
#
# Veil and Sable both drive vertex arrays and direct-state-access buffers
# straight through GL30C/GL43C/GL45C/ARBDirectStateAccess. VulkanMod ships mixins
# for GL11/GL14/GL15/GL30 only, and its VAO entry points are a `return null` and a
# `return 0`, so those calls really do reach the null GL table. Resolving them at
# runtime is pointless; each one gets a documented body here instead.
# Key: (LWJGL simple owner, entry name). Value: (shim method, list of kept arg
# indices or None for "all", extra leading string argument or None).
HAND_WRITTEN = {}


def _hw(owner, name, desc, shim, keep=None):
    """Register one hand-written site. `keep` selects the handler arguments that
    are passed on; the default passes all of them."""
    HAND_WRITTEN[(owner, name, desc)] = (shim, keep)


# program and uniform introspection (GL20C)
#
# VulkanMod has no GL program objects - it compiles shaders into pipelines - so
# `VeilGlSink` finds nothing for these and returns the neutral value only after a
# failed reflective lookup. The guard therefore names the shim entry point
# directly: the answer is a decision ("no active uniforms, link reported OK"), not
# a resolution failure, and the log says so once per entry point. This is the
# family that killed 0.6.4-0.6.9 inside lwjgl_opengl.dll.
_hw("GL20C", "glGetProgrami", "(II)I", "glGetProgrami")
_hw("GL20C", "glGetActiveUniform", "(IIILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Ljava/lang/String;",
    "glGetActiveUniform")

# vertex arrays (GL30C / GL43C / ARBDirectStateAccess)
_hw("GL30C", "glGenVertexArrays", "()I", "glGenVertexArray")
_hw("GL43C", "glGenVertexArrays", "()I", "glGenVertexArray")
_hw("GL30C", "glGenVertexArrays", "(Ljava/nio/IntBuffer;)V", "glGenVertexArrays", keep=[0])
_hw("GL43C", "glGenVertexArrays", "(Ljava/nio/IntBuffer;)V", "glGenVertexArrays", keep=[0])
_hw("ARBDirectStateAccess", "glCreateVertexArrays", "()I", "glGenVertexArray")
_hw("ARBDirectStateAccess", "glCreateVertexArrays", "(Ljava/nio/IntBuffer;)V",
    "glGenVertexArrays", keep=[0])
_hw("GL30C", "glBindVertexArray", "(I)V", "glBindVertexArray")
_hw("GL43C", "glBindVertexArray", "(I)V", "glBindVertexArray")
_hw("ARBDirectStateAccess", "glBindVertexArray", "(I)V", "glBindVertexArray")
_hw("GL30C", "glDeleteVertexArrays", "(I)V", "glDeleteVertexArrays")
_hw("GL43C", "glDeleteVertexArrays", "(I)V", "glDeleteVertexArrays")
_hw("GL30C", "glDeleteVertexArrays", "(Ljava/nio/IntBuffer;)V", "glDeleteVertexArrays", keep=[0])
_hw("GL43C", "glDeleteVertexArrays", "(Ljava/nio/IntBuffer;)V", "glDeleteVertexArrays", keep=[0])
# vertex attributes, immediate mode
for _owner in ("GL11C", "GL20C", "GL33C"):
    _hw(_owner, "glVertexAttribPointer", "(IIIZIJ)V", "glVertexAttribPointer")
    _hw(_owner, "glEnableVertexAttribArray", "(I)V", "glEnableVertexAttribArray")
    _hw(_owner, "glDisableVertexAttribArray", "(I)V", "glDisableVertexAttribArray")
# vertex attributes, direct state access
_hw("ARBDirectStateAccess", "glEnableVertexArrayAttrib", "(II)V", "glEnableVertexArrayAttrib")
_hw("ARBDirectStateAccess", "glDisableVertexArrayAttrib", "(II)V", "glDisableVertexArrayAttrib")
_hw("ARBDirectStateAccess", "glVertexArrayAttribFormat", "(IIIIZI)V", "glVertexArrayAttribFormat")
_hw("ARBDirectStateAccess", "glVertexArrayAttribIFormat", "(IIIII)V", "glVertexArrayAttribIFormat")
_hw("ARBDirectStateAccess", "glVertexArrayAttribLFormat", "(IIIII)V", "glVertexArrayAttribLFormat")
_hw("ARBDirectStateAccess", "glVertexArrayAttribBinding", "(III)V", "glVertexArrayAttribBinding")
_hw("ARBDirectStateAccess", "glVertexArrayVertexBuffer", "(IIIJI)V", "glVertexArrayVertexBuffer")
_hw("ARBDirectStateAccess", "glVertexArrayBindingDivisor", "(III)V", "glVertexArrayBindingDivisor")
_hw("ARBDirectStateAccess", "glVertexArrayElementBuffer", "(II)V", "glVertexArrayElementBuffer")
# buffers, direct state access (Sable's DSAStagingBuffer)
_hw("GL45C", "glNamedBufferStorage", "(IJI)V", "glNamedBufferStorage")
_hw("GL45C", "glCopyNamedBufferSubData", "(IIJJJ)V", "glCopyNamedBufferSubData")
_hw("GL45C", "glFlushMappedNamedBufferRange", "(IJJ)V", "glFlushMappedNamedBufferRange")
_hw("GL45C", "glUnmapNamedBuffer", "(I)Z", "glUnmapNamedBuffer")
_hw("GL45C", "glFenceSync", "(II)J", "glFenceSync")
_hw("GL45C", "glDeleteSync", "(J)V", "glDeleteSync")
_hw("GL45C", "nglMapNamedBufferRange", "(IJJI)J", "glMapNamedBufferRange")
_hw("GL45C", "glGetSynci", "(JILjava/nio/IntBuffer;)I", "glGetSynci")
_hw("ARBCopyBuffer", "glCopyBufferSubData", "(IIJJJ)V", "glCopyBufferSubData")


def hand_written_body(where, owner, name, d):
    """Body for a family VulkanMod does not emulate, or None."""
    entry = HAND_WRITTEN.get((owner, name, d.desc))
    if entry is None:
        return None
    shim, keep = entry
    args = d.args_list()
    if keep is not None:
        args = [args[i] for i in keep if i < len(args)]
    call = f"{SHIM_PKG}.VeilGlShim.{shim}(" + ", ".join(args) + ")"
    head = crumb(where, owner, name)
    if d.ret == "V":
        return head + "\n" + f"        {call};"
    if d.ret in DEFAULTS:
        return (head + "\n"
                + f"        Object r = {call};\n"
                + f"        return r instanceof Number ? ((Number) r).{number_getter(d.ret)}"
                + f" : {d.default()};")
    return head + "\n" + f"        Object r = {call};\n        return r == null ? null : ({d.return_source()}) r;"


def box(arg, desc):
    """Boxing conversion for one handler parameter, in argument order."""
    if desc in PRIMS and desc != "V":
        return f"{arg}"
    return arg


NUMBER_GETTERS = {"I": "intValue()", "J": "longValue()", "F": "floatValue()",
                  "D": "doubleValue()", "Z": "intValue() != 0",
                  "B": "byteValue()", "S": "shortValue()", "C": "(char) intValue()"}


def number_getter(ret):
    """Z is a boolean in the handler, so it cannot use a numeric getter directly."""
    return NUMBER_GETTERS[ret]


def site_body(owner, name, desc, where):
    return dispatch_body(where, owner, name, Desc(desc))


def generate(out_dir: str):
    sites = collect_sites()
    if not sites:
        raise SystemExit("::error::generator: no Veil GL call sites found")

    by_class = collections.defaultdict(dict)
    for (cls, method, mdesc), calls in sites.items():
        by_class[cls][(method, mdesc)] = calls

    if os.path.isdir(out_dir):
        shutil.rmtree(out_dir)
    os.makedirs(out_dir)

    total_sites = total_forwarded = 0
    names = []
    for internal in sorted(by_class):
        methods = by_class[internal]
        target = internal.replace("/", ".")
        short = internal.split("/")[-1]
        simple = short.split("$")[0]
        body, forwards, forwarded_names = [], 0, set()
        index = 0
        for (method, mdesc) in sorted(methods):
            for owner, name, desc, ordinal in sorted(
                    methods[(method, mdesc)], key=lambda c: (c[1], c[2], c[3])):
                d = Desc(desc)
                # Every site is routed now, so there is nothing to decide here;
                # the table stays as documentation of the shapes that once had a
                # hand-written shim and keeps `guard_gl_call_sites.py` honest.
                forwards += 1
                forwarded_names.add(f"{name}{desc}")
                body.append(SITE.format(
                    gl=f"{owner.split('/')[-1]}.{name}{desc}",
                    where=f"{simple}.{method}",
                    ordinal=ordinal,
                    selector=escape(method + mdesc), require="0",
                    method=escape(method + mdesc),
                    owner=owner, name=name, desc=escape(desc),
                    target_owner=("com/mojang/blaze3d/platform/GlStateManager"
                                  if owner == GL_STATE_MANAGER else "org/lwjgl/opengl/" + owner),
                    ret=d.return_source(), handler=f"veil$gl$guard${index}",
                    abstract="",
                    params=d.param_source(),
                    body=site_body(owner, name, desc, f"{simple}.{method}"),
                ))
                index += 1
        total_sites += index
        total_forwarded += forwards
        cls = mixin_class_name(internal)
        kind = "interface" if is_interface(internal) else "abstract class"
        names.append(cls)
        text = FILE_HEADER.format(
            internal=internal, count=index, forwards=forwards,
            forwarded=", ".join(sorted(forwarded_names)) or "none",
            target=escape(target), cls=cls, kind=kind,
        ) + "".join(body) + "}\n"
        with open(os.path.join(out_dir, cls + ".java"), "w", encoding="utf-8") as fh:
            fh.write(text)
    return names, total_sites, total_forwarded


def generate_veil_mixin_guards(out_dir: str, sable: bool = False):
    """One guard mixin per (vanilla target, Veil mixin) pair.

    The generated class targets the vanilla class and remembers which Veil mixin
    its handlers came from. `VbVeilGuardPlugin` compares that against the class
    being transformed: the mixins land on the same target at different
    priorities, so a `@Redirect` may only be injected for the Veil mixin that was
    just merged - see `veilbridge.veil_guard_prio`.
    """
    sites, veil_priorities = collect_veil_mixin_sites(sable=sable)
    if not sites:
        raise SystemExit("::error::generator: no GL call sites found inside Veil's own mixins")

    grouped = collections.defaultdict(dict)
    for (vanilla, veil_mixin, method, mdesc), calls in sites.items():
        grouped[(vanilla, veil_mixin)][(method, mdesc)] = calls

    if os.path.isdir(out_dir):
        shutil.rmtree(out_dir)
    os.makedirs(out_dir)

    # A guard may only be injected into a method that is already merged, and
    # Mixin allows that only when the guard's priority is strictly greater than
    # the priority of the mixin that merged it. One guard has to sort after
    # *every* Veil mixin on its target, so the priority is computed per target.
    guard_priority = {}
    for (vanilla, veil_mixin) in grouped:
        guard_priority[vanilla] = max(
            guard_priority.get(vanilla, DEFAULT_MIXIN_PRIORITY),
            veil_priorities.get(veil_mixin, DEFAULT_MIXIN_PRIORITY))
    guard_priority = {k: v + 1 for k, v in guard_priority.items()}

    total = forwarded = 0
    names = []
    priorities = {}
    for (vanilla, veil_mixin) in sorted(grouped):
        methods = grouped[(vanilla, veil_mixin)]
        short = veil_mixin.split(".")[-1]
        cls = mixin_class_name(veil_mixin)
        names.append(cls)
        body = []
        index = 0
        # A guard that matches nothing is silent by design (`require = 0`), which
        # is how 0.6.9 shipped a `ShaderInstance` guard that could never fire: the
        # selector named the vanilla method, Mixin had renamed the handler, and
        # nothing anywhere said so. The one method the crash named is therefore
        # promoted to `require = 1` - if it stops matching, the launch says so
        # instead of dying in `lwjgl_opengl.dll`. Everything else stays at 0, so a
        # target shape that moves is still a logged skip rather than a hard stop.
        for (method, mdesc) in sorted(methods):
            loud = (veil_mixin, method) in LOUD_SITES
            for owner, name, desc, ordinal in sorted(
                    methods[(method, mdesc)], key=lambda c: (c[1], c[2], c[3])):
                d = Desc(desc)
                shim = (VANILLA_FORWARD.get((name, desc)) if owner == GL_STATE_MANAGER
                        else FORWARD.get((name, desc)))
                if shim:
                    forwarded += 1
                body.append(SITE.format(
                    gl=f"{owner}.{name}{desc}",
                    where=f"{short}.{method}",
                    ordinal=ordinal,
                    selector=escape(veil_method_selector(method, mdesc)),
                    method=escape(method + mdesc),
                    owner=owner, name=name, desc=escape(desc),
                    target_owner=("com/mojang/blaze3d/platform/GlStateManager"
                                  if owner == GL_STATE_MANAGER else "org/lwjgl/opengl/" + owner),
                    ret=d.return_source(), handler=f"veil$veil$guard${index}",
                    require=("1" if loud else "0"),
                    abstract="",
                    params=d.param_source(),
                    body=site_body(owner, name, desc, f"{short}.{method}"),
                ))
                index += 1
        total += index
        header = FILE_HEADER.format(
            internal=veil_mixin, count=index, forwards=forwarded,
            forwarded=", ".join(sorted({f"{c[1]}{c[2]}" for v in methods.values() for c in v})) or "none",
            target=escape(vanilla.replace("/", ".")),
            cls=cls, kind="interface" if is_interface(veil_mixin) else "abstract class",
        )
        header = header.replace(
            "package veilbridge.guard;",
            f"package {SABLE_MIXIN_PACKAGE if sable else VEIL_MIXIN_PACKAGE};")
        # Mixin refuses a non-private static field in a mixin, and the guard no
        # longer needs a site table of its own now that Mixin applies it: the only
        # field left is the private owner constant used in diagnostics.
        # An interface cannot hold a private field, and Mixin refuses a
        # non-private one, so the owner marker only exists on class mixins.
        extra = ("" if is_interface(veil_mixin) else
                 f'@Unique\n'
                 f'    private static final String veil$veilMixin = "{veil_mixin}";\n')
        text = header + "    " + extra + "".join(body) + "}\n"
        # Mixin sorts the mixins on one target by priority, so running right after
        # the Veil mixin is a property of the annotation, not of load order.
        text = text.replace(
            f'@Mixin(targets = "{escape(vanilla.replace("/", "."))}", remap = false)',
            f'@Mixin(targets = "{escape(vanilla.replace("/", "."))}", '
            f'priority = {guard_priority[vanilla]}, remap = false)')
        text = text.replace(
            "import org.spongepowered.asm.mixin.Mixin;",
            "import org.spongepowered.asm.mixin.Mixin;\nimport org.spongepowered.asm.mixin.Unique;")
        with open(os.path.join(out_dir, cls + ".java"), "w", encoding="utf-8") as handle:
            handle.write(text)
        priorities[cls] = veil_mixin

    return names, total, forwarded, priorities


_INTERFACES = {}


def is_interface(internal: str) -> bool:
    """Mixin needs an interface body when the target is an interface.

    Exactly one of Veil's 113 GL-calling classes is one
    (`...shader.program.ShaderProgram`, whose GL calls sit in default methods),
    and Mixin rejects a class mixin on an interface target.
    """
    if internal in _INTERFACES:
        return _INTERFACES[internal]
    entry = internal.replace(".", "/") + ".class"
    with zipfile.ZipFile(VEIL_WRAPPER) as wrapper:
        nested = zipfile.ZipFile(io.BytesIO(wrapper.read(VEIL_NESTED)))
        archive = nested if entry in nested.namelist() else wrapper
        cf = ClassFile(io.BytesIO(archive.read(entry)))
        flags = cf.access_flags.to_dict()
    _INTERFACES[internal] = bool(flags.get("acc_interface"))
    return _INTERFACES[internal]


def escape(text: str) -> str:
    """Descriptors appear inside annotation strings; keep them verbatim."""
    return text.replace("\\", "\\\\").replace('"', '\\"')


def write_mixin_config(names, path=GUARD_CONFIG):
    """Write the guard mixins into their own config, in their own package.

    Mixin resolves every entry in a config relative to that config's `package`,
    and a dotted entry is *not* absolute - 0.5.0 shipped `guard.VbGuard_...`
    under `package: veilbridge.veil` and Mixin looked for
    `veilbridge.veil.guard.VbGuard_...`. The classes were in
    `veilbridge.guard`, which is not in the `veilbridge.veil` tree, so the whole
    launch aborted before Minecraft loaded. A separate config with its own
    matching package removes the possibility entirely.
    """
    import json
    config = json.loads(CONFIG_TEMPLATE)
    config["package"] = GUARD_PACKAGE
    config["client"] = sorted(names)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(config, handle, indent=4)
        handle.write("\n")
    return path


CONFIG_TEMPLATE = """{
    "required": true,
    "minVersion": "0.8",
    "package": "veilbridge.guard",
    "compatibilityLevel": "JAVA_21",
    "injectors": {
        "defaultRequire": 0
    },
    "client": []
}"""


def mixin_config_check(names, path=GUARD_CONFIG, package=GUARD_PACKAGE, plugin=None) -> None:
    import json
    with open(path, encoding="utf-8") as handle:
        config = json.load(handle)
    problems = []
    if config.get("package") != package:
        problems.append(f"package is {config.get('package')!r}, expected {package!r}")
    if plugin is not None and config.get("plugin") != plugin:
        problems.append(f"plugin is {config.get('plugin')!r}, expected {plugin!r}")
    # The main guard config lists its mixins under "client"; the guards over
    # Veil's own mixins are declared as common ("mixins") because they only exist
    # where Minecraft's class loader resolves the target.
    listed = config.get("mixins")
    if listed is None:
        listed = config.get("client", [])
    if sorted(listed) != sorted(names):
        missing = set(names) - set(listed)
        extra = set(listed) - set(names)
        problems.append(f"{len(missing)} guard mixin(s) missing, {len(extra)} stale")
    if problems:
        for problem in problems:
            print(f"::error::GUARD {path}: {problem}")
        print("::error::GUARD run tools/gen_lwjgl_guards.py and commit the result")
        sys.exit(1)
    print(f"guard ok: {len(names)} guard mixins are registered in {path} "
          f"under package {package}")


def diff_tree(committed_dir, generated_dir, label):
    """Byte-for-byte diff of a committed generated tree against a fresh one."""
    problems = []
    committed = sorted(f for f in os.listdir(committed_dir) if f.endswith(".java")
                       ) if os.path.isdir(committed_dir) else []
    generated = sorted(f for f in os.listdir(generated_dir) if f.endswith(".java"))
    if committed != generated:
        problems.append(f"{label}: file set differs: {len(committed)} committed, "
                        f"{len(generated)} generated")
    for name in set(committed) & set(generated):
        with open(os.path.join(committed_dir, name), encoding="utf-8") as a, \
                open(os.path.join(generated_dir, name), encoding="utf-8") as b:
            if a.read() != b.read():
                problems.append(f"{label}: {name} is stale")
    return problems


def write_sable_mixin_config(names, path=SABLE_MIXIN_CONFIG):
    """Same shape as the Veil-mixin config, in Sable's package tree."""
    import json
    config = json.loads(CONFIG_TEMPLATE)
    config["package"] = SABLE_MIXIN_PACKAGE
    # Sable is an optional companion mod: its absence must not abort a launch.
    config["required"] = False
    config.pop("client", None)
    config["mixins"] = sorted(names)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(config, handle, indent=4)
        handle.write("\n")
    return path


def write_pack_mixin_config(names, path=PACK_MIXIN_CONFIG):
    """Own config and own package: `veilbridge.guard` cannot reach these targets.

    Not `required`, and no `refmap`: these guards sit on classes of mods that may
    not be installed (Aeronautics and VSS are both optional), where Mixin simply
    finds no target.
    """
    import json
    config = json.loads(CONFIG_TEMPLATE)
    config["package"] = PACK_MIXIN_PACKAGE
    config["required"] = False
    config.pop("client", None)
    config["mixins"] = sorted(names)
    config.pop("refmap", None)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(config, handle, indent=4)
        handle.write("\n")
    return path


def write_veil_mixin_config(names, path=VEIL_MIXIN_CONFIG):
    """Its own config, because these mixins live in Veil's package tree.

    They have to sit in `foundry.veil.guard` to be able to extend/see Veil's own
    mixin state, and Mixin resolves entries relative to `package`, which 0.5.0
    already proved the hard way.
    """
    import json
    config = json.loads(CONFIG_TEMPLATE)
    config["package"] = VEIL_MIXIN_PACKAGE
    config["plugin"] = MIXIN_PLUGIN
    # Not "client": this config is only really loaded when Minecraft's class
    # loader resolves the target. Declaring it as a common config means it also
    # exists on a dedicated server, where Veil's client mixins are absent and every
    # guard simply finds nothing to protect.
    config.pop("client", None)
    config["mixins"] = sorted(names)
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(config, handle, indent=4)
        handle.write("\n")
    return path


def main():
    check = "--check" in sys.argv
    if "--check-mixin-list" in sys.argv:
        names, _total, _forwarded = generate(tempfile.mkdtemp())
        mixin_config_check(names)
        veil_names, _t, _f, _p = generate_veil_mixin_guards(tempfile.mkdtemp())
        mixin_config_check(veil_names, VEIL_MIXIN_CONFIG, VEIL_MIXIN_PACKAGE,
                           plugin=MIXIN_PLUGIN)
        sable_names, _t, _f, _p = generate_veil_mixin_guards(tempfile.mkdtemp(), sable=True)
        mixin_config_check(sable_names, SABLE_MIXIN_CONFIG, SABLE_MIXIN_PACKAGE)
        pack_names, _t = generate_pack_guards(tempfile.mkdtemp())
        mixin_config_check(pack_names, PACK_MIXIN_CONFIG, PACK_MIXIN_PACKAGE)
        return
    if not os.path.exists(VEIL_WRAPPER):
        raise SystemExit(f"::error::generator: missing {VEIL_WRAPPER}")
    tmp = tempfile.mkdtemp()
    names, total, forwarded = generate(tmp)
    print(f"generated {len(names)} guard mixins, {total} call sites, "
          f"{forwarded} forwarded, {total - forwarded} degraded")

    tmp_veil = tempfile.mkdtemp()
    veil_names, veil_total, veil_forwarded, prioritised = generate_veil_mixin_guards(tmp_veil)
    print(f"generated {len(veil_names)} guards over Veil's own mixins, {veil_total} call sites, "
          f"{veil_forwarded} forwarded, {veil_total - veil_forwarded} degraded")

    tmp_sable = tempfile.mkdtemp()
    sable_names, sable_total, sable_forwarded, _p = generate_veil_mixin_guards(tmp_sable, sable=True)
    print(f"generated {len(sable_names)} guards over Sable's own mixins, {sable_total} call sites, "
          f"{sable_forwarded} forwarded, {sable_total - sable_forwarded} degraded")

    tmp_pack = tempfile.mkdtemp()
    pack_names, pack_total = generate_pack_guards(tmp_pack)
    print(f"generated {len(pack_names)} guards over other mods in the pack, "
          f"{pack_total} call sites with no VulkanMod emulation")

    if check:
        problems = diff_tree(OUT_DIR, tmp, "guard")
        problems += diff_tree(VEIL_MIXIN_DIR, tmp_veil, "veil-guard")
        problems += diff_tree(SABLE_MIXIN_DIR, tmp_sable, "sable-guard")
        problems += diff_tree(PACK_MIXIN_DIR, tmp_pack, "pack-guard")
        if problems:
            for problem in problems:
                print(f"::error::GUARD {problem}")
            print("::error::GUARD run tools/gen_lwjgl_guards.py and commit the result")
            sys.exit(1)
        print(f"guard ok: {len(os.listdir(tmp))} generated guard mixins match the Veil jar")
        print(f"guard ok: {len(os.listdir(tmp_veil))} guards over Veil's own mixins match the Veil jar")
        print(f"guard ok: {len(os.listdir(tmp_sable))} guards over Sable's own mixins match the Veil jar")
        print(f"guard ok: {len(os.listdir(tmp_pack))} guards over the rest of the pack match the pack jars")

    if os.path.isdir(OUT_DIR):
        shutil.rmtree(OUT_DIR)
    shutil.copytree(tmp, OUT_DIR)
    write_mixin_config(names)
    print(f"wrote {GUARD_CONFIG} with {len(names)} entries")
    print(f"wrote {OUT_DIR}")

    if os.path.isdir(VEIL_MIXIN_DIR):
        shutil.rmtree(VEIL_MIXIN_DIR)
    shutil.copytree(tmp_veil, VEIL_MIXIN_DIR)
    write_veil_mixin_config(veil_names)
    print(f"wrote {VEIL_MIXIN_CONFIG} with {len(veil_names)} entries")
    print(f"wrote {VEIL_MIXIN_DIR}")

    if os.path.isdir(SABLE_MIXIN_DIR):
        shutil.rmtree(SABLE_MIXIN_DIR)
    shutil.copytree(tmp_sable, SABLE_MIXIN_DIR)
    write_sable_mixin_config(sable_names)
    print(f"wrote {SABLE_MIXIN_CONFIG} with {len(sable_names)} entries")
    print(f"wrote {SABLE_MIXIN_DIR}")

    if os.path.isdir(PACK_MIXIN_DIR):
        shutil.rmtree(PACK_MIXIN_DIR)
    shutil.copytree(tmp_pack, PACK_MIXIN_DIR)
    write_pack_mixin_config(pack_names)
    print(f"wrote {PACK_MIXIN_CONFIG} with {len(pack_names)} entries")
    print(f"wrote {PACK_MIXIN_DIR}")


if __name__ == "__main__":
    main()
