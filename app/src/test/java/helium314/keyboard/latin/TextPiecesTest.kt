// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.ai.TextPieces
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextPiecesTest {
    private fun forModel(text: String, max: Int, perLine: Boolean): List<String> {
        val pieces = TextPieces.split(text, max, perLine)
        assertEquals(text, pieces.joinToString("") { it.text }) // nothing lost or added
        return pieces.filter { it.forModel }.map { it.text }
    }

    @Test fun `each line is a piece without its list marker`() {
        val text = "rdtube\n- the first point\n  2) the second one  \n\n---\n123\n"
        assertEquals(listOf("rdtube", "the first point", "the second one"), forModel(text, 100, true))
    }

    @Test fun `long lines are split after sentences, else at spaces, else anywhere`() {
        assertEquals(listOf("One two three.", "Four five six."), forModel("One two three. Four five six.", 20, true))
        assertEquals(listOf("one two", "three four"), forModel("one two three four", 11, true))
        assertEquals(listOf("abcde", "fghij", "k"), forModel("abcdefghijk", 5, true))
        assertTrue(forModel("這是一個很長的句子。這是另一個句子。", 40, true).all { TextPieces.cost(it) <= 40 })
    }

    @Test fun `without per line, lines stay together as far as they fit`() {
        assertEquals(listOf("a short text\nof two lines"), forModel("a short text\nof two lines", 100, false))
        assertEquals(listOf("first line\nsecond line", "third line"), forModel("first line\nsecond line\n\nthird line", 25, false))
        val long = (1..200).joinToString(" ") { "Sentence number $it." }
        assertTrue(forModel(long, 300, false).all { TextPieces.cost(it) <= 300 })
    }
}
