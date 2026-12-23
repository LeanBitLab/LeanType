// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import kotlin.test.Test
import kotlin.test.assertEquals

class FloatingKeyboardWidthTest {
    @Test fun `the limits are never an empty range`() {
        assertEquals(577..1026, FloatingKeyboardManager.widthLimits(1080, 2.625f, false))
        // a display narrower than 220 dp crashed the keyboard
        assertEquals(427..427, FloatingKeyboardManager.widthLimits(450, 2.625f, false))
    }
}
