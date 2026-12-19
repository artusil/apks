#!/usr/bin/env python3
"""Fail the build when an @Overwrite does not match the method it replaces.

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

For targets that are LWJGL classes the check goes further: with --lwjgl-jar
pointing at the real lwjgl-opengl classes jar, every @Overwrite descriptor is
verified against the target class file - name, JVM descriptor and static-ness.
A typo in a hand-written or generated signature then fails the build instead
of aborting the user's launch. Veil-targeted overwrites cannot be checked the
same way (the build has no Veil on its classpath), so their expected values
are recorded below, read from the Veil sources at tag
mc1.21.1-4.3.2-neoforge:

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

An @Overwrite on a class that is missing from this table fails the build, so
adding one forces a deliberate check against the target's bytecode.

Usage: guard_overwrites.py <glob of compiled mixin classes> [--lwjgl-jar JAR]
"""

import glob
import re
import subprocess
import sys

# mixin class simple name -> (target class or None, {method name: is_static})
TARGET_MODIFIERS = {
    "VbVeilRenderSystemInit": (None, {"maxCombinedTextureUnits": True}),
    "VbVeilDebug": (None, {"get": True}),
    "VbVeilRenderSystemCapabilities": (None, {"getAsBoolean": False}),
    # RenderStyle.init() is a plain public instance method (RenderStyle.java:58).
    "VbRenderStyleInit": (None, {"init": False, "free": False}),
    # LWJGL's GL15/GL30 buffer entry points are plain public static methods
    # (modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL15.java:464,
    # GL30.java:2123 at tag 3.3.3), and these overwrites replace them wholesale.
    "VbGlBufferBindingTargets": ("org.lwjgl.opengl.GL30",
                                 {"glBindBufferBase": True, "glBindBufferRange": True}),
    "VbGl15BufferSubData": ("org.lwjgl.opengl.GL15", {"glBufferSubData": True}),
    # GL.getCapabilities() is public static (GL.java:225 at tag 3.3.3); the
    # overwrite rethrows the same IllegalStateException after logging the
    # caller, so the modifier check pins the same shape as the target.
    "VbGlNoCapsProbe": ("org.lwjgl.opengl.GL", {"getCapabilities": True}),
    # The GL20 shader/program surface: 111 overloads - the 82 gl forms, the
    # 4 glGetActiveAttrib forms and the 25 raw ngl twins (0.7.14) - every one
    # public static (GL20C.java at tag 3.3.3). Descriptors are verified
    # against the real jar.
    "VbGl20ProgramSurface": ("org.lwjgl.opengl.GL20C", {
        name: True for name in (
            "glCreateShader glDeleteShader glIsShader glShaderSource glCompileShader "
            "glCreateProgram glDeleteProgram glIsProgram glAttachShader glDetachShader "
            "glLinkProgram glUseProgram glValidateProgram "
            "glGetShaderiv glGetShaderi glGetProgramiv glGetProgrami "
            "glGetShaderInfoLog glGetProgramInfoLog glGetShaderSource glGetAttachedShaders "
            "glGetUniformLocation glGetAttribLocation glBindAttribLocation "
            "glGetActiveUniform glGetActiveAttrib glGetUniformfv glGetUniformf glGetUniformiv glGetUniformi "
            "glUniform1f glUniform2f glUniform3f glUniform4f "
            "glUniform1i glUniform2i glUniform3i glUniform4i "
            "glUniform1fv glUniform2fv glUniform3fv glUniform4fv "
            "glUniform1iv glUniform2iv glUniform3iv glUniform4iv "
            "glUniformMatrix2fv glUniformMatrix3fv glUniformMatrix4fv "
            "nglShaderSource nglGetShaderiv nglGetProgramiv "
            "nglGetShaderInfoLog nglGetProgramInfoLog nglGetShaderSource nglGetAttachedShaders "
            "nglGetUniformLocation nglGetAttribLocation nglBindAttribLocation "
            "nglGetActiveUniform nglGetActiveAttrib nglGetUniformfv nglGetUniformiv "
            "nglUniform1fv nglUniform2fv nglUniform3fv nglUniform4fv "
            "nglUniform1iv nglUniform2iv nglUniform3iv nglUniform4iv "
            "nglUniformMatrix2fv nglUniformMatrix3fv nglUniformMatrix4fv"
        ).split()
    }),
    # GL20C's attribute pointer surface (GL20C.java at tag 3.3.3): two public
    # static natives and five public static pointer overloads.
    "VbGlVertexAttribSurface": ("org.lwjgl.opengl.GL20C", {
        name: True for name in (
            "glEnableVertexAttribArray glDisableVertexAttribArray glVertexAttribPointer"
        ).split()
    }),
    # GL30C's vertex-array objects and integer attribute pointers
    # (GL30C.java at tag 3.3.3) - all public static, five names, twelve
    # overloads.
    "VbGlVertexArraySurface": ("org.lwjgl.opengl.GL30C", {
        name: True for name in (
            "glGenVertexArrays glDeleteVertexArrays glBindVertexArray glIsVertexArray "
            "glVertexAttribIPointer"
        ).split()
    }),
    # GL33C's instancing divisor is a public static native (GL33C.java:681 at
    # tag 3.3.3).
    "VbGlVertexAttribDivisor": ("org.lwjgl.opengl.GL33C", {"glVertexAttribDivisor": True}),
    # GL15C's upload surface (GL15C.java at tag 3.3.3): data/subdata x23,
    # map x3, unmap and isBuffer - all public static.
    "VbGl15BufferDataSurface": ("org.lwjgl.opengl.GL15C", {
        name: True for name in (
            "glBufferData glBufferSubData glMapBuffer glUnmapBuffer glIsBuffer"
        ).split()
    }),
    # GL15C's raw entry half (GL15C.java at tag 3.3.3): the native-direct bind
    # plus the eight ngl twins the gl overloads above funnel into. 0.7.14's
    # test died at nglDeleteBuffers(+0xdeed) during Stopping! - VulkanMod's
    # GL15M patches GL15, not GL15C, so the raw stubs stay reachable. Sealing
    # the natives seals the whole family on both classes.
    "VbGl15BufferRawSurface": ("org.lwjgl.opengl.GL15C", {
        name: True for name in (
            "glBindBuffer nglGenBuffers nglDeleteBuffers nglBufferData nglBufferSubData "
            "nglGetBufferSubData nglMapBuffer nglGetBufferParameteriv nglGetBufferPointerv"
        ).split()
    }),
    # GL30C's ranged buffer map (GL30C.java at tag 3.3.3) - public static.
    "VbGl30BufferMapRange": ("org.lwjgl.opengl.GL30C", {
        name: True for name in ("glMapBufferRange glFlushMappedBufferRange").split()
    }),
}

# javap prints each method as a header line, then descriptor/flags/annotations.
HEADER = re.compile(r"^  (?P<head>\S[^\n]*\([^\n]*\);)\s*$")
DESCRIPTOR = re.compile(r"^\s*descriptor: (\S+)\s*$", re.MULTILINE)


def overwrites(dump):
    """Yield (name, descriptor, is_static) for every @Overwrite method in a javap dump."""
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
        desc = DESCRIPTOR.search(block)
        yield name, (desc.group(1) if desc else None), is_static


def target_methods(jar, target):
    """{(name, descriptor): is_static} for every method of the target class."""
    try:
        dump = subprocess.run(
            ["javap", "-s", "-p", "-cp", jar, target],
            capture_output=True, text=True, check=True
        ).stdout
    except (OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"::error::GUARD javap failed for {target} in {jar}: {error}")
    out = {}
    head = None
    for line in dump.splitlines():
        match = HEADER.match(line)
        if match:
            head = match.group("head")
            continue
        desc = DESCRIPTOR.match(line)
        if desc and head:
            name = head.split("(")[0].split()[-1]
            out[(name, desc.group(1))] = "static" in head.split("(")[0]
            head = None
    return out


def main():
    argv = sys.argv[1:]
    jar = None
    if "--lwjgl-jar" in argv:
        at = argv.index("--lwjgl-jar")
        jar = argv[at + 1]
        argv = argv[:at] + argv[at + 2:]
    pattern = argv[0] if argv else "/tmp/veil-classes/veilbridge/veil/*.class"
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
        found = list(overwrites(dump))
        if not found:
            # Plain @Inject/@Redirect mixins have nothing to verify here.
            continue
        entry = TARGET_MODIFIERS.get(simple)
        if entry is None:
            bad.append(f"{simple}: no recorded target modifiers, check the bytecode and add it here")
            continue
        target, expected_names = entry
        jar_methods = target_methods(jar, target) if (jar and target) else None
        for name, desc, is_static in found:
            checked += 1
            expected = expected_names.get(name)
            if expected is None:
                bad.append(f"{simple}.{name}: no recorded target modifiers, check the bytecode and add it here")
            elif expected != is_static:
                want = "static" if expected else "instance"
                bad.append(f"{simple}.{name}: @Overwrite is {'static' if is_static else 'instance'}, target is {want}")
            if jar_methods is not None:
                key = (name, desc)
                if key not in jar_methods:
                    close = sorted(d for n, d in jar_methods if n == name)
                    bad.append(f"{simple}.{name}{desc}: no such method in {target}; "
                               f"target has {close if close else 'nothing of that name'}")
                elif jar_methods[key] != is_static:
                    bad.append(f"{simple}.{name}{desc}: static-ness differs from {target}")

    if bad:
        for message in bad:
            print(f"::error::GUARD {message}")
        sys.exit(1)
    print(f"guard ok: {checked} @Overwrite methods match their targets"
          + (f" (descriptors verified against {jar})" if jar else ""))


if __name__ == "__main__":
    main()
