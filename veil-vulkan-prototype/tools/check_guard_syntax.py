#!/usr/bin/env python3
"""Static sanity checks for the guard layer, because javac is not always available.

The CI build compiles everything with a real `javac`, but a compile error in 113
generated files costs a full workflow run to discover. These checks are cheap and
catch the shapes that actually break:

  * a handler whose parameter list does not match the redirected GL call's
    descriptor, i.e. a redirect Mixin would reject at apply time;
  * a handler returning a value for a `void` GL call, or falling off the end of a
    non-void one (invalid Java, and Java never compiles it);
  * an interface handler without a body (Java 8+ allows only default/static
    bodies in interfaces; an abstract `private` method does not compile);
  * an `@At` target that does not start with `L` or lacks a descriptor;
  * a duplicate (target class, method, GL call, ordinal) between two mixins,
    which Mixin reports as a double application.

Usage: check_guard_syntax.py
"""

import collections
import os
import re
import sys

GUARD_DIR = "veil-vulkan-prototype/src/veil/java/veilbridge/guard"
EXTRA_DIR = "veil-vulkan-prototype/src/veil/java/veilbridge/veil"
# Guards over Veil's own mixins: same shape, injected by VbVeilGuardPlugin rather
# than by Mixin, and caught here because a typo in a generated file is the same
# typo wherever it was written.
VEIL_GUARD_DIR = "veil-vulkan-prototype/src/veil/java/foundry/veil/guard"
MIXIN_CONFIG = "veil-vulkan-prototype/src/main/resources/veilbridge.mixins.json"
MIXIN_TARGET = re.compile(r'@Mixin\(targets = "([^"]+)"')
REDIRECT = re.compile(
    r"@Redirect\(method = \"([^\"]+)\", at = @At\(value = \"INVOKE\",\s*\n\s*"
    r"target = \"L([^;]+);([^(]+)(\([^)]*\))([^\"]*)\", ordinal = (\d+)\),\s*\n\s*"
    r"require = 0, remap = false\)")
HANDLER = re.compile(
    r"private static ([\w.$]+(?:\[\])?) (veil\$(?:gl|veil)\$guard\$\d+)\(([A-Za-z0-9_$.,\[\]\s]*)\)")


def params_of(desc):
    out, i = [], 0
    body = desc[1:desc.index(")")]
    while i < len(body):
        start = i
        while body[i] == "[":
            i += 1
        if body[i] == "L":
            i = body.index(";", i)
        i += 1
        out.append(body[start:i])
    return out


def java_type(desc):
    prims = {"I": "int", "J": "long", "F": "float", "D": "double", "Z": "boolean",
             "B": "byte", "S": "short", "C": "char", "V": "void"}
    if desc in prims:
        return prims[desc]
    if desc.startswith("["):
        return java_type(desc[1:]) + "[]"
    return desc[1:-1].replace("/", ".")


def descriptor_of(java_type):
    arrays = java_type.count("[]")
    base = java_type.replace("[]", "")
    prims = {"int": "I", "long": "J", "float": "F", "double": "D", "boolean": "Z",
             "byte": "B", "short": "S", "char": "C", "void": "V"}
    if base in prims:
        return "[" * arrays + prims[base]
    return "[" * arrays + "L" + base.replace(".", "/") + ";"


def check_mixin_list():
    """Every listed mixin class must exist at <package>/<entry>.

    This is the check that was missing when 0.5.0 shipped: the generated files
    declared `package veilbridge.guard`, the config declared
    `package veilbridge.veil`, and the entry `veilbridge.guard.X` became
    `veilbridge.veil.veilbridge.guard.X` - Mixin aborted the launch with
    "The specified mixin ... was not found" before any GL code ran.
    """
    import json
    with open(MIXIN_CONFIG, encoding="utf-8") as handle:
        config = json.load(handle)
    package = config["package"].replace(".", "/")
    root = "veil-vulkan-prototype/src/veil/java"
    problems = []
    for entry in config["client"]:
        simple = entry.replace(".", "/")
        path = os.path.join(root, package, simple + ".java")
        if not os.path.exists(path):
            problems.append(f"{entry} resolves to {package}/{simple} which does not exist")
    return problems


VEIL_MIXIN_OWNER = re.compile(r'private static final String veil\$veilMixin = "([^"]+)"')


def check_veil_guard_owner():
    """Each guard over a Veil mixin must name exactly that mixin's file.

    `VbVeilGuards.OWNER` is what decides whether the guard is ever injected, and
    the constant in the class is what the plugin's diagnostics print. If the two
    disagree, the guard protects nothing and the client crashes as before - with
    no error anywhere, because a missing injection point is not an error.
    """
    problems = []
    if not os.path.isdir(VEIL_GUARD_DIR):
        return problems
    for filename in sorted(os.listdir(VEIL_GUARD_DIR)):
        if not filename.endswith(".java"):
            continue
        source = open(os.path.join(VEIL_GUARD_DIR, filename), encoding="utf-8").read()
        owner = VEIL_MIXIN_OWNER.search(source)
        if not owner:
            problems.append(f"{filename}: no veil$veilMixin owner constant")
            continue
        expected = "VbGuard_" + re.sub(r"[^A-Za-z0-9_]", "_", owner.group(1).replace(".", "/"))
        if expected != filename[:-5]:
            problems.append(f"{filename}: guards {owner.group(1)}, so it should be {expected}.java")
    return problems


SITES_CONSTANT = re.compile(r'static final String veil\$sites = "([^"]*)"')
HANDLER_DEF = re.compile(
    r"private static (int|void|boolean|long|float|double|byte|short|char|[\w.$]+(?:\[\])?)"
    r" (veil\$veil\$guard\$\d+)\(([^)]*)\)")


def check_veil_guard_sites():
    """Cross-check the three halves of a guard over a Veil mixin.

    The plugin does not read the `@Redirect` annotations - it reads the generated
    `veil$sites` table and the handler methods next to it. Three things therefore
    have to agree, and none of them is proved by compiling:

      1. every site in the table has a handler of the matching descriptor,
         because the injected call must have the same shape as the call it
         replaced;
      2. the handler the plugin picks by (descriptor, ordinal) is the handler the
         annotation names, which is what makes the ordinal meaningful;
      3. the owners in the table are classes the plugin can resolve without
         guessing (`GL..`/`ARB..`/`KHR..`/`NV..` or `GlStateManager`).
    """
    problems = []
    if not os.path.isdir(VEIL_GUARD_DIR):
        return problems
    for filename in sorted(os.listdir(VEIL_GUARD_DIR)):
        if not filename.endswith(".java"):
            continue
        source = open(os.path.join(VEIL_GUARD_DIR, filename), encoding="utf-8").read()
        table = SITES_CONSTANT.search(source)
        if not table:
            problems.append(f"{filename}: no veil$sites table, the plugin cannot inject it")
            continue
        handlers = collections.OrderedDict()
        for ret, name, params in HANDLER_DEF.findall(source):
            desc = ("(" + "".join(descriptor_of(p.strip().rsplit(" ", 1)[0]) for p in
                                   re.sub(r"\s+", " ", params).split(",") if p.strip())
                    + ")" + descriptor_of(ret))
            handlers[name] = (desc, ret)
        for entry in table.group(1).split("|"):
            if not entry:
                continue
            try:
                _method, call = entry.split(">", 1)
                owner, rest = call.split(";", 1)
                call_spec, ordinal = rest.rsplit(";", 1)
            except ValueError:
                problems.append(f"{filename}: unparsable site {entry!r}")
                continue
            if owner.startswith("com/mojang/blaze3d/platform/"):
                owner = owner.rsplit("/", 1)[-1]
            if not (owner.startswith(("GL", "ARB", "KHR", "NV")) or owner == "GlStateManager"):
                problems.append(f"{filename}: site owner {owner!r} is not a GL class kind")
            desc = call_spec[call_spec.index("("):]
            wanted = int(ordinal)
            seen = 0
            picked = None
            for name, (handler_desc, _ret) in handlers.items():
                if handler_desc != desc:
                    continue
                if seen == wanted:
                    picked = name
                    break
                seen += 1
            if picked is None:
                problems.append(f"{filename}: no handler for {owner}.{call_spec} #{ordinal}")
    return problems


def main():
    problems = check_mixin_list()
    problems += check_veil_guard_owner()
    problems += check_veil_guard_sites()
    seen = collections.Counter()
    checked = 0

    for directory in (GUARD_DIR, EXTRA_DIR, VEIL_GUARD_DIR):
        for filename in sorted(os.listdir(directory)):
            if not filename.endswith(".java"):
                continue
            path = os.path.join(directory, filename)
            source = open(path, encoding="utf-8").read()
            target = MIXIN_TARGET.search(source)
            if not target:
                problems.append(f"{filename}: no @Mixin(targets = ...)")
                continue
            target_name = target.group(1)
            is_interface = re.search(r"public interface ", source)

            for block in source.split("@Redirect(")[1:]:
                block = "@Redirect(" + block
                head = REDIRECT.search(block)
                if not head:
                    problems.append(f"{filename}: unparsable @Redirect")
                    continue
                method, owner, name, params_desc, ret_desc, ordinal = head.groups()
                desc = params_desc + ret_desc
                seen[(target_name, method, owner, name, desc, ordinal)] += 1
                handler = HANDLER.search(block)
                if not handler:
                    problems.append(f"{filename}: no handler for {name}{desc}")
                    continue
                ret, _handler_name, params = handler.groups()
                checked += 1

                expected = params_of(desc)
                flat = re.sub(r"\s+", " ", params).strip()
                actual = [p.strip().rsplit(" ", 1)[0]
                          for p in flat.split(",") if p.strip()]
                if len(expected) != len(actual):
                    problems.append(
                        f"{filename}: handler arity {len(actual)} != {name}{desc} arity {len(expected)}")
                    continue
                for want, got in zip(expected, actual):
                    if java_type(want) != got:
                        problems.append(
                            f"{filename}: handler param {got} != {java_type(want)} for {name}{desc}")

                returns_void = desc.startswith(")") or desc[desc.index(")") + 1:] == "V"
                body = block[block.index(")", block.index(handler.group(0))):]
                has_return_value = re.search(r"^\s*return\s+[^\s;]", body, re.M)
                if returns_void and has_return_value:
                    problems.append(f"{filename}: handler returns a value for void {name}{desc}")
                if not returns_void and not re.search(r"^\s*return ", body, re.M) \
                        and not is_interface:
                    problems.append(f"{filename}: handler for {name}{desc} never returns a value")
                if is_interface and not re.search(r"\)\s*\{", handler.group(0) + body[:200]):
                    problems.append(
                        f"{filename}: interface handler for {name}{desc} has no body "
                        "(private interface methods must be static with a body)")

    for key, count in seen.items():
        if count > 1:
            problems.append(f"duplicate @Redirect {key[0]}.{key[1]} -> {key[3]}{key[4]} #{key[5]} "
                            f"appears {count} times")

    if problems:
        for problem in problems[:60]:
            print(f"::error::CHECK {problem}")
        print(f"::error::CHECK {len(problems)} problem(s) in the guard layer")
        sys.exit(1)
    print(f"guard syntax ok: {checked} redirect handlers have matching signatures and returns")


if __name__ == "__main__":
    main()
