import importlib.util
import io
import json
from pathlib import Path
import unittest
import zipfile

root = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('patch', root / 'tools/patch_sable_veil_pipeline.py')
p = importlib.util.module_from_spec(spec)
spec.loader.exec_module(p)

class VeilPatchTests(unittest.TestCase):
    def archive(self, config):
        out = io.BytesIO()
        with zipfile.ZipFile(out, 'w') as z:
            z.writestr(p.CONFIG, json.dumps(config))
            z.writestr('other', b'unchanged')
        return out.getvalue()
    def test_removes_only_named_mixin(self):
        config = {'package': 'foundry.veil.mixin.pipeline', 'client': ['client.Other', p.TARGET], 'required': True}
        with zipfile.ZipFile(io.BytesIO(p.patch_veil(self.archive(config)))) as z:
            result = json.loads(z.read(p.CONFIG))
            self.assertEqual(result['client'], ['client.Other'])
            self.assertTrue(result['required'])
            self.assertEqual(z.read('other'), b'unchanged')
    def test_rejects_missing_or_duplicate(self):
        for arr in [[], [p.TARGET, p.TARGET]]:
            with self.assertRaises(ValueError):
                p.patch_veil(self.archive({'package': 'foundry.veil.mixin.pipeline', 'client': arr}))
    def test_rejects_wrong_package(self):
        with self.assertRaises(ValueError):
            p.patch_veil(self.archive({'package': 'wrong', 'client': [p.TARGET]}))

if __name__ == '__main__': unittest.main()
