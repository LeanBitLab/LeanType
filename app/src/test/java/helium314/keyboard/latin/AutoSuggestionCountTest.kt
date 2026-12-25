// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.suggestions.SuggestionStripLayoutHelper.Companion.autoSuggestionCount
import helium314.keyboard.latin.suggestions.SuggestionStripLayoutHelper.Companion.weightsByTextWidth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoSuggestionCountTest {
    @Test fun `highest odd count that fits, or a single word`() {
        assertEquals(7, autoSuggestionCount(8, 18) { true })
        assertEquals(5, autoSuggestionCount(6, 18) { true })
        assertEquals(3, autoSuggestionCount(6, 18) { it <= 4 })
        assertEquals(1, autoSuggestionCount(6, 18) { false })
        assertEquals(3, autoSuggestionCount(8, 2) { true }) // no empty slots beyond what the words need
        assertEquals(1, autoSuggestionCount(2, 18) { true })
    }

    @Test fun `long words take room from short ones, but none is cut`() {
        val texts = listOf(100, 300, 90)
        val weights = assertNotNull(weightsByTextWidth(texts, 400, 60))
        assertEquals(1f, weights.sum(), 0.001f)
        texts.zip(weights).forEach { (text, weight) -> assertTrue((400 * weight).toInt() >= text * 0.7f) }
        assertTrue((400 * assertNotNull(weightsByTextWidth(listOf(20, 300), 400, 60))[0]).toInt() >= 60) // can still be tapped
        assertNull(weightsByTextWidth(listOf(300, 300, 300), 400, 60))
        assertNull(weightsByTextWidth(listOf(10, 10), 0, 60))
    }
}
