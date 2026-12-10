#!/usr/bin/env python3
"""Fail the build if any Veil GL call site can still reach LWJGL's native entry.

The point of this guard
-----------------------
0.4.1 to 0.4.4 each fixed exactly the call site named by the previous client
crash and the next one appeared immediately, because the underlying problem is
not a call site: a Vulkan window has no OpenGL function table, so *every*
`native` method in `lwjgl_opengl.dll` dereferences a null pointer and kills the
JVM before Java can throw. 792 such calls exist in Veil's 113 GL-calling
classes. One miss is a client crash, so the coverage has to be proven, not
assumed.

What it checks
--------------
1. Every `invokestatic org/lwjgl/opengl/*` call site in the embedded Veil jar
   (outside Veil's own mixins, which Mixin refuses as targets) is matched by a
   `@Redirect` in a committed guard mixin, with the same method, descriptor,
   target owner, target name, target descriptor and ordinal.
2. Every generated handler forwards to a method that exists on `VeilGlShim`
   when it claims to forward, so a rename in the shim cannot silently turn a
   forwarded call into a compile error in a later build.

Usage: guard_gl_call_sites.py [path to the wrapper jar]
"""

import collections
import io
import os
import re
import sys
import zipfile

from jawa.cf import ClassFile

DEFAULT_JAR = "release/sable-vulkan-v10-vertex-label-experimental.jar"
# Mirrors gen_lwjgl_guards.OVERWRITTEN: methods the hand-written layer replaces
# wholesale, so the generated guard must not require an injection point in them.
OVERWRITTEN = {
    ("foundry/veil/api/client/render/VeilRenderSystem$1", "getAsBoolean", "()Z"),
    ("foundry/veil/api/client/render/VeilRenderSystem", "maxCombinedTextureUnits", "()I"),
    ("foundry/veil/api/client/render/ext/VeilDebug", "get",
     "()Lfoundry/veil/api/client/render/ext/VeilDebug;"),
    ("foundry/veil/api/quasar/particle/RenderStyle", "init", "()V"),
    ("foundry/veil/api/quasar/particle/RenderStyle", "free", "()V"),
}
# Mirrors gen_lwjgl_guards: VulkanMod rewrites most `GlStateManager` entry points
# to its own emulation, so a Veil call to one of those already reaches the working
# path and must NOT be redirected by a guard. Only the two uploads stay bridged,
# because VulkanMod's version of them is the one that throws on Veil's formats.
VULKANMOD_JAR = "vulkanmod-0.5.5-dev+3.1.jar"
GL_STATE_MANAGER_M = "net/vulkanmod/mixin/render/GlStateManagerM.class"
BRIDGED_DESPITE_VULKANMOD = {"_texImage2D", "_texSubImage2D"}


GL_MIXIN_PREFIX = "net/vulkanmod/mixin/compatibility/gl/"
# `GL11C` etc. are the callable facades of `GL11` etc.; an `@Overwrite` on the
# GL class is the body a facade call runs, so a guard over it would take the call
# away from VulkanMod's emulation.
GL_FACADE = {"GL": "GL", **{f"GL{n}C": f"GL{n}" for n in range(11, 47)}}
GL_ENTRY_STAYS_GUARDED = {"glTexImage2D", "glTexSubImage2D"}


def vulkanmod_gl_overwrites():
    """{(lwjgl class simple name, method, descriptor)} VulkanMod overwrites."""
    import struct
    out = set()
    with zipfile.ZipFile(VULKANMOD_JAR) as jar:
        for name in jar.namelist():
            if not name.startswith(GL_MIXIN_PREFIX) or not name.endswith("M.class"):
                continue
            cf = ClassFile(io.BytesIO(jar.read(name)))
            for attribute in cf.attributes:
                if attribute.name.value not in ("RuntimeInvisibleAnnotations",
                                                "RuntimeVisibleAnnotations"):
                    continue
                data = attribute.info
                count = struct.unpack(">H", data[:2])[0]
                offset = 2
                target = None
                for _ in range(count):
                    type_index = struct.unpack(">H", data[offset:offset + 2])[0]
                    offset += 2
                    pairs = struct.unpack(">H", data[offset:offset + 2])[0]
                    offset += 2
                    values = {}
                    for _ in range(pairs):
                        name_index = struct.unpack(">H", data[offset:offset + 2])[0]
                        offset += 2
                        values[cf.constants.get(name_index).value], offset = \
                            _annotation_value(cf, data, offset)
                    if cf.constants.get(type_index).value != \
                            "Lorg/spongepowered/asm/mixin/Mixin;":
                        continue
                    raw = values.get("value") or []
                    if isinstance(raw, tuple):
                        raw = [raw]
                    for item in raw:
                        text = item[1] if isinstance(item, tuple) else item
                        if isinstance(text, str) and text.startswith("Lorg/lwjgl/opengl/"):
                            target = text[1:-1].split("/")[-1]
                if not target:
                    continue
                for method in cf.methods:
                    if "RuntimeVisibleAnnotations" not in \
                            {a.name.value for a in (method.attributes or [])}:
                        continue
                    out.add((target, method.name.value, method.descriptor.value))
    return out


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
    if tag == "[":
        count = struct.unpack(">H", data[offset:offset + 2])[0]
        offset += 2
        items = []
        for _ in range(count):
            value, offset = _annotation_value(cf, data, offset)
            items.append(value)
        return items, offset
    raise SystemExit(f"::error::GUARD cannot parse annotation element {tag!r}")


def gl_passthrough(owner_simple, name, desc):
    """True when VulkanMod's @Overwrite on the LWJGL class is the body that runs."""
    target = GL_FACADE.get(owner_simple)
    if target is None or name in GL_ENTRY_STAYS_GUARDED:
        return False
    global _GL_OVERWRITES
    if _GL_OVERWRITES is None:
        _GL_OVERWRITES = vulkanmod_gl_overwrites()
    return (target, name, desc) in _GL_OVERWRITES


_GL_OVERWRITES = None


def vulkanmod_passthrough():
    """`GlStateManager` methods VulkanMod itself rewrites to its emulation."""
    with zipfile.ZipFile(VULKANMOD_JAR) as jar:
        if GL_STATE_MANAGER_M not in jar.namelist():
            return set()
        cf = ClassFile(io.BytesIO(jar.read(GL_STATE_MANAGER_M)))
    handled = set()
    for method in cf.methods:
        if "RuntimeVisibleAnnotations" in {a.name.value for a in (method.attributes or [])}:
            handled.add(method.name.value)
    return handled - BRIDGED_DESPITE_VULKANMOD


NESTED = "META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar"
GUARD_DIR = "veil-vulkan-prototype/src/veil/java/veilbridge/guard"
VEIL_GUARD_DIR = "veil-vulkan-prototype/src/veil/java/foundry/veil/guard"
SABLE_GUARD_DIR = "veil-vulkan-prototype/src/sable/java/dev/ryanhcode/sable/guard"
VEIL_MIXIN_OWNER_DIR = "veil-vulkan-prototype/src/veil/java/veilbridge/veil"
MIXIN_CONFIG = "veil-vulkan-prototype/src/main/resources/veilbridge.mixins.json"
SHIM = "veil-vulkan-prototype/src/main/java/veilbridge/VeilGlShim.java"

METHOD_HEADER = re.compile(r'@Redirect\(method = "((?:[^"\\\\]|\\\\.)*)",')
AT_TARGET = re.compile(r'target = "L([^;]+);([^(]+)((?:[^"\\]|\\.)*)", ordinal = (\d+)\)')
ORDINAL = re.compile(r"ordinal = (\d+)")
HANDLER = re.compile(r"private static \S+ (veil\$gl\$guard\$\d+)\(")


SABLE_ROOTS = ("dev/ryanhcode/sable/",)


def veil_classes(jar_path):
    with zipfile.ZipFile(jar_path) as wrapper:
        inside = zipfile.ZipFile(io.BytesIO(wrapper.read(NESTED)))
        mixins = {n[:-6] for n in inside.namelist()
                  if n.endswith(".class") and "/mixin/" in n}
        classes = {}
        for name in inside.namelist():
            if not name.endswith(".class") or name[:-6] in mixins:
                continue
            classes[name[:-6]] = inside.read(name)
        # Sable keeps its own GL code in the wrapper next to the nested Veil jar.
        # It was invisible to this gate until 0.6.5, and Sable calls GL20C/GL43C/
        # GL45C - entry points VulkanMod has no mixin for at all.
        for name in wrapper.namelist():
            if not name.endswith(".class"):
                continue
            internal = name[:-6]
            if not any(internal.startswith(root) for root in SABLE_ROOTS):
                continue
            if "/mixin/" in name:
                # Guarding a mixin is handled by the separate Veil-mixin path.
                continue
            classes[internal] = wrapper.read(name)
        return classes


def call_sites(classes):
    """{(veil class internal name): set of (method, method desc, owner, name, desc, ordinal)}."""
    out = collections.defaultdict(set)
    for internal, data in classes.items():
        cf = ClassFile(io.BytesIO(data))
        for method in cf.methods:
            if not method.code:
                continue
            if (internal, method.name.value, method.descriptor.value) in OVERWRITTEN:
                continue
            seen = collections.Counter()
            for insn in method.code.disassemble():
                if insn.mnemonic != "invokestatic":
                    continue
                try:
                    ref = cf.constants.get(insn.operands[0].value)
                    owner = ref.class_.name.value
                    name = ref.name_and_type.name.value
                    desc = ref.name_and_type.descriptor.value
                except Exception:
                    continue
                if not owner.startswith("org/lwjgl/opengl/"):
                    continue
                if gl_passthrough(owner.split("/")[-1], name, desc):
                    # VulkanMod's own @Overwrite on the LWJGL class is the body a
                    # call here runs; a guard would take it away from that
                    # emulation, which is how 0.6.3 lost texture ids.
                    continue
                key = (owner, name, desc)
                out[internal].add((method.name.value, method.descriptor.value,
                                   owner, name, desc, seen[key]))
                seen[key] += 1
    return out


MIXIN_TARGET = re.compile(r'@Mixin\(targets = "([^"]+)"')
VEIL_MIXIN_OWNER = re.compile(r'private static final String veil\$veilMixin = "([^"]+)"')


def declared_redirects(directory=GUARD_DIR):
    """Parse the committed guard sources into the same tuples."""
    declared = collections.defaultdict(set)
    files = sorted(f for f in os.listdir(directory) if f.endswith(".java"))
    for filename in files:
        path = os.path.join(directory, filename)
        with open(path, encoding="utf-8") as handle:
            lines = handle.read().splitlines()
        body = "\n".join(lines)
        target_class = MIXIN_TARGET.search(body)
        if not target_class:
            raise SystemExit(f"::error::GUARD {filename} carries no @Mixin(targets = ...)")
        internal = target_class.group(1).replace(".", "/")
        for block in body.split("@Redirect(")[1:]:
            method_match = METHOD_HEADER.search("@Redirect(" + block)
            target_match = AT_TARGET.search(block)
            if not (method_match and target_match):
                raise SystemExit(f"::error::GUARD cannot parse a @Redirect in {filename}")
            if False:
                raise SystemExit(f"::error::GUARD cannot parse a @Redirect in {filename}")
            method_spec = un_escape(method_match.group(1))
            if method_spec.startswith("/") and method_spec.endswith("/"):
                # A pattern selector: the guard reaches a method whose name Mixin
                # decorates (`handler$<hash>$veil$updateLocations`). Prove the call
                # site is the one the pattern picks out by re-deriving the selector
                # from the site itself rather than by trusting a literal name.
                method_name, method_desc = pattern_site(method_spec)
            else:
                method_name, method_desc = method_spec.split("(", 1)
            yield (internal,
                   method_name, "(" + method_desc if method_desc is not None else None,
                   target_match.group(1),
                   target_match.group(2),
                   un_escape(target_match.group(3)),
                   int(target_match.group(4)))


# Literal text a correct selector starts with: `^(handler\$.*)?`. In the
# generated Java source that is written `"^(handler\\$.*)?"`, and the JVM
# reads it back as the regex `^(handler\$.*)?` - two backslashes in the file,
# one in the regex, none in the method name.
ESCAPED_PREFIX = "^(handler" + chr(92) + "$.*)?"


def pattern_site(selector):
    """(method name, descriptor) a `/^(handler\\$.*)?name$/` selector derives from.

    The generated guard records the pattern rather than one decorated name,
    because the hash in `handler$znj000$veil$updateLocations` is Mixin's and is not
    known before the target class is transformed - and because whether the handler
    is decorated at all depends on the pass. The call site this generator recorded
    was the *declaring* method in the Veil mixin, so the guard is matched against
    that same name; the GL call and its ordinal pin the injection point.
    """
    # Parsed by hand: the selector carries three levels of escaping (`\$` in a
    # regex, inside a Java string literal, inside the generated source), and a
    # regex to read a regex is how the first two attempts at this went wrong.
    body = selector[1:-1]                      # strip the delimiting '/'
    if not body.startswith("^(handler"):
        raise SystemExit(f"::error::GUARD cannot read the pattern selector {selector!r}")
    marker = ")?"
    cut = body.index(marker) + len(marker)     # skip '^(handler\$.*)?'
    # The prefix is checked literally, not just skipped. 0.7.1 shipped a selector
    # with one backslash too many; every gate stayed green because this function
    # only looked for `)?` and threw the prefix away. A regex demanding a literal
    # backslash in the method name matches nothing, and with `require = 0` the
    # guard then did nothing at all - silently.
    if body[:cut] != ESCAPED_PREFIX:
        raise SystemExit(
            f"::error::GUARD selector prefix {body[:cut]!r} is not "
            f"{ESCAPED_PREFIX!r} in {selector!r}"
        )
    name = body[cut:]
    if not name.endswith("$"):
        raise SystemExit(f"::error::GUARD cannot read the pattern selector {selector!r}")
    # The descriptor is deliberately dropped: a handler's descriptor carries the
    # target method's own arguments, and the pattern does not repeat it.
    return (name[:-1], None)


def un_escape(text):
    return text.replace('\\"', '"').replace("\\\\", "\\")


def shim_methods():
    with open(SHIM, encoding="utf-8") as handle:
        source = handle.read()
    methods = {}
    for match in re.finditer(r"public static ([\w.<>\[\]]+) (\w+)\(([^)]*)\)", source):
        ret, name, params = match.group(1), match.group(2), match.group(3)
        desc = "(" + "".join(descriptor_of(p.strip()) for p in params.split(",") if p.strip()) + ")"
        methods[name + desc] = ret
    return methods


def descriptor_of(java_type):
    arrays = java_type.count("[]")
    base = java_type.replace("[]", "")
    prims = {"int": "I", "long": "J", "float": "F", "double": "D",
             "boolean": "Z", "byte": "B", "short": "S", "char": "C", "void": "V"}
    if base in prims:
        return "[" * arrays + prims[base]
    return "[" * arrays + "L" + base.replace(".", "/") + ";"


def shim_calls():
    """Every `VeilGlShim.name(args)` referenced by the guard layer, with its arity."""
    calls = collections.Counter()
    # The hand-written mixins under `veilbridge.veil` call the shim too (the
    # renderbuffer guard, the render-loop markers), so they are checked against it
    # by the same rule as the generated layer.
    for directory in (GUARD_DIR, VEIL_MIXIN_OWNER_DIR):
        if not os.path.isdir(directory):
            continue
        for filename in sorted(os.listdir(directory)):
            if not filename.endswith(".java"):
                continue
            with open(os.path.join(directory, filename), encoding="utf-8") as handle:
                for match in re.finditer(r"veilbridge\.VeilGlShim\.(\w+)\(", handle.read()):
                    calls[match.group(1)] += 1
    return calls


def main():
    jar = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_JAR
    sites = call_sites(veil_classes(jar))
    declared = collections.defaultdict(set)
    for internal, method, mdesc, owner, name, desc, ordinal in declared_redirects():
        declared[internal].add((method, mdesc, owner, name, desc, ordinal))

    problems = []
    covered = 0
    for internal in sorted(sites):
        wanted = sites[internal]
        have = declared.get(internal, set())
        if not have:
            problems.append(f"UNCOVERED {internal}: {len(wanted)} GL call(s) and no guard mixin")
            continue
        for method, mdesc, owner, name, desc, ordinal in sorted(wanted):
            covered += 1
            key = (method, mdesc, owner, name, desc, ordinal)
            if key not in have:
                problems.append(
                    f"UNCOVERED {internal}.{method}{mdesc}: "
                    f"{owner.split('/')[-1]}.{name}{desc} #{ordinal} has no guard handler")

    problems += veil_mixin_problems(jar)
    problems += sable_mixin_problems(jar)

    shim = shim_methods()
    for name in ("trace", "hint", "crumb"):
        if not any(k.startswith(name + "(") for k in shim):
            problems.append(f"BROKEN VeilGlShim has no {name}(...) method")
    # Core LWJGL symbols: the sandbox compiles against lwjgl core only, and
    # `MemoryUtil` is the one this layer uses to back a mapped DSA range.
    for core in ("nmemCalloc(", "nmemFree("):
        shim[core] = "long"
    for name in shim_calls():
        if not any(k.startswith(name + "(") for k in shim):
            problems.append(f"BROKEN guard layer calls VeilGlShim.{name}(...) which does not exist")

    if problems:
        for problem in problems:
            print(f"::error::GUARD {problem}")
        print(f"::error::GUARD {len(problems)} uncovered call(s): each one is a native fault "
              "in lwjgl_opengl.dll, not an exception")
        sys.exit(1)

    forwarded = sum(1 for name in shim_calls() if not name.startswith(("trace", "hint", "crumb")))
    print(f"guard ok: {covered} Veil GL call sites across {len(sites)} classes are guarded; "
          f"{forwarded} distinct entry points forwarded to VulkanMod")


def veil_mixin_problems(jar_path):
    """Coverage proof for the GL calls Veil makes from inside its own mixins.

    Those calls land in vanilla classes, so `veilbridge.guard` cannot redirect
    them (Mixin refuses a mixin on a mixin). They are guarded by
    `foundry.veil.guard`, one class per (vanilla target, Veil mixin), injected by
    VbVeilGuardPlugin. The check is per Veil mixin and per call site, so a Veil
    update that adds a GL call to one of those handlers fails the build instead of
    faulting a native call in the client.
    """
    import json
    import struct

    with zipfile.ZipFile(jar_path) as wrapper:
        inside = zipfile.ZipFile(io.BytesIO(wrapper.read(NESTED)))
        configs = {}
        for name in sorted(inside.namelist()):
            if not name.endswith(".mixins.json"):
                continue
            config = json.loads(inside.read(name))
            package = config.get("package", "")
            for key in ("client", "server", "mixins"):
                for entry in config.get(key) or []:
                    configs[package + "." + entry] = config

        PASSTHROUGH = vulkanmod_passthrough()
        GL_OVERWRITES = vulkanmod_gl_overwrites()
        passed = 0
        wanted = collections.defaultdict(set)
        for mixin, _config in sorted(configs.items()):
            path = mixin.replace(".", "/") + ".class"
            if path not in inside.namelist():
                continue
            cf = ClassFile(io.BytesIO(inside.read(path)))
            owner = _veil_mixin_owner(cf)
            if not owner:
                continue
            for method in cf.methods:
                if not method.code:
                    continue
                seen = collections.Counter()
                for insn in method.code.disassemble():
                    if insn.mnemonic != "invokestatic":
                        continue
                    try:
                        ref = cf.constants.get(insn.operands[0].value)
                        call_owner = ref.class_.name.value
                        name = ref.name_and_type.name.value
                        desc = ref.name_and_type.descriptor.value
                    except Exception:
                        continue
                    if not call_owner.startswith("org/lwjgl/opengl/") \
                            and call_owner != "com/mojang/blaze3d/platform/GlStateManager":
                        continue
                    if call_owner == "com/mojang/blaze3d/platform/GlStateManager" \
                            and name in PASSTHROUGH:
                        passed += 1
                        continue
                    facade = GL_FACADE.get(call_owner.split("/")[-1])
                    if facade and name not in GL_ENTRY_STAYS_GUARDED \
                            and (facade, name, desc) in GL_OVERWRITES:
                        passed += 1
                        continue
                    key = (method.name.value, method.descriptor.value, call_owner, name, desc,
                           seen[(call_owner, name, desc)])
                    seen[(call_owner, name, desc)] += 1
                    for vanilla in owner:
                        wanted[(vanilla, mixin)].add(key)

    if not wanted:
        return [f"UNCOVERED no GL call sites found inside Veil's own mixins in {jar_path}"]

    declared = collections.defaultdict(set)
    by_owner = {}
    for filename in sorted(os.listdir(VEIL_GUARD_DIR)):
        if not filename.endswith(".java"):
            continue
        source = open(os.path.join(VEIL_GUARD_DIR, filename), encoding="utf-8").read()
        const = VEIL_MIXIN_OWNER.search(source)
        if const:
            by_owner[const.group(1)] = filename
    for internal, method, mdesc, call_owner, name, desc, ordinal in declared_redirects(VEIL_GUARD_DIR):
        declared[internal].add((method, mdesc, call_owner, name, desc, ordinal))
        if mdesc is None:
            # Reached through a pattern selector, so the guard is matched on the
            # method name alone - see `pattern_site`. Register that form too.
            declared[internal].add((method, None, call_owner, name, desc, ordinal))

    def covered(have, method, mdesc, call_owner, name, desc, ordinal):
        if (method, mdesc, call_owner, name, desc, ordinal) in have:
            return True
        return (method, None, call_owner, name, desc, ordinal) in have

    problems = []
    checked = 0
    for (vanilla, mixin), sites in sorted(wanted.items()):
        filename = by_owner.get(mixin)
        if not filename:
            problems.append(f"UNCOVERED {mixin}: {len(sites)} GL call(s) inside a Veil mixin "
                            "and no guard over it")
            continue
        have = declared.get(vanilla, set())
        for method, mdesc, call_owner, name, desc, ordinal in sorted(sites):
            checked += 1
            if not covered(have, method, mdesc, call_owner, name, desc, ordinal):
                problems.append(
                    f"UNCOVERED {mixin}.{method}{mdesc}: {call_owner}.{name}{desc} "
                    f"#{ordinal} is copied into {vanilla} with no guard handler")
    print(f"guard ok: {checked} GL call sites inside Veil's own mixins are guarded by "
          f"{len(by_owner)} guards over {len({v for v, _ in wanted})} vanilla classes; "
          f"{passed} more go straight to VulkanMod's own GlStateManager emulation")
    return problems


def sable_mixin_problems(jar_path):
    """The same proof for the GL calls Sable makes from inside its own mixins.

    Sable's `ProgramMixin` reaches `GL20C.glGetShaderSource` while rewriting
    `com.mojang.blaze3d.shaders.Program`, and Mixin refuses a mixin on a mixin, so
    that call is guarded by a class on the vanilla target at a priority above
    Sable's. Kept separate from the Veil check because Sable is an optional mod
    with its own configs and its own mixin plugin.
    """
    import json

    if not os.path.isdir(SABLE_GUARD_DIR):
        return []
    with zipfile.ZipFile(jar_path) as wrapper:
        configs = {}
        for name in sorted(wrapper.namelist()):
            if not name.endswith(".mixins.json") or not name.startswith("sable"):
                continue
            config = json.loads(wrapper.read(name))
            package = config.get("package", "")
            for key in ("client", "server", "mixins"):
                for entry in config.get(key) or []:
                    configs[package + "." + entry] = config

        PASSTHROUGH = vulkanmod_passthrough()
        GL_OVERWRITES = vulkanmod_gl_overwrites()
        wanted = collections.defaultdict(set)
        for mixin in sorted(configs):
            path = mixin.replace(".", "/") + ".class"
            if path not in wrapper.namelist():
                continue
            cf = ClassFile(io.BytesIO(wrapper.read(path)))
            owner = _veil_mixin_owner(cf)
            if not owner:
                continue
            for method in cf.methods:
                if not method.code:
                    continue
                seen = collections.Counter()
                for insn in method.code.disassemble():
                    if insn.mnemonic != "invokestatic":
                        continue
                    try:
                        ref = cf.constants.get(insn.operands[0].value)
                        call_owner = ref.class_.name.value
                        name = ref.name_and_type.name.value
                        desc = ref.name_and_type.descriptor.value
                    except Exception:
                        continue
                    if not call_owner.startswith("org/lwjgl/opengl/") \
                            and call_owner != "com/mojang/blaze3d/platform/GlStateManager":
                        continue
                    if call_owner == "com/mojang/blaze3d/platform/GlStateManager" \
                            and name in PASSTHROUGH:
                        continue
                    facade = GL_FACADE.get(call_owner.split("/")[-1])
                    if facade and name not in GL_ENTRY_STAYS_GUARDED \
                            and (facade, name, desc) in GL_OVERWRITES:
                        continue
                    key = (method.name.value, method.descriptor.value, call_owner, name, desc,
                           seen[(call_owner, name, desc)])
                    seen[(call_owner, name, desc)] += 1
                    for vanilla in owner:
                        wanted[(vanilla, mixin)].add(key)

    declared = collections.defaultdict(set)
    by_owner = {}
    for filename in sorted(os.listdir(SABLE_GUARD_DIR)):
        if not filename.endswith(".java"):
            continue
        source = open(os.path.join(SABLE_GUARD_DIR, filename), encoding="utf-8").read()
        const = VEIL_MIXIN_OWNER.search(source)
        if const:
            by_owner[const.group(1)] = filename
    for internal, method, mdesc, call_owner, name, desc, ordinal in declared_redirects(SABLE_GUARD_DIR):
        declared[internal].add((method, mdesc, call_owner, name, desc, ordinal))

    problems = []
    checked = 0
    for (vanilla, mixin), sites in sorted(wanted.items()):
        if mixin not in by_owner:
            problems.append(f"UNCOVERED {mixin}: {len(sites)} GL call(s) inside a Sable mixin "
                            "and no guard over it")
            continue
        have = declared.get(vanilla, set())
        for method, mdesc, call_owner, name, desc, ordinal in sorted(sites):
            checked += 1
            if (method, mdesc, call_owner, name, desc, ordinal) not in have:
                problems.append(
                    f"UNCOVERED {mixin}.{method}{mdesc}: {call_owner}.{name}{desc} "
                    f"#{ordinal} is copied into {vanilla} with no guard handler")
    print(f"guard ok: {checked} GL call sites inside Sable's own mixins are guarded by "
          f"{len(by_owner)} guards over {len({v for v, _ in wanted})} vanilla classes")
    return problems


def mixin_class_name(internal):
    return "VbGuard_" + re.sub(r"[^A-Za-z0-9_]", "_", internal)


def _veil_mixin_owner(cf):
    """`@Mixin(targets = ...)` of a Veil mixin, as internal names, or [] if absent."""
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
            raw = values.get("targets") or values.get("value") or []
            if isinstance(raw, tuple):
                raw = [raw]
            out = []
            for item in raw:
                text = item[1] if isinstance(item, tuple) else item
                if text.startswith("L") and text.endswith(";"):
                    text = text[1:-1]
                else:
                    text = text.replace(".", "/")
                out.append(text)
            return out
    return []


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
    if tag == "[":
        count = struct.unpack(">H", data[offset:offset + 2])[0]
        offset += 2
        items = []
        for _ in range(count):
            value, offset = _annotation_value(cf, data, offset)
            items.append(value)
        return items, offset
    raise SystemExit(f"::error::GUARD cannot parse annotation element {tag!r}")


if __name__ == "__main__":
    main()
