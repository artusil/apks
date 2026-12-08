#!/usr/bin/env python3
"""Audit a subset of source mixin injection calls against the exact Vulkan host bytecode.

Only literal target classes, method names and host/LWJGL/FastUtil @At references are checked.
It does not validate handler signatures, locals, Minecraft targets or GPU behavior.
Requires jawa==2.2.0. Run from the repository root.
"""
import zipfile,io,re,pathlib,json
from jawa.cf import ClassFile
errors = []
checked = 0
root=pathlib.Path('chimera-our-vulkan/src/main'); z=zipfile.ZipFile('release/vulkanmod-sable-entity-experimental.jar');mix=json.loads((root/'resources/chimera.mixins.json').read_text())
def annotation(s,start):
 i=s.index('(',start);depth=0;string=False;escape=False
 for j in range(i,len(s)):
  c=s[j]
  if string:
   if escape:escape=False
   elif c=='\\':escape=True
   elif c=='"':string=False
  elif c=='"': string=True
  elif c=='(':depth+=1
  elif c==')':
   depth-=1
   if depth==0:return s[i+1:j]
 return ''
for entry in mix['client']:
 p=root/'java/net/chimera/mixin'/f'{entry}.java';s=p.read_text(); mixin=re.search(r'@Mixin\s*\(([^)]*)\)',s,re.S)
 if not mixin:continue
 a=mixin.group(1); names=re.findall(r'targets\s*=\s*"([^"]+)',a);cls=re.search(r'(?:value\s*=\s*)?([\w.]+)\.class',a)
 if cls:
  imp=re.search(r'import\s+([\w.]*\.'+re.escape(cls.group(1))+r');',s)
  if imp:names.append(imp.group(1))
 for n in names:
  path=n.replace('.','/')+'.class'
  if path not in z.namelist():continue
  checked += 1
  c=ClassFile(io.BytesIO(z.read(path))); byname={}
  for method in c.methods:
   refs=[]
   if method.code:
    for ins in method.code.disassemble():
     if not ins.operands or not hasattr(ins.operands[0],'op_type') or ins.operands[0].op_type.name!='CONSTANT_INDEX':continue
     v=c.constants.get(ins.operands[0].value)
     if hasattr(v,'class_') and hasattr(v,'name_and_type'):
      refs.extend(['L'+v.class_.name.value+';'+v.name_and_type.name.value+v.name_and_type.descriptor.value,'L'+v.class_.name.value+';'+v.name_and_type.name.value+':'+v.name_and_type.descriptor.value])
   byname.setdefault(method.name.value,[]).extend(refs)
  for ma in re.finditer(r'@(?:Inject|Redirect|ModifyArg|ModifyVariable|ModifyConstant|ModifyExpressionValue|WrapOperation|WrapMethod|WrapWithCondition|ModifyReturnValue)\s*\(',s):
   text=annotation(s,ma.start());mm=re.search(r'method\s*=\s*(\{[^}]+\}|(?:"[^"]*"\s*(?:\+\s*)?)+)',text,re.S)
   if not mm:continue
   expr=mm.group(1);strings=re.findall(r'"([^"]*)"',expr);methods=strings if expr.startswith('{') else [''.join(strings)];methods=[x.split('(')[0] for x in methods]
   targets=[]
   for mt in re.finditer(r'target\s*=\s*((?:"[^"\n]*"\s*(?:\+\s*)?)+)',text):
    targets.append(''.join(re.findall(r'"([^"\n]*)"',mt.group(1))))
   for method in methods:
    if method not in byname: errors.append(f'{entry}: method not found: {n}.{method}'); continue
   for t in targets:
    if t.startswith(('Lnet/vulkanmod/','Lorg/lwjgl/','Lit/unimi/')):
     count=sum(byname.get(m,[]).count(t) for m in methods)
     req=re.search(r'require\s*=\s*(\d+)',text);mincount=int(req.group(1)) if req else 1
     if count<mincount: errors.append(f'{entry}: target {t} occurs {count} times in {methods}; require {mincount}')

print(f"Audited {checked} literal host mixin targets; {len(errors)} discrepancies")
for error in errors:
 print(error)
if errors:
 raise SystemExit(1)
