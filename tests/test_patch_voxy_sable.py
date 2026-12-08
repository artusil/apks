import importlib.util
import tempfile
import unittest
import warnings
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location('patch_voxy_sable', Path(__file__).resolve().parents[1] / 'tools/patch_voxy_sable.py')
patcher = importlib.util.module_from_spec(spec)
spec.loader.exec_module(patcher)
META = b'''modLoader="javafml"\n[[mods]]\nmodId="voxy"\nversion="0.2.17"\n[[dependencies.voxy]]\nmodId="sodium"\ntype="optional"\n[[dependencies.voxy]]\nmodId="sable"\ntype="incompatible"\nreason="Difficult to diagnose slowdowns"\nversionRange="[0,)"\nordering="NONE"\nside="BOTH"\n[[mixins]]\nconfig="test.mixins.json"\n'''

class PatchTest(unittest.TestCase):
    def test_only_conflict_removed(self):
        original = patcher.tomllib.loads(META.decode())
        result = patcher.tomllib.loads(patcher.patch_metadata(META).decode())
        self.assertEqual(result['dependencies']['voxy'], [original['dependencies']['voxy'][0]])
        self.assertEqual(result['mixins'], original['mixins'])
        self.assertEqual(result['mods'], original['mods'])

    def test_reject_bad_or_duplicate(self):
        with self.assertRaises(ValueError): patcher.patch_metadata(META.replace(b'modId="sable"', b'modId="other"'))
        with self.assertRaises(ValueError): patcher.patch_metadata(META.replace(b'[[mixins]]', b'[[dependencies.voxy]]\nmodId="sable"\ntype="incompatible"\n[[mixins]]'))

    def test_archive_and_no_overwrite(self):
        with tempfile.TemporaryDirectory() as d:
            source, result = Path(d)/'in.jar', Path(d)/'out.jar'
            with zipfile.ZipFile(source, 'w') as z:
                z.writestr(patcher.META, META)
                z.writestr('test.class', b'unchanged')
            patcher.patch(source, result)
            with zipfile.ZipFile(result) as z: self.assertEqual(z.read('test.class'), b'unchanged')
            with self.assertRaises(ValueError): patcher.patch(source, result)

    def test_duplicate_entries(self):
        with tempfile.TemporaryDirectory() as d:
            source, result = Path(d)/'in.jar', Path(d)/'out.jar'
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                with zipfile.ZipFile(source, 'w') as z:
                    z.writestr(patcher.META, META)
                    z.writestr('folder/', b'')
                    z.writestr('folder/', b'')
                    z.writestr('same.class', b'bytes')
                    z.writestr('same.class', b'bytes')
            patcher.patch(source, result)
            with zipfile.ZipFile(result) as z:
                self.assertEqual(z.namelist().count('folder/'), 2)
                self.assertEqual(z.namelist().count('same.class'), 2)

    def test_distinct_index_entries_preserved_in_order(self):
        with tempfile.TemporaryDirectory() as d:
            source, result = Path(d)/'in.jar', Path(d)/'out.jar'
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                with zipfile.ZipFile(source, 'w') as z:
                    z.writestr(patcher.META, META)
                    z.writestr('META-INF/INDEX.LIST', b'index one')
                    z.writestr('META-INF/INDEX.LIST', b'index two')
            patcher.patch(source, result)
            with zipfile.ZipFile(result) as z:
                entries = [i for i in z.infolist() if i.filename == 'META-INF/INDEX.LIST']
                self.assertEqual([z.read(i) for i in entries], [b'index one', b'index two'])

    def test_reject_different_duplicate_files(self):
        with tempfile.TemporaryDirectory() as d:
            source, result = Path(d)/'in.jar', Path(d)/'out.jar'
            with warnings.catch_warnings():
                warnings.simplefilter('ignore', UserWarning)
                with zipfile.ZipFile(source, 'w') as z:
                    z.writestr(patcher.META, META)
                    z.writestr('same.class', b'one')
                    z.writestr('same.class', b'two')
            with self.assertRaisesRegex(ValueError, 'same.class'):
                patcher.patch(source, result)
            self.assertFalse(result.exists())

    def test_reject_signed_archive(self):
        with tempfile.TemporaryDirectory() as d:
            source, result = Path(d)/'in.jar', Path(d)/'out.jar'
            with zipfile.ZipFile(source, 'w') as z:
                z.writestr(patcher.META, META)
                z.writestr('META-INF/TEST.SF', b'signature')
            with self.assertRaises(ValueError): patcher.patch(source, result)
            self.assertFalse(result.exists())

if __name__ == '__main__': unittest.main()
