// SPDX-License-Identifier: LGPL-3.0-only
package net.chimera.render.vertex;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SeparateAoColorTest {
    @Test
    void argbKeepsTintAndClampsBrightnessInAlpha() {
        assertEquals(0x7f123456, SeparateAoColor.argb(0xff123456, 0.5f));
        assertEquals(0xff123456, SeparateAoColor.argb(0x00123456, 4.0f));
        assertEquals(0x00123456, SeparateAoColor.argb(0xff123456, -1.0f));
    }
}
