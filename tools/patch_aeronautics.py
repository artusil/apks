#!/usr/bin/env python3
"""Local experimental mixin workaround for Create Aeronautics 1.3.2. Python 3.9+."""
import io
import json
import sys
import zipfile
from pathlib import Path

NESTED = 'META-INF/jarjar/dev.eriksonn.aeronautics.aeronautics-neoforge-1.21.1-1.3.2.jar'
CONFIG = 'aeronautics.mixins.json'
TARGET = 'render.vanilla.LevelRendererMixin'

def rewrite(source, output, changes):
    with zipfile.ZipFile(source) as zin, zipfile.ZipFile(output, 'w') as zout:
        names = zin.namelist()
        if len(names) != len(set(names)): raise ValueError('Duplicate entries in archive')
        if not set(changes).issubset(names): raise ValueError('Required archive entry not found')
        for info in zin.infolist():
            zout.writestr(info, changes.get(info.filename, zin.read(info)))


def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python tools/patch_aeronautics.py ORIGINAL.jar OUTPUT.jar')
    src, dst = map(Path, sys.argv[1:])
    if not src.is_file() or src.resolve() == dst.resolve() or dst.exists():
        raise SystemExit('Input must exist and output must be a new file')
    with zipfile.ZipFile(src) as z:
        if z.testzip() is not None: raise ValueError('Corrupt original archive')
        with zipfile.ZipFile(io.BytesIO(z.read(NESTED))) as nested:
            if nested.testzip() is not None: raise ValueError('Corrupt nested archive')
            data = json.loads(nested.read(CONFIG))
            if data.get('client', []).count(TARGET) != 1: raise ValueError('Unexpected mixin config')
            data['client'].remove(TARGET)
            replacement = (json.dumps(data, indent=2, ensure_ascii=False) + '\n').encode()
            nested_in = io.BytesIO(z.read(NESTED))
    nested_out = io.BytesIO()
    rewrite(nested_in, nested_out, {CONFIG: replacement})
    try:
        rewrite(src, dst, {NESTED: nested_out.getvalue()})
        with zipfile.ZipFile(dst) as z:
            if z.testzip() is not None: raise ValueError('Corrupt output archive')
            with zipfile.ZipFile(io.BytesIO(z.read(NESTED))) as nested:
                if nested.testzip() is not None or TARGET in json.loads(nested.read(CONFIG))['client']:
                    raise ValueError('Patch validation failed')
    except Exception:
        dst.unlink(missing_ok=True)
        raise
    print('Created:', dst)
    print('Experimental: this disables an Aeronautics rendering mixin; test on a backup.')

if __name__ == '__main__': main()
