#!/usr/bin/env python3
"""Build v6 using JDK ASM; fail closed for any unexpected input."""
import hashlib, pathlib, subprocess, tempfile, zipfile
root = pathlib.Path(__file__).resolve().parent.parent
src = root / 'release/sable-vulkan-v5-cull-experimental.jar'
out = root / 'release/sable-vulkan-v6-render-experimental.jar'
sha = '05e2d9df6008f3c14c1d90d7bb88653a37f3516ce7b48d92a775297d1b5b9958'
entry = 'dev/ryanhcode/sable/mixin/sublevel_render/impl/vanilla/LevelRendererMixin.class'
if hashlib.sha256(src.read_bytes()).hexdigest() != sha: raise SystemExit('unexpected v5 hash')
flag = '--add-exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
with tempfile.TemporaryDirectory() as d:
    tmp = pathlib.Path(d)
    subprocess.run(['javac', flag, '-d', d, str(root / 'sable-vulkan-adapter/PatchSable.java')], check=True)
    with zipfile.ZipFile(src) as z:
        assert z.testzip() is None and z.namelist().count(entry) == 1
        (tmp/'in.class').write_bytes(z.read(entry))
        subprocess.run(['java', flag, '-cp', d, 'PatchSable', str(tmp/'in.class'), str(tmp/'out.class')], check=True)
        with zipfile.ZipFile(tmp/'out.jar', 'w') as w:
            for info in z.infolist(): w.writestr(info, (tmp/'out.class').read_bytes() if info.filename == entry else z.read(info))
    with zipfile.ZipFile(src) as before, zipfile.ZipFile(tmp/'out.jar') as after:
        assert after.testzip() is None and before.namelist() == after.namelist()
        for info in before.infolist():
            if info.filename != entry: assert before.read(info) == after.read(info.filename)
    out.write_bytes((tmp/'out.jar').read_bytes())
print(hashlib.sha256(out.read_bytes()).hexdigest(), out.name)
