#!/usr/bin/env python3
"""Inspect an official NeoForge GGTU JAR; never modifies or redistributes it."""
import hashlib
import json
import subprocess
import sys
import zipfile
from pathlib import Path

jar = Path(sys.argv[1])
with zipfile.ZipFile(jar) as z:
    names = z.namelist()
    print('Official CurseForge file 10033694; SHA256:', hashlib.sha256(jar.read_bytes()).hexdigest())
    meta = z.read('META-INF/neoforge.mods.toml').decode()
    if 'resolutionscaler' not in meta or '1.2.4' not in meta:
        raise SystemExit('Unexpected mod metadata')
    print('\n--- metadata ---\n', meta)
    configs = [n for n in names if n.endswith('.json') and 'mixins' in n]
    for config in configs:
        print('\n---', config, '---\n', z.read(config).decode())
    candidates = [n[:-6].replace('/', '.') for n in names if n.endswith('.class') and any(
        key in n for key in ('FrameGenMixin', 'FrameSwapMixin', 'FrameStartClearMixin', 'FrameGenerator', 'FramePacer', 'FrameGenMode'))]
    print('\n--- target classes ---')
    for name in candidates:
        print('\n---', name, '---', flush=True)
        subprocess.run(['javap', '-p', '-classpath', str(jar), name], check=True)
    print('\n--- all OpenGL / Vulkan class references ---')
    gl = []
    vk = []
    for path in names:
        if path.endswith('.class'):
            code = z.read(path)
            if b'org/lwjgl/opengl/' in code: gl.append(path)
            if b'org/lwjgl/vulkan/' in code or b'net/vulkanmod/' in code: vk.append(path)
    print('OpenGL-referencing classes:', len(gl))
    print('\n'.join(gl))
    print('Vulkan/VulkanMod-referencing classes:', len(vk))
    print('\n'.join(vk))
    print('\n--- graphics dependencies (constant pool) ---')
    for name in candidates:
        data = z.read(name.replace('.', '/') + '.class')
        for needle in (b'org/lwjgl/opengl/', b'org/lwjgl/vulkan/', b'com/mojang/blaze3d/', b'net/vulkanmod/'):
            print(name, needle.decode(), data.count(needle))
