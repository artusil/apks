#!/usr/bin/env python3
"""Verify the packaged jar against its own mixin config, before it is published.

0.5.0 died at launch with

    Mixin prepare for mod veil_gl_bridge failed preparing
    veilbridge.guard.VbGuard_..._Skin in veilbridge.mixins.json:
    InvalidMixinException: The specified mixin
    'veilbridge.veil.veilbridge.guard.VbGuard_..._Skin' was not found

The generated sources declared `package veilbridge.guard`, the mixin config
declared `package veilbridge.veil`, and Mixin resolves each entry relative to
the config's package. Every other check in the build - compilation, signatures,
coverage against the real Veil jar - passed, because none of them looked at the
finished jar. This one does: it opens the jar that is about to be published and
requires every entry in the config to exist as `<package>/<entry>.class`.

It also refuses a config that lists a mixin class which is not `@Mixin`-
annotated, which is how a refactor that drops an annotation would surface here
rather than in a client log.

It also requires that every mixin config the mod declares in
`META-INF/neoforge.mods.toml` is present in the jar and passes the same check,
so a config that is written but never packaged - or a second config that is
added without being registered - cannot reach a release either.

Usage: verify_jar_mixins.py <jar> [<mixin config json> ...]
"""

import json
import os
import re
import sys
import zipfile


DECLARED = re.compile(r'^\s*config\s*=\s*"([^"]+)"', re.M)


def main():
    if len(sys.argv) < 3:
        raise SystemExit("usage: verify_jar_mixins.py <jar> <config.json> [<config.json> ...]")
    jar_path = sys.argv[1]
    configs = sys.argv[2:]
    toml = os.path.join(os.path.dirname(configs[0]), "META-INF", "neoforge.mods.toml")
    options = None
    problems_all = []
    with zipfile.ZipFile(jar_path) as jar:
        names = set(jar.namelist())
        if os.path.exists(toml):
            declared = set(DECLARED.findall(open(toml, encoding="utf-8").read()))
            packaged = {os.path.basename(c) for c in configs}
            for config_name in sorted(declared - packaged):
                problems_all.append(
                    f"neoforge.mods.toml declares {config_name} but the build does not verify or "
                    "package it")
            for config_name in sorted(packaged - declared):
                problems_all.append(f"{config_name} is verified but not declared in neoforge.mods.toml")
        for config_path in configs:
            problems_all.extend(check_config(jar_path, names, config_path))

    if problems_all:
        for problem in problems_all:
            print(f"::error::JAR {problem}")
        print(f"::error::JAR {len(problems_all)} mixin problem(s) would fail at launch")
        sys.exit(1)

    print(f"jar ok: every mixin in {len(configs)} config(s) resolves inside "
          f"{os.path.basename(jar_path)}, and every declared config is checked")


def check_config(jar_path, names, config_path):
    config_name = os.path.basename(config_path)
    with open(config_path, encoding="utf-8") as handle:
        config = json.load(handle)

    entries = []
    for key in ("mixins", "client", "server"):
        entries.extend(config.get(key, []))

    problems = []
    package = config["package"].replace(".", "/")
    with zipfile.ZipFile(jar_path) as jar:
        if config_name not in names:
            problems.append(f"jar does not contain the mixin config {config_name}")
            return problems
        for entry in entries:
            # A dotted entry is NOT absolute: Mixin always prefixes the config
            # package. `guard.VbGuard_...` under `package: veilbridge.veil`
            # becomes veilbridge.veil.guard.VbGuard_... and the launch aborts.
            internal = package + "/" + entry.replace(".", "/")
            member = internal + ".class"
            if member not in names:
                problems.append(
                    f"{config_name} lists {entry}, which resolves to {internal} relative to "
                    f"package {config['package']}, but the jar has no {member}")
                continue
            data = jar.read(member)
            if b"org/spongepowered/asm/mixin/Mixin" not in data:
                problems.append(f"{internal} is listed as a mixin but carries no @Mixin")
    print(f"  {config_name}: {len(entries)} mixins ok"
          if not problems else f"  {config_name}: {len(problems)} problem(s)")
    return problems


if __name__ == "__main__":
    main()
