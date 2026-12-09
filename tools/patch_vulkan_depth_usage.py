#!/usr/bin/env python3
"""Experimental, offline patch for the exact user Vulkan build.

Allows transfer-source operations on two depth image creation paths. This does
NOT implement a depth copy, synchronization, Physics Mod integration or fix
its crash. Output must not be distributed as a ready compatibility mod.
"""
import hashlib
import os
import sys
import tempfile
import zipfile
from pathlib import Path

SOURCE_HASH = 'd2746e08821cfd841252996777d37fdc50f37f665d9e698a1ca57aaed4b5a9a5'
TARGETS = {
    'net/vulkanmod/vulkan/framebuffer/Framebuffer.class':
        ('b7793fb035da9e1068577340fe92aa5a3f36208cb8315d3ea5dd9ed419a7a66b', 8359),
    'net/vulkanmod/vulkan/framebuffer/SwapChain.class':
        ('4407b1d79b3dfc11c06ad71c275578cfac2d35dcaa0109a2f22fe74862fa1c6b', 13062),
}

def digest(data):
    return hashlib.sha256(data).hexdigest()

def patch_class(data, expected, offset):
    if digest(data) != expected or data[offset:offset+2] != b'\x10\x24':
        raise ValueError('Unexpected input class; refusing patch')
    # bipush 36 -> bipush 37: add VK_IMAGE_USAGE_TRANSFER_SRC_BIT to the
    # existing VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT.
    return data[:offset+1] + b'\x25' + data[offset+2:]

def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: patch_vulkan_depth_usage.py input.jar new-output.jar')
    source, dest = map(Path, sys.argv[1:])
    if dest.exists() or source.resolve() == dest.resolve():
        raise SystemExit('Output must be new and distinct')
    if digest(source.read_bytes()) != SOURCE_HASH:
        raise SystemExit('Wrong Vulkan build')
    dest.parent.mkdir(parents=True, exist_ok=True)
    fd, name = tempfile.mkstemp(dir=dest.parent, prefix='.depth-usage-', suffix='.tmp')
    os.close(fd)
    tmp = Path(name)
    try:
        with zipfile.ZipFile(source) as old:
            for filename in TARGETS:
                if old.namelist().count(filename) != 1:
                    raise ValueError('Missing or duplicate target: ' + filename)
            if old.testzip() is not None:
                raise ValueError('Corrupt archive')
            with zipfile.ZipFile(tmp, 'w') as out:
                for info in old.infolist():
                    data = old.read(info)
                    if info.filename in TARGETS:
                        data = patch_class(data, *TARGETS[info.filename])
                    out.writestr(info, data)
        with open(dest, 'xb') as output, open(tmp, 'rb') as src:
            while chunk := src.read(1024 * 1024):
                output.write(chunk)
    finally:
        tmp.unlink(missing_ok=True)
    print('Experimental output:', dest, 'sha256:', digest(dest.read_bytes()))

if __name__ == '__main__':
    main()
