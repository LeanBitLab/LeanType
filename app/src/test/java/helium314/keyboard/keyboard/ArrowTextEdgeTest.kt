// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArrowTextEdgeTest {
    private fun leaves(code: Int, before: String?, after: String?, rtlKeyboard: Boolean = false) =
        KeyboardActionListenerImpl.leavesText(code, before, after, rtlKeyboard)

    @Test fun stopsAtTheEdges() {
        assertTrue(leaves(KeyCode.ARROW_UP, "", "abc"))
        assertTrue(leaves(KeyCode.ARROW_LEFT, "", "abc"))
        assertTrue(leaves(KeyCode.ARROW_RIGHT, "abc", ""))
        assertTrue(leaves(KeyCode.ARROW_DOWN, "abc", ""))
        assertFalse(leaves(KeyCode.ARROW_LEFT, "abc", ""))
        assertFalse(leaves(KeyCode.ARROW_RIGHT, "ab", "c"))
    }

    @Test fun keepsTheArrowInAnEmptyOrSilentEditor() {
        assertFalse(leaves(KeyCode.ARROW_UP, "", ""))
        assertFalse(leaves(KeyCode.ARROW_UP, null, null))
    }

    @Test fun leftAndRightFollowTheTextDirection() {
        assertTrue(leaves(KeyCode.ARROW_RIGHT, "", "אב")) // Hebrew: right goes back
        assertTrue(leaves(KeyCode.ARROW_LEFT, "אב", ""))
        assertFalse(leaves(KeyCode.ARROW_LEFT, "abc", "", rtlKeyboard = true)) // Latin text, RTL keyboard
    }
}
