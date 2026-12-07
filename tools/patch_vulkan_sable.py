#!/usr/bin/env python3
"""Disable Vulkan's entity batching mixin in the specific v2 experimental JAR."""
import hashlib
import json
import sys
import zipfile
from pathlib import Path

EXPECTED = '33d4b43321c55e3399a0781a0a8fe301f60eb2ddb52247719a5cf7186cca00f7'
CONFIG = 'vulkanmod.mixins.json'
TARGET = 'render.entity.LevelRendererM'

def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python tools/patch_vulkan_sable.py V2.jar OUTPUT.jar')
    source, dest = map(Path, sys.argv[1:])
    if source.resolve() == dest.resolve() or dest.exists():
        raise SystemExit('Output must be new and distinct')
    if hashlib.sha256(source.read_bytes()).hexdigest() != EXPECTED:
        raise SystemExit('Unexpected source hash')
    with zipfile.ZipFile(source) as src:
        if src.testzip() is not None or src.namelist().count(CONFIG) != 1:
            raise ValueError('Invalid input')
        config = json.loads(src.read(CONFIG))
        if config.get('package') != 'net.vulkanmod.mixin' or config.get('client', []).count(TARGET) != 1:
            raise ValueError('Unexpected mixin config')
        config['client'].remove(TARGET)
        data = (json.dumps(config, indent=2) + '\n').encode()
        dest.parent.mkdir(parents=True, exist_ok=True)
        try:
            with zipfile.ZipFile(dest, 'x') as out:
                for info in src.infolist():
                    out.writestr(info, data if info.filename == CONFIG else src.read(info))
            with zipfile.ZipFile(dest) as out:
                if out.testzip() is not None:
                    raise ValueError('Invalid output')
        except BaseException:
            dest.unlink(missing_ok=True)
            raise
    print('Created', dest)

if __name__ == '__main__': main()
