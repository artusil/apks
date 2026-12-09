#!/usr/bin/env python3
"""Experimentally remove Veil's incompatible GL object-creation mixin from Sable v6.

This is a startup workaround, NOT a Vulkan implementation of Veil. See docs.
"""
import hashlib
import io
import json
import os
import sys
import tempfile
import zipfile
from pathlib import Path

EXPECTED = 'f07e1e5b4c5d4f40e7826d355ac67ab634e960e04a273790cce1cbe06f610d46'
NESTED = 'META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar'
CONFIG = 'veil.pipeline.mixins.json'
TARGET = 'client.PipelineGlStateManagerMixin'

def patch_veil(data):
    result = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as src:
        if src.testzip() is not None or src.namelist().count(CONFIG) != 1:
            raise ValueError('Invalid embedded Veil archive')
        config = json.loads(src.read(CONFIG))
        if config.get('package') != 'foundry.veil.mixin.pipeline' or config.get('client', []).count(TARGET) != 1:
            raise ValueError('Unexpected mixin configuration')
        config['client'].remove(TARGET)
        replacement = (json.dumps(config, indent=2) + '\n').encode()
        with zipfile.ZipFile(result, 'w') as dst:
            for info in src.infolist():
                dst.writestr(info, replacement if info.filename == CONFIG else src.read(info))
    with zipfile.ZipFile(io.BytesIO(data)) as old, zipfile.ZipFile(io.BytesIO(result.getvalue())) as new:
        if new.testzip() is not None or old.namelist() != new.namelist(): raise ValueError('Bad embedded output')
        for name in old.namelist():
            if name != CONFIG and old.read(name) != new.read(name): raise ValueError('Unexpected embedded change: ' + name)
        if TARGET in json.loads(new.read(CONFIG))['client']: raise ValueError('Mixin still active')
    return result.getvalue()

def main():
    if len(sys.argv) != 3: raise SystemExit('Usage: python tools/patch_sable_veil_pipeline.py v6.jar output.jar')
    srcpath, dest = map(Path, sys.argv[1:])
    if dest.exists() or srcpath.resolve() == dest.resolve(): raise SystemExit('Output must be new and distinct')
    if hashlib.sha256(srcpath.read_bytes()).hexdigest() != EXPECTED: raise SystemExit('Unexpected source hash')
    dest.parent.mkdir(parents=True, exist_ok=True)
    fd, name = tempfile.mkstemp(dir=dest.parent, prefix='.sable-v7-', suffix='.tmp')
    os.close(fd)
    tmp = Path(name)
    try:
        with zipfile.ZipFile(srcpath) as src:
            if src.testzip() is not None or src.namelist().count(NESTED) != 1: raise ValueError('Invalid source')
            replacement = patch_veil(src.read(NESTED))
            with zipfile.ZipFile(tmp, 'w') as out:
                for info in src.infolist(): out.writestr(info, replacement if info.filename == NESTED else src.read(info))
        with zipfile.ZipFile(srcpath) as old, zipfile.ZipFile(tmp) as new:
            if new.testzip() is not None or old.namelist() != new.namelist(): raise ValueError('Bad output')
            for name in old.namelist():
                if new.read(name) != (replacement if name == NESTED else old.read(name)): raise ValueError('Unexpected change: ' + name)
        # Exclusive creation prevents overwriting another file.
        with open(dest, 'xb') as dst, open(tmp, 'rb') as f:
            while chunk := f.read(1024 * 1024): dst.write(chunk)
    finally:
        tmp.unlink(missing_ok=True)
    print('Created', dest, 'SHA-256', hashlib.sha256(dest.read_bytes()).hexdigest())

if __name__ == '__main__': main()
