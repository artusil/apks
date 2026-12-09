#!/usr/bin/env python3
"""Remove two incompatible OpenGL draw injectors, retaining Veil's extension methods.

Experimental crash workaround, not an implementation of Veil's patch rendering.
"""
import hashlib
import io
import os
import struct
import sys
import tempfile
import zipfile
from pathlib import Path

EXPECTED = 'd7e53c07d355350d95334d2bba077e3dd82b7a8a926e093d966aaacdc022ee06'
NESTED = 'META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar'
CLASS = 'foundry/veil/mixin/pipeline/client/PipelineVertexBufferMixin.class'
CLASS_SHA = 'dc90e8dd79c04471b7f27982d3e31e031816a06d42a86075b1c94b458d95c258'
TARGETS = {'modifyDrawMode', 'drawPatches'}

def sha(data): return hashlib.sha256(data).hexdigest()
def u2(data, pos): return struct.unpack_from('>H', data, pos)[0]
def u4(data, pos): return struct.unpack_from('>I', data, pos)[0]

def patch_class(data):
    if sha(data) != CLASS_SHA or data[:4] != b'\xca\xfe\xba\xbe': raise ValueError('Unexpected class')
    count = u2(data, 8); cp = {}; pos = 10; i = 1
    while i < count:
        tag = data[pos]; pos += 1
        if tag == 1:
            length = u2(data, pos); pos += 2
            cp[i] = data[pos:pos+length].decode('utf-8', errors='replace'); pos += length
        elif tag in (3,4,9,10,11,12,17,18): pos += 4
        elif tag in (5,6): pos += 8; i += 1
        elif tag in (7,8,16,19,20): pos += 2
        elif tag == 15: pos += 3
        else: raise ValueError('Unknown class constant')
        i += 1
    pos += 6
    interfaces = u2(data,pos); pos += 2 + 2*interfaces
    fields = u2(data,pos); pos += 2
    def skip_member(p):
        attr_count = u2(data,p+6); p += 8
        for _ in range(attr_count):
            length = u4(data,p+2); p += 6 + length
        return p
    for _ in range(fields): pos = skip_member(pos)
    methods_count_pos = pos; methods = u2(data,pos); pos += 2
    chunks = []; removed = []
    for _ in range(methods):
        start = pos; name = cp[u2(data,pos+2)]; pos = skip_member(pos)
        if name in TARGETS: removed.append(name)
        else: chunks.append(data[start:pos])
    if set(removed) != TARGETS or len(removed) != len(TARGETS): raise ValueError('Unexpected target methods')
    return data[:methods_count_pos] + struct.pack('>H',len(chunks)) + b''.join(chunks) + data[pos:]

def patch_veil(data):
    result = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as src:
        if src.testzip() is not None or src.namelist().count(CLASS) != 1: raise ValueError('Bad Veil archive')
        patched = patch_class(src.read(CLASS))
        with zipfile.ZipFile(result,'w') as dst:
            for info in src.infolist(): dst.writestr(info, patched if info.filename == CLASS else src.read(info))
    with zipfile.ZipFile(io.BytesIO(data)) as old, zipfile.ZipFile(io.BytesIO(result.getvalue())) as new:
        if new.testzip() is not None or old.namelist() != new.namelist(): raise ValueError('Bad nested output')
        for name in old.namelist():
            if new.read(name) != (patched if name == CLASS else old.read(name)): raise ValueError('Unexpected change')
    return result.getvalue()

def main():
    if len(sys.argv) != 3: raise SystemExit('Usage: patch_sable_veil_vertex.py v8.jar output.jar')
    source, dest = map(Path, sys.argv[1:])
    if dest.exists() or source.resolve() == dest.resolve(): raise SystemExit('Output must be new and distinct')
    if sha(source.read_bytes()) != EXPECTED: raise SystemExit('Wrong input hash')
    dest.parent.mkdir(parents=True,exist_ok=True)
    fd, name = tempfile.mkstemp(dir=dest.parent, prefix='.sable-v9-', suffix='.tmp'); os.close(fd); tmp = Path(name)
    try:
        with zipfile.ZipFile(source) as old:
            if old.testzip() is not None or old.namelist().count(NESTED) != 1: raise ValueError('Invalid input')
            nested = patch_veil(old.read(NESTED))
            with zipfile.ZipFile(tmp,'w') as out:
                for info in old.infolist(): out.writestr(info, nested if info.filename == NESTED else old.read(info))
        with zipfile.ZipFile(source) as old, zipfile.ZipFile(tmp) as new:
            if new.testzip() is not None or old.namelist() != new.namelist(): raise ValueError('Invalid output')
            for n in old.namelist():
                if new.read(n) != (nested if n == NESTED else old.read(n)): raise ValueError('Unexpected outer change')
        with open(dest,'xb') as out, open(tmp,'rb') as inp:
            while chunk := inp.read(1024*1024): out.write(chunk)
    finally: tmp.unlink(missing_ok=True)
    print(dest, sha(dest.read_bytes()))

if __name__ == '__main__': main()
