// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SwipeKeyUtilsTest {
    @Test fun resolvesAllEightOctants() {
        val points = listOf(0 to -10, 6 to -7, 10 to 0, 6 to 7, 0 to 10, -6 to 7, -10 to 0, -6 to -7)
        assertEquals(SwipeDirection.entries, points.map { (x, y) -> SwipeDirection.fromMovement(x, y) })
    }

    @Test fun extremeCoordinateDeltasRetainTheirDirection() {
        assertEquals(SwipeDirection.NW, SwipeDirection.fromMovement(Int.MIN_VALUE, Int.MIN_VALUE))
        assertEquals(SwipeDirection.W, SwipeDirection.fromMovement(Int.MIN_VALUE, 1))
    }

    @Test fun missingSlotsSnapButEmptySlotsConsumeTheDirection() {
        val slots = assertNotNull(SwipeKeys.parse(listOf("!swipe_n!a", "!swipe_e!", "!swipe_s!b"), false, Locale.ROOT))
        assertEquals(SwipeDirection.E, slots.resolve(SwipeDirection.E))
        assertEquals(KeyCode.NOT_SPECIFIED, slots[SwipeDirection.E]?.code)
        assertNull(slots[SwipeDirection.E]?.label)
        assertNull(slots[SwipeDirection.E]?.icon)
        assertEquals(SwipeDirection.E, slots.resolve(SwipeDirection.NE))
        assertEquals(SwipeDirection.S, slots.resolve(SwipeDirection.SW))
        assertEquals(SwipeDirection.N, slots.resolve(SwipeDirection.NW))
    }
}
