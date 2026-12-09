#!/usr/bin/env python3
"""Experimental Sable v4 patch: move culling injection to setupRender TAIL.

Retains Sable's culling code but changes when it runs. Only for the exact
published v4 input; the Minecraft/Vulkan runtime and render ordering are untested.
"""
import hashlib
import sys
import zipfile
from pathlib import Path

SOURCE_SHA256 = 'c69b5ab1760ce6fb12a4258909a211c24d9820653c3f731b48965778ee917ee6'
CLASS = 'dev/ryanhcode/sable/mixin/sublevel_render/impl/vanilla/LevelRendererMixin.class'
# Full attribute name index + length + RuntimeVisibleAnnotations payload from this exact class.
# @Inject(method="setupRender", at=@At(value="INVOKE_STRING", target=ProfilerFiller.popPush, args="ldc=update"))
# becomes @Inject(method="setupRender", at=@At(value="TAIL")).
OLD_PAYLOAD = bytes.fromhex('0001011d0002011e5b0001730130011f5b000140012000030121730131013273013301345b0001730135')
NEW_PAYLOAD = bytes.fromhex('0001011d0002011e5b0001730130011f5b000140012000010121730122')

def patch(data):
    old = len(OLD_PAYLOAD).to_bytes(4, 'big') + OLD_PAYLOAD
    new = len(NEW_PAYLOAD).to_bytes(4, 'big') + NEW_PAYLOAD
    if data.count(old) != 1:
        raise ValueError('Unexpected class annotation; refusing to patch')
    return data.replace(old, new, 1)

def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python tools/patch_sable_cull.py V4.jar OUTPUT.jar')
    source, dest = map(Path, sys.argv[1:])
    if source.resolve() == dest.resolve() or dest.exists():
        raise SystemExit('Output must be new and distinct')
    if hashlib.sha256(source.read_bytes()).hexdigest() != SOURCE_SHA256:
        raise SystemExit('Unexpected source hash; refusing to patch')
    dest.parent.mkdir(parents=True, exist_ok=True)
    try:
        with zipfile.ZipFile(source) as src:
            if src.testzip() is not None or src.namelist().count(CLASS) != 1:
                raise ValueError('Invalid input')
            with zipfile.ZipFile(dest, 'x') as out:
                for info in src.infolist():
                    data = src.read(info)
                    out.writestr(info, patch(data) if info.filename == CLASS else data)
        with zipfile.ZipFile(source) as before, zipfile.ZipFile(dest) as after:
            if after.testzip() is not None or before.namelist() != after.namelist():
                raise ValueError('Invalid output archive')
            for info in before.infolist():
                original, changed = before.read(info), after.read(info.filename)
                if changed != (patch(original) if info.filename == CLASS else original):
                    raise ValueError('Unexpected changed entry: ' + info.filename)
    except BaseException:
        dest.unlink(missing_ok=True)
        raise
    print('Created', dest, 'sha256', hashlib.sha256(dest.read_bytes()).hexdigest())

if __name__ == '__main__':
    main()
