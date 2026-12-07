#!/usr/bin/env python3
"""Experimental NeoVulkanMod 0.5.5-dev+3.1 visibility workaround, Python 3.9+."""
import hashlib
import struct
import sys
import zipfile
from pathlib import Path

TARGETS = {
    'net/vulkanmod/mixin/chunk/LevelRendererMixin.class': ('setSectionDirty', '(IIIZ)V'),
    'net/vulkanmod/mixin/render/entity/LevelRendererM.class': ('renderEntity', '(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V'),
}
EXPECTED_SHA256 = 'f0c00779cd24ff2c1958573fd51a27e9ce27a07993558a5ff3cba6ca0dcd0ebb'

def patch(data, target_name, target_desc):
    b = bytearray(data)
    def u2(p): return struct.unpack_from('>H', b, p)[0]
    def u4(p): return struct.unpack_from('>I', b, p)[0]
    if b[:4] != b'\xca\xfe\xba\xbe': raise ValueError('Not a class file')
    count, p, i, cp = u2(8), 10, 1, {}
    sizes = {3:4, 4:4, 5:8, 6:8, 7:2, 8:2, 9:4, 10:4, 11:4, 12:4, 15:3, 16:2, 17:4, 18:4, 19:2, 20:2}
    while i < count:
        tag = b[p]; p += 1
        if tag == 1:
            n = u2(p); p += 2
            cp[i] = bytes(b[p:p+n]).decode('utf-8', errors='replace'); p += n
        else:
            p += sizes[tag]
            if tag in (5, 6): i += 1
        i += 1
    p += 6
    n = u2(p); p += 2 + 2*n
    def skip_members(p, callback=None):
        n = u2(p); p += 2
        for _ in range(n):
            start = p
            flags, name, desc, attrs = struct.unpack_from('>HHHH', b, p); p += 8
            if callback: callback(start, flags, cp.get(name), cp.get(desc))
            for __ in range(attrs):
                length = u4(p+2); p += 6 + length
        return p
    p = skip_members(p)
    found = []
    def edit(offset, flags, name, desc):
        if name == target_name:
            print('Found method:', name, desc, 'flags:', hex(flags))
            if desc != target_desc or flags & 7 != 2: raise ValueError('Unexpected method signature or visibility')
            struct.pack_into('>H', b, offset, (flags & ~7) | 1)
            found.append(offset)
    skip_members(p, edit)
    if len(found) != 1: raise ValueError('Expected exactly one target method')
    return bytes(b)

def main():
    if len(sys.argv) != 3: raise SystemExit('Usage: python tools/patch_vulkan.py ORIGINAL.jar OUTPUT.jar')
    src, dst = map(Path, sys.argv[1:])
    if src.resolve() == dst.resolve() or dst.exists(): raise SystemExit('Output must be a new, distinct file')
    if hashlib.sha256(src.read_bytes()).hexdigest() != EXPECTED_SHA256: raise SystemExit('Unexpected source JAR hash; refusing to patch')
    with zipfile.ZipFile(src) as z:
        names = z.namelist()
        for name in TARGETS:
            if names.count(name) != 1: raise ValueError('Expected exactly one target class: ' + name)
        patched = {name: patch(z.read(name), *target) for name, target in TARGETS.items()}
        with zipfile.ZipFile(dst, 'x') as out:
            for item in z.infolist():
                out.writestr(item, patched[item.filename] if item.filename in patched else z.read(item))
    print('Created', dst)
if __name__ == '__main__': main()
