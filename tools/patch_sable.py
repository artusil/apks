#!/usr/bin/env python3
"""Create an experimental Sable copy with three conflicting embedded Veil mixins disabled.

Usage: python tools/patch_sable.py sable-neoforge-1.21.1-2.0.5.jar release/sable-vulkan-v3-experimental.jar
The original is never modified. Only the Veil mixin list is changed.
"""
import io
import json
import os
import sys
import zipfile
from pathlib import Path

NESTED = "META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar"
CONFIG = "veil.performance.mixins.json"
MIXIN = "client.PerformanceAbstractTextureMixin"


def rewrite(source, output, name, replacement):
    with zipfile.ZipFile(source, 'r') as src, zipfile.ZipFile(output, 'w') as dst:
        assert src.namelist().count(name) == 1, f"Expected exactly one {name}"
        for info in src.infolist():
            data = replacement(src.read(info)) if info.filename == name else src.read(info)
            dst.writestr(info, data)


def fix_veil(data):
    result = io.BytesIO()
    def fix_config(data):
        config = json.loads(data)
        if config.get('package') != 'foundry.veil.mixin.performance' or config.get('client', []).count(MIXIN) != 1:
            raise ValueError('Unexpected Veil configuration or already patched')
        config['client'].remove(MIXIN)
        return (json.dumps(config, indent=2) + '\n').encode()
    rewrite(io.BytesIO(data), result, CONFIG, fix_config)
    second = io.BytesIO()
    def fix_debug(data):
        config = json.loads(data)
        for target in ('client.debug.vanilla.DebugLevelRendererMixin',
                       'client.perspective.vanilla.LevelRendererMixin'):
            if config.get('client', []).count(target) != 1:
                raise ValueError(f'Unexpected Veil configuration: {target}')
            config['client'].remove(target)
        return (json.dumps(config, indent=2) + '\n').encode()
    rewrite(io.BytesIO(result.getvalue()), second, 'veil.neoforge.mixins.json', fix_debug)
    return second.getvalue()


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    source, dest = map(Path, sys.argv[1:])
    if source.resolve() == dest.resolve() or dest.exists():
        raise SystemExit('Output must be a new file, different from input.')
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_name(dest.name + '.tmp')
    if tmp.exists():
        raise SystemExit(f'Temporary file already exists: {tmp}')
    try:
        rewrite(source, tmp, NESTED, fix_veil)
        with zipfile.ZipFile(tmp) as archive:
            if archive.testzip() is not None:
                raise ValueError('Invalid output archive')
            with zipfile.ZipFile(io.BytesIO(archive.read(NESTED))) as veil:
                if (veil.testzip() is not None or MIXIN in json.loads(veil.read(CONFIG))['client']
                    or any(target in json.loads(veil.read('veil.neoforge.mixins.json'))['client']
                           for target in ('client.debug.vanilla.DebugLevelRendererMixin',
                                          'client.perspective.vanilla.LevelRendererMixin'))):
                    raise ValueError('Invalid embedded Veil')
        os.replace(tmp, dest)
    except BaseException:
        tmp.unlink(missing_ok=True)
        raise
    print(f'Created {dest}; original remains unchanged.')

if __name__ == '__main__':
    main()
