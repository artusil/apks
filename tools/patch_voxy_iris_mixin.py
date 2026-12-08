#!/usr/bin/env python3
"""Experimental local workaround for Voxy 0.2.17's Iris mixin. Not a Vulkan port."""
import collections
import copy
import hashlib
import re
import sys
import tomllib
import warnings
import zipfile
from pathlib import Path

META = 'META-INF/neoforge.mods.toml'
CONFIG = 'client.voxy.mixins.json'
TARGET = re.compile(rb'(?m)^[ \t]*"iris\.MixinLevelRenderer"[ \t]*,[ \t]*\r?\n')
SIGNED = re.compile(r'^META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)$', re.I)


def patch(source, dest):
    source, dest = Path(source), Path(dest)
    if source.resolve() == dest.resolve() or dest.exists():
        raise ValueError('Output must be a new file, different from the input.')
    with warnings.catch_warnings():
        # Do not accept or copy overlapping archive entries, including when Python only warns.
        warnings.filterwarnings('error', message='Overlapped entries.*', category=UserWarning)
        with zipfile.ZipFile(source) as src:
            infos = src.infolist()
            names = [i.filename for i in infos]
            if any(i.file_size > 256 * 1024 * 1024 for i in infos) or sum(i.file_size for i in infos) > 512 * 1024 * 1024:
                raise ValueError('Archive exceeds safety limits.')
            for name in (META, CONFIG):
                if names.count(name) != 1:
                    raise ValueError(f'Expected exactly one {name}.')
            if any(SIGNED.fullmatch(name) for name in names):
                raise ValueError('Signed JAR; refusing to invalidate signatures.')
            if src.testzip() is not None:
                raise ValueError('Archive is corrupt.')
            metadata = tomllib.loads(src.read(META).decode('utf-8'))
            mods = [m for m in metadata.get('mods', []) if m.get('modId') == 'voxy']
            if len(mods) != 1 or not str(mods[0].get('version', '')).startswith('0.2.17-beta'):
                raise ValueError('Expected NeoForge Voxy 0.2.17-beta.')
            mixins = src.read(CONFIG)
            if b'me.cortex.voxy.client.mixin' not in mixins or len(TARGET.findall(mixins)) != 1:
                raise ValueError('Voxy mixin configuration does not match this workaround.')
            modified = TARGET.sub(b'', mixins, count=1)
            groups = collections.defaultdict(list)
            for info in infos: groups[info.filename].append(info)
            for name, group in groups.items():
                if len(group) > 1 and name != 'META-INF/INDEX.LIST':
                    first = src.read(group[0])
                    if any(src.read(info) != first for info in group[1:]):
                        raise ValueError('Non-identical duplicate entries: ' + name)
            try:
                with zipfile.ZipFile(dest, 'x') as out:
                    out.comment = src.comment
                    with warnings.catch_warnings():
                        warnings.filterwarnings('ignore', message=r'Duplicate name:.*', category=UserWarning)
                        for info in infos:
                            out.writestr(copy.copy(info), modified if info.filename == CONFIG else src.read(info))
                with zipfile.ZipFile(dest) as out:
                    if out.namelist() != names or out.testzip() is not None:
                        raise ValueError('Output verification failed.')
                    for before, after in zip(infos, out.infolist()):
                        if before.filename != CONFIG and src.read(before) != out.read(after):
                            raise ValueError('Unexpected change: ' + before.filename)
            except BaseException:
                dest.unlink(missing_ok=True)
                raise
    print('Created:', dest)
    print('SHA-256:', hashlib.sha256(dest.read_bytes()).hexdigest())
    print('Removed iris.MixinLevelRenderer only; this is not a Vulkan port.')

if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit('Usage: py patch_voxy_iris_mixin.py INPUT.jar OUTPUT.jar')
    try:
        patch(sys.argv[1], sys.argv[2])
    except (ValueError, OSError, UnicodeError, zipfile.BadZipFile, tomllib.TOMLDecodeError, UserWarning) as exc:
        raise SystemExit('Patch failed: ' + str(exc)) from exc
