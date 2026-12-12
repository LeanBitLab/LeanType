// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.suggestions.SuggestionStripLayoutHelper.Companion.autoSuggestionCount
import kotlin.test.Test
import kotlin.test.assertEquals

class AutoSuggestionCountTest {
    @Test fun `highest odd count that fits, or a single word`() {
        assertEquals(7, autoSuggestionCount(8, 18) { true })
        assertEquals(5, autoSuggestionCount(6, 18) { true })
        assertEquals(3, autoSuggestionCount(6, 18) { it <= 4 })
        assertEquals(1, autoSuggestionCount(6, 18) { false })
        assertEquals(3, autoSuggestionCount(8, 2) { true }) // no empty slots beyond what the words need
        assertEquals(1, autoSuggestionCount(2, 18) { true })
    }
}
