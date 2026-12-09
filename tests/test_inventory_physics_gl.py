import importlib.util
from pathlib import Path
import unittest
root = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('inventory_physics_gl', root / 'tools/inventory_physics_gl.py')
m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m)

class InventoryTest(unittest.TestCase):
    def test_bad_magic(self):
        with self.assertRaises(ValueError): m.refs(b'no class')
    def test_actual_archive(self):
        path = root / 'physics-analysis.zip'
        if not path.exists(): self.skipTest('user archive not available')
        result = m.inventory(path)
        self.assertGreaterEqual(result['class_count'], 20)
        refs = result['classes']['net/diebuddies/opengl/Texture.class']
        self.assertTrue(any(x['name'] == 'glGetInteger' and x['descriptor'] == '(I)I' for x in refs))
        self.assertIn('net/diebuddies/render/OceanRenderer.class', result['classes'])

if __name__ == '__main__': unittest.main()
