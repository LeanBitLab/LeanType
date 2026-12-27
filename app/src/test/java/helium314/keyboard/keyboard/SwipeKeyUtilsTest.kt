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

    @Test fun allSparseTablesResolveAgainstTheirOwnDefinedSlots() {
        val directions = SwipeDirection.entries
        for (mask in 1..255) {
            val enabled = directions.filter { mask and (1 shl it.ordinal) != 0 }
            val keys = assertNotNull(SwipeKeys.parse(enabled.map { "!swipe_${it.name}!a" }, false, Locale.ROOT))
            for (d in directions) {
                val target = keys.resolve(d)
                assertNotNull(keys[target])
                assertEquals(target, keys.resolve(target))
                val distance = { i: SwipeDirection -> minOf((i.ordinal - d.ordinal) and 7, (d.ordinal - i.ordinal) and 7) }
                assertEquals(enabled.minOf(distance), distance(target))
            }
        }
    }

    @Test fun casingTextAndNamedActionsFollowPopupRules() {
        val slots = assertNotNull(SwipeKeys.parse(listOf(
            "!swipe_n!x", "!swipe_N!i", "!swipe_e!_|!code/key_undo", "!swipe_w!abc", "!swipe_s!_|!code/key_unspecified"
        ), true, Locale.forLanguageTag("tr")))
        assertEquals(KeyCode.NOT_SPECIFIED, slots[SwipeDirection.S]?.code)
        assertEquals('İ'.code, slots[SwipeDirection.N]?.code)
        assertEquals(KeyCode.UNDO, slots[SwipeDirection.E]?.code)
        assertNull(slots[SwipeDirection.E]?.label)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, slots[SwipeDirection.W]?.code)
        assertNotNull(slots[SwipeDirection.W]?.outputText)
        assertNull(SwipeKeys.parse(listOf("!swipe_nope!x", "!swipe_n", "á"), false, Locale.ROOT))
    }

    @Test fun simultaneousFlicksKeepIndependentDirectionsUntilRelease() {
        val keys = assertNotNull(SwipeKeys.parse(listOf("!swipe_n!a", "!swipe_e!b"), false, Locale.ROOT))
        val left = KeyFlick()
        val right = KeyFlick()
        left.update(keys, 9, 0, 10)
        assertNull(left.direction)
        left.update(keys, 10, 0, 10)
        right.update(keys, 0, -11, 10)
        left.update(keys, 0, -1, 10)
        assertEquals(SwipeDirection.E, left.direction)
        left.reset()
        assertNull(left.direction)
        assertEquals(SwipeDirection.N, right.direction)
    }
}
