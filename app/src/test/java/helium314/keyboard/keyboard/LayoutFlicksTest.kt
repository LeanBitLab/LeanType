// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LayoutFlicksTest {
    @Test fun resolvesAllEightOctants() {
        val points = listOf(0 to -10, 6 to -7, 10 to 0, 6 to 7, 0 to 10, -6 to 7, -10 to 0, -6 to -7)
        assertEquals(FlickDirection.entries, points.map { (x, y) -> FlickDirection.fromMovement(x, y) })
    }

    @Test fun extremeCoordinateDeltasRetainTheirDirection() {
        assertEquals(FlickDirection.NW, FlickDirection.fromMovement(Int.MIN_VALUE, Int.MIN_VALUE))
        assertEquals(FlickDirection.W, FlickDirection.fromMovement(Int.MIN_VALUE, 1))
    }

    @Test fun missingSlotsSnapButEmptySlotsConsumeTheDirection() {
        val slots = LayoutFlicks(FlickDirection.entries.map {
            when (it) {
                FlickDirection.N, FlickDirection.S -> KeyFlick("a", null, 97, null)
                FlickDirection.E -> KeyFlick(null, null, KeyCode.NOT_SPECIFIED, null)
                else -> null
            }
        })
        assertEquals(FlickDirection.E, slots.resolve(FlickDirection.E))
        assertEquals(KeyCode.NOT_SPECIFIED, slots[FlickDirection.E.ordinal]?.code)
        assertNull(slots[FlickDirection.E.ordinal]?.label)
        assertNull(slots[FlickDirection.E.ordinal]?.icon)
        assertEquals(FlickDirection.E, slots.resolve(FlickDirection.NE))
        assertEquals(FlickDirection.S, slots.resolve(FlickDirection.SW))
        assertEquals(FlickDirection.N, slots.resolve(FlickDirection.NW))
    }

    @Test fun allSparseTablesResolveAgainstTheirOwnDefinedSlots() {
        val directions = FlickDirection.entries
        for (mask in 1..255) {
            val enabled = directions.filter { mask and (1 shl it.ordinal) != 0 }
            val keys = LayoutFlicks(directions.map { if (it in enabled) KeyFlick("a", null, 97, null) else null })
            for (d in directions) {
                val target = keys.resolve(d)
                assertNotNull(keys[target.ordinal])
                assertEquals(target, keys.resolve(target))
                val distance = { i: FlickDirection -> minOf((i.ordinal - d.ordinal) and 7, (d.ordinal - i.ordinal) and 7) }
                assertEquals(enabled.minOf(distance), distance(target))
            }
        }
    }
}
