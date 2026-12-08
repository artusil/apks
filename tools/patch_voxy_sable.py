#!/usr/bin/env python3
"""Remove only Voxy's declared Sable incompatibility, locally. Python 3.11+."""
import hashlib
import copy
import collections
import warnings
import re
import sys
import tomllib
import zipfile
from pathlib import Path

META = 'META-INF/neoforge.mods.toml'
HEADER = re.compile(r'(?m)^[ \t]*\[\[[^\]\r\n]+\]\][ \t]*(?:\#[^\r\n]*)?\r?$')
SIGNATURE = re.compile(r'^META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)$', re.I)


def patch_metadata(raw: bytes) -> bytes:
    text = raw.decode('utf-8')
    original = tomllib.loads(text)
    if not any(mod.get('modId') == 'voxy' for mod in original.get('mods', [])):
        raise ValueError('This is not a NeoForge Voxy mod.')
    dependencies = original.get('dependencies', {}).get('voxy', [])
    conflicts = [d for d in dependencies if d.get('modId') == 'sable' and d.get('type') == 'incompatible']
    if len(conflicts) != 1:
        raise ValueError('Expected exactly one Voxy/Sable incompatible dependency.')
    headers = list(HEADER.finditer(text))
    candidates = []
    for index, match in enumerate(headers):
        if not re.fullmatch(r'\[\[\s*dependencies\.voxy\s*\]\]', match.group(0).strip()):
            continue
        end = headers[index + 1].start() if index + 1 < len(headers) else len(text)
        block = text[match.start():end]
        try:
            parsed = tomllib.loads(block).get('dependencies', {}).get('voxy', [])
        except tomllib.TOMLDecodeError as exc:
            raise ValueError('Unsupported metadata layout; refusing to patch.') from exc
        if len(parsed) == 1 and parsed[0] == conflicts[0]:
            candidates.append((match.start(), end))
    if len(candidates) != 1:
        raise ValueError('Could not safely identify dependency block.')
    start, end = candidates[0]
    edited = text[:start] + text[end:]
    expected = original.copy()
    expected['dependencies'] = original['dependencies'].copy()
    expected['dependencies']['voxy'] = [d for d in dependencies if d is not conflicts[0]]
    if tomllib.loads(edited) != expected:
        raise ValueError('Unexpected metadata change; refusing to patch.')
    return edited.encode('utf-8')


def patch(source: Path, dest: Path) -> None:
    if source.resolve() == dest.resolve() or dest.exists():
        raise ValueError('Output must be a new file different from the input.')
    with zipfile.ZipFile(source) as src:
        infos = src.infolist()
        names = [info.filename for info in infos]
        if names.count(META) != 1:
            raise ValueError(f'Expected one {META}, found {names.count(META)}.')
        bad = src.testzip()
        if bad is not None:
            raise ValueError(f'Corrupt archive entry: {bad}')
        duplicates = collections.defaultdict(list)
        for info in infos:
            duplicates[info.filename].append(info)
        # Preserve the original JAR index entries byte-for-byte even when they differ.
        # Other duplicate entries must match so class/resource resolution is not ambiguous.
        for name, entries in duplicates.items():
            if len(entries) > 1 and name != 'META-INF/INDEX.LIST':
                first = src.read(entries[0])
                if any(src.read(entry) != first for entry in entries[1:]):
                    raise ValueError(f'Duplicate entries have different contents: {name}')
        if any(SIGNATURE.fullmatch(n) for n in names):
            raise ValueError('Signed JAR: refusing to invalidate signatures.')
        replacement = patch_metadata(src.read(META))
        try:
            with zipfile.ZipFile(dest, 'x') as output:
                output.comment = src.comment
                with warnings.catch_warnings():
                    warnings.filterwarnings('ignore', message=r'Duplicate name:.*', category=UserWarning)
                    for info in infos:
                        output.writestr(copy.copy(info), replacement if info.filename == META else src.read(info))
            with zipfile.ZipFile(dest) as output:
                if output.testzip() is not None or output.namelist() != names:
                    raise ValueError('Output verification failed.')
                for input_info, output_info in zip(infos, output.infolist()):
                    if input_info.filename != META and src.read(input_info) != output.read(output_info):
                        raise ValueError('Unexpected modification: ' + input_info.filename)
        except BaseException:
            dest.unlink(missing_ok=True)
            raise
    print('Created:', dest)
    print('Input SHA-256:', hashlib.sha256(source.read_bytes()).hexdigest())
    print('Output SHA-256:', hashlib.sha256(dest.read_bytes()).hexdigest())
    print('Only the Sable incompatibility declaration was removed; compatibility is not assured.')


def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python patch_voxy_sable.py INPUT.jar OUTPUT.jar')
    try:
        patch(Path(sys.argv[1]), Path(sys.argv[2]))
    except (ValueError, OSError, UnicodeError, zipfile.BadZipFile, tomllib.TOMLDecodeError) as exc:
        raise SystemExit('Patch failed: ' + str(exc)) from exc

if __name__ == '__main__':
    main()
