import importlib.util
import tempfile
import unittest
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location('voxy_iris_patch', Path(__file__).resolve().parents[1] / 'tools/patch_voxy_iris_mixin.py')
p = importlib.util.module_from_spec(spec)
spec.loader.exec_module(p)
META = b'[[mods]]\nmodId="voxy"\nversion="0.2.17-beta"\n'
CONFIG = b'{\n "package": "me.cortex.voxy.client.mixin",\n "client": [\n  "iris.MixinLevelRenderer",\n  "minecraft.MixinLevelRenderer"\n ]\n}\n'

class TestPatch(unittest.TestCase):
    def make(self, path, config=CONFIG, meta=META):
        with zipfile.ZipFile(path, 'w') as z:
            z.writestr(p.META, meta)
            z.writestr(p.CONFIG, config)
            z.writestr('code.class', b'untouched')

    def test_minimal_edit(self):
        with tempfile.TemporaryDirectory() as d:
            a, b = Path(d)/'a.jar', Path(d)/'b.jar'
            self.make(a); p.patch(a, b)
            with zipfile.ZipFile(b) as z:
                self.assertEqual(z.read(p.CONFIG), CONFIG.replace(b'  "iris.MixinLevelRenderer",\n', b''))
                self.assertEqual(z.read('code.class'), b'untouched')
                self.assertEqual(z.read(p.META), META)
            with self.assertRaises(ValueError): p.patch(a, b)

    def test_unexpected_or_already_patched(self):
        with tempfile.TemporaryDirectory() as d:
            a, b = Path(d)/'a.jar', Path(d)/'b.jar'
            self.make(a, CONFIG.replace(b'iris.MixinLevelRenderer', b'other'))
            with self.assertRaises(ValueError): p.patch(a, b)
            self.assertFalse(b.exists())

    def test_wrong_version(self):
        with tempfile.TemporaryDirectory() as d:
            a, b = Path(d)/'a.jar', Path(d)/'b.jar'
            self.make(a, meta=META.replace(b'0.2.17', b'0.2.16'))
            with self.assertRaises(ValueError): p.patch(a, b)

if __name__ == '__main__': unittest.main()
