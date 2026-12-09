#!/usr/bin/env python3
"""Disable only Veil's GL vertex-buffer debug naming, preserving its interface.

An experimental startup workaround, not a Vulkan port of Veil.
"""
import io, os, struct, sys, tempfile, zipfile
from pathlib import Path
from patch_sable_veil_vertex import sha, u2, u4

EXPECTED = '08e15d3ffef25adf2519c7e125099c0a9df27294192324114a5333c7bacb64c1'
NESTED = 'META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar'
CLASS = 'foundry/veil/mixin/debug/client/DebugVertexBufferMixin.class'
CLASS_SHA = '57a94d5d3ddb0fdbc9aaa6a756fd1c18999fbd95e95f90198fc1c45ca61641fb'

def patch_class(data):
    if sha(data) != CLASS_SHA or data[:4] != b'\xca\xfe\xba\xbe': raise ValueError('Unexpected class')
    count = u2(data,8); cp = {}; p = 10; i = 1
    while i < count:
        tag = data[p]; p += 1
        if tag == 1:
            length = u2(data,p); p += 2
            cp[i] = data[p:p+length].decode('utf-8',errors='replace'); p += length
        elif tag in (3,4,9,10,11,12,17,18): p += 4
        elif tag in (5,6): p += 8; i += 1
        elif tag in (7,8,16,19,20): p += 2
        elif tag == 15: p += 3
        else: raise ValueError('Unknown class constant')
        i += 1
    p += 6; p += 2 + 2*u2(data,p)
    fields = u2(data,p); p += 2
    def skip_member(pos):
        n=u2(data,pos+6); pos+=8
        for _ in range(n): pos += 6+u4(data,pos+2)
        return pos
    for _ in range(fields): p=skip_member(p)
    methods = u2(data,p); p += 2; replacements=[]
    for _ in range(methods):
        name=cp[u2(data,p+2)]; desc=cp[u2(data,p+4)]; count=u2(data,p+6); p+=8
        for _ in range(count):
            start=p; attr=cp[u2(data,p)]; length=u4(data,p+2); p+=6+length
            if name=='veil$setName' and desc=='(Ljava/lang/String;)V' and attr=='Code':
                # max_stack=0, max_locals=2, one return instruction, no handlers or nested attributes.
                code=struct.pack('>HHI',0,2,1)+b'\xb1'+struct.pack('>HH',0,0)
                replacements.append((start,p,data[start:start+2]+struct.pack('>I',len(code))+code))
    if len(replacements)!=1: raise ValueError('Expected exactly one Code attribute')
    a,b,replacement=replacements[0]
    return data[:a]+replacement+data[b:]

def replace_zip(data, name, replacement):
    out=io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as source:
        if source.namelist().count(name)!=1: raise ValueError('Unexpected archive')
        with zipfile.ZipFile(out,'w') as target:
            for info in source.infolist(): target.writestr(info,replacement if info.filename==name else source.read(info))
    return out.getvalue()

def main():
    if len(sys.argv)!=3: raise SystemExit('Usage: patch_sable_veil_vertex_label.py v9.jar output.jar')
    src,dest=map(Path,sys.argv[1:]); data=src.read_bytes()
    if sha(data)!=EXPECTED or dest.exists() or dest.resolve()==src.resolve(): raise SystemExit('Wrong source or output')
    with zipfile.ZipFile(io.BytesIO(data)) as outer: nested=outer.read(NESTED)
    with zipfile.ZipFile(io.BytesIO(nested)) as veil: patched=patch_class(veil.read(CLASS))
    result=replace_zip(data,NESTED,replace_zip(nested,CLASS,patched))
    dest.parent.mkdir(parents=True,exist_ok=True)
    with open(dest,'xb') as out: out.write(result)
    print('Created',dest,'SHA-256',sha(result))

if __name__=='__main__': main()
