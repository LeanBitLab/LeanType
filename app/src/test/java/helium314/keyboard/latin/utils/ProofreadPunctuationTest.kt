// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import kotlin.test.Test
import kotlin.test.assertEquals

class ProofreadPunctuationTest {
    private fun clean(result: String, original: String = "plain text") = ProofreadPunctuation.removeAdded(original, result)

    @Test fun addedSemicolonsAndDashesBecomeCommas() {
        assertEquals("I came, I saw, I left", clean("I came; I saw — I left"))
        assertEquals("wait, what", clean("wait—what"))
        assertEquals("first,\nsecond", clean("first;\nsecond"))
        assertEquals("he said \"no\", then left", clean("he said \"no\"—then left"))
    }

    @Test fun charactersOfTheWriterStay() {
        assertEquals("a; b, c", clean("a; b — c", original = "a; b c"))
        assertEquals("a, b — c", clean("a; b — c", original = "a b — c"))
    }

    @Test fun otherUsesStay() {
        listOf("see you ;)", "a&amp;b", "end;", "— a list item", "so?—yes", "他说——好", "pages 3–5", "Τι κάνεις; Καλά")
            .forEach { assertEquals(it, clean(it)) }
    }
}
