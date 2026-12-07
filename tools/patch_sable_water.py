#!/usr/bin/env python3
"""Create a Sable v3 derivative without the conflicting water rendering mixin."""
import hashlib, json, sys, zipfile
from pathlib import Path

EXPECTED = '7ddafe3be23517eb7a22f061f1bb6e1a43084ab2dc452f68db514e0aa32ad2b1'
CONFIG = 'sable.mixins.json'
TARGET = 'sublevel_render.impl.vanilla.water_occlusion.LevelRendererMixin'

def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python tools/patch_sable_water.py V3.jar OUTPUT.jar')
    source, dest = map(Path, sys.argv[1:])
    if source.resolve() == dest.resolve() or dest.exists():
        raise SystemExit('Output must be new and distinct')
    if hashlib.sha256(source.read_bytes()).hexdigest() != EXPECTED:
        raise SystemExit('Unexpected source hash')
    with zipfile.ZipFile(source) as src:
        if src.testzip() is not None or src.namelist().count(CONFIG) != 1:
            raise ValueError('Invalid input archive')
        config = json.loads(src.read(CONFIG))
        if config.get('package') != 'dev.ryanhcode.sable.mixin' or config.get('client', []).count(TARGET) != 1:
            raise ValueError('Unexpected mixin configuration')
        config['client'].remove(TARGET)
        result = (json.dumps(config, indent=2) + '\n').encode()
        dest.parent.mkdir(parents=True, exist_ok=True)
        try:
            with zipfile.ZipFile(dest, 'x') as out:
                for info in src.infolist():
                    out.writestr(info, result if info.filename == CONFIG else src.read(info))
            with zipfile.ZipFile(dest) as out:
                if out.testzip() is not None:
                    raise ValueError('Invalid output')
        except BaseException:
            dest.unlink(missing_ok=True)
            raise
    print('Created', dest)

if __name__ == '__main__': main()
