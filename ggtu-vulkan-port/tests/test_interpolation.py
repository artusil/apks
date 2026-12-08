# SPDX-License-Identifier: GPL-3.0-only
import unittest
from reference import phases, interpolate_pixel


def row(*colors):
    return [list(colors)]


BLACK = (0., 0., 0., 1.)
WHITE = (1., 1., 1., 1.)
RED = (1., 0., 0., 1.)


class InterpolationTest(unittest.TestCase):
    def test_all_requested_multipliers(self):
        for multiplier in (2, 4, 8, 16):
            p = phases(multiplier)
            self.assertEqual(len(p), multiplier - 1)
            self.assertEqual(p, tuple(sorted(p)))
            self.assertTrue(all(0 < x < 1 for x in p))
        for invalid in (0, 1, 3, 6, 32):
            with self.assertRaises(ValueError):
                phases(invalid)

    def test_zero_motion_retains_world(self):
        img = row(BLACK, RED, BLACK)
        for t in phases(16):
            self.assertEqual(interpolate_pixel(img, img, img, (.5, .5), (0, 0, 1, 1), t), RED)

    def test_translation_reconstructs_intermediate_object(self):
        prev = row(BLACK, RED, BLACK, BLACK, BLACK)
        curr = row(BLACK, BLACK, BLACK, RED, BLACK)
        out = interpolate_pixel(prev, curr, curr, (.5, .5), (.4, 0, 1, 1), .5)
        self.assertAlmostEqual(out[0], 1.)
        self.assertAlmostEqual(out[1], 0.)

    def test_disagreement_uses_current_frame(self):
        out = interpolate_pixel(row(BLACK), row(WHITE), row(RED), (.5, .5), (0, 0, 1, 1), .5)
        self.assertEqual(out, RED)

    def test_ui_and_invalid_motion_use_current_full(self):
        for ui, motion in ((True, (0, 0, 1, 1)), (False, (0, 0, 1, 0)),
                           (False, (0, 0, 0, 1)), (False, (5, 0, 1, 1))):
            self.assertEqual(interpolate_pixel(row(BLACK), row(BLACK), row(RED), (.5, .5),
                                               motion, .5, ui=ui), RED)

    def test_out_of_bounds_does_not_wrap(self):
        self.assertEqual(interpolate_pixel(row(RED, BLACK), row(RED, BLACK), row(RED, BLACK),
                                           (.25, .5), (.5, 0, 1, 1), .5), RED)


if __name__ == '__main__':
    unittest.main()
