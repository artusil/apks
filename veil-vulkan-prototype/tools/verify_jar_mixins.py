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

Usage: verify_jar_mixins.py <jar> <mixin config json> <mixin config name>
"""

import json
import os
import re
import sys
import zipfile


def main():
    if len(sys.argv) != 4:
        raise SystemExit("usage: verify_jar_mixins.py <jar> <config.json> <config name>")
    jar_path, config_path, config_name = sys.argv[1:]
    with open(config_path, encoding="utf-8") as handle:
        config = json.load(handle)

    package = config["package"].replace(".", "/")
    entries = []
    for key in ("mixins", "client", "server"):
        entries.extend(config.get(key, []))

    problems = []
    with zipfile.ZipFile(jar_path) as jar:
        names = set(jar.namelist())
        if config_name not in names:
            problems.append(f"jar does not contain the mixin config {config_name}")
        for entry in entries:
            internal = package + "/" + entry.replace(".", "/")
            member = internal + ".class"
            if member not in names:
                problems.append(
                    f"{config_name} lists {entry}, which resolves to {internal} "
                    "relative to package " + config["package"] + ", but the jar has no "
                    + member)
                continue
            data = jar.read(member)
            # The @Mixin annotation is not retained at runtime, but its type
            # descriptor is still a constant-pool string in the class file.
            if b"org/spongepowered/asm/mixin/Mixin" not in data:
                problems.append(f"{internal} is listed as a mixin but carries no @Mixin")

    if problems:
        for problem in problems:
            print(f"::error::JAR {problem}")
        print(f"::error::JAR {len(problems)} mixin(s) would fail at launch")
        sys.exit(1)

    print(f"jar ok: all {len(entries)} mixins in {config_name} resolve inside {os.path.basename(jar_path)}")


if __name__ == "__main__":
    main()
