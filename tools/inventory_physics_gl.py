#!/usr/bin/env python3
"""Inventory class-file OpenGL method references, without loading or executing mods.

Counts unique symbolic references per class, not dynamic calls or reachable code.
Only the Python standard library is needed.
"""
import argparse
import collections
import json
import struct
import zipfile


def refs(data):
    if data[:4] != b'\xca\xfe\xba\xbe': raise ValueError('not a class')
    pos = 8
    count, = struct.unpack_from('>H', data, pos); pos += 2
    cp = [None] * count
    i = 1
    while i < count:
        tag = data[pos]; pos += 1
        if tag == 1:
            size, = struct.unpack_from('>H', data, pos); pos += 2
            cp[i] = (tag, data[pos:pos+size].decode('utf-8', errors='replace')); pos += size
        elif tag in (3, 4): pos += 4
        elif tag in (5, 6): pos += 8; i += 1
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = (tag, struct.unpack_from('>H', data, pos)[0]); pos += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            cp[i] = (tag, *struct.unpack_from('>HH', data, pos)); pos += 4
        elif tag == 15: pos += 3
        else: raise ValueError(f'unknown constant pool tag {tag}')
        i += 1
    out = set()
    for entry in cp:
        if not entry or entry[0] not in (10, 11): continue
        owner = cp[cp[entry[1]][1]][1]
        if not owner.startswith('org/lwjgl/opengl/'): continue
        nt = cp[entry[2]]
        out.add((owner, cp[nt[1]][1], cp[nt[2]][1]))
    return sorted(out)


def inventory(path):
    classes = {}
    with zipfile.ZipFile(path) as z:
        if z.testzip() is not None: raise ValueError('corrupt archive')
        for info in z.infolist():
            if not info.filename.endswith('.class'): continue
            if info.filename in classes: raise ValueError('duplicate class ' + info.filename)
            methods = refs(z.read(info))
            if methods: classes[info.filename] = [dict(owner=o, name=n, descriptor=d) for o,n,d in methods]
    counts = collections.Counter(x['name'] for entries in classes.values() for x in entries)
    return {'note': 'Unique constant-pool method references per class; not reachability or call counts.',
            'class_count': len(classes), 'reference_count': sum(map(len, classes.values())),
            'method_names': dict(sorted(counts.items())), 'classes': dict(sorted(classes.items()))}

if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__); p.add_argument('archive'); p.add_argument('--output', required=True)
    args = p.parse_args()
    with open(args.output, 'x', encoding='utf-8') as f:
        json.dump(inventory(args.archive), f, ensure_ascii=False, indent=2); f.write('\n')
