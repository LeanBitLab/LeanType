// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecentEnginesTest {
    private val destroyed = mutableListOf<Int>()
    private val engines = RecentEngines<Int>(2) { destroyed.add(it) }

    @Test fun dropsTheLeastRecentlyUsed() {
        engines.put("en", 1)
        engines.put("de", 2)
        engines.use("en")
        engines.put("fr", 3)
        assertEquals(listOf(2), destroyed)
        assertNull(engines["de"])
        assertEquals(1, engines["en"])
    }

    @Test fun destroysReplacedAndCleared() {
        engines.put("en", 1)
        engines.put("en", 2)
        engines.put("de", 3)
        engines.clear()
        assertEquals(listOf(1, 2, 3), destroyed)
        assertNull(engines["en"])
    }
}
