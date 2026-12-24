// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortWordGuardTest {
    @Test fun apostropheReplacementRequiresSwipeProximityAndConfidence() {
        val swipe = { first: Char, second: Char -> first == 'f' && second == '\'' }
        val noNeighbor = { _: Char, _: Char -> false }
        assertTrue(ShortWordGuard.isTypingSlip("ifm", "I'm", noNeighbor, swipe) { 0.25f })
        assertFalse(ShortWordGuard.isTypingSlip("ifm", "I'm", noNeighbor) { 0.25f })
        assertFalse(ShortWordGuard.isTypingSlip("ifm", "I'm", noNeighbor, swipe) { 0.10f })
        assertFalse(ShortWordGuard.isTypingSlip("ifx", "I'm", noNeighbor, swipe) { 0.25f })
    }

    @Test
    fun swappedNeighborsAreFound() {
        for ((typed, word) in listOf("dsa" to "das", "ihc" to "ich", "dei" to "die", "nud" to "und", "teh" to "the",
                "adn" to "and", "Dsa" to "Das", "IHC" to "ich", "eni" to "ein")) {
            assertTrue("$typed -> $word", ShortWordGuard.isSwapOfNeighbors(typed, word))
        }
    }

    @Test
    fun otherDifferencesAreNoSwap() {
        assertFalse(ShortWordGuard.isSwapOfNeighbors("das", "das")) // same word
        assertFalse(ShortWordGuard.isSwapOfNeighbors("dsa", "sad")) // not neighbors
        assertFalse(ShortWordGuard.isSwapOfNeighbors("das", "dar")) // a different letter
        assertFalse(ShortWordGuard.isSwapOfNeighbors("db", "bd")) // only 3 letters
        assertFalse(ShortWordGuard.isSwapOfNeighbors("ders", "dres")) // only 3 letters
        assertFalse(ShortWordGuard.isSwapOfNeighbors("a1b", "1ab")) // only letters
        assertFalse(ShortWordGuard.isSwapOfNeighbors("abc", "bca"))
    }

    private val neighbors = setOf("re", "ty", "io", "df", "mn")
    private fun areNeighbors(a: Char, b: Char) = "$a$b" in neighbors || "$b$a" in neighbors

    @Test
    fun neighborKeySlipNeedsConfidentSuggestion() {
        fun isSlip(typed: String, word: String, score: Float) =
            ShortWordGuard.isTypingSlip(typed, word, ::areNeighbors) { score }
        // measured on a device with the English dictionary
        assertTrue(isSlip("hry", "hey", 0.211f))
        assertTrue(isSlip("Yhe", "the", 0.381f))
        assertFalse(isSlip("omg", "IMG", 0.105f))
        assertFalse(isSlip("idk", "IFK", 0.130f)) // too weak, even where d and f are neighbors
        assertFalse(isSlip("lol", "Lil", 0.123f))
        assertFalse(isSlip("thx", "the", 0.199f)) // confident enough, but x and e are not neighbors
    }

    @Test
    fun neighborKeySlipIsOneReplacedLetterInThreeLetterWords() {
        assertTrue(ShortWordGuard.isNeighborKeySlip("hry", "hey", ::areNeighbors))
        assertFalse(ShortWordGuard.isNeighborKeySlip("hay", "hey", ::areNeighbors)) // not neighbors
        assertFalse(ShortWordGuard.isNeighborKeySlip("hrt", "hey", ::areNeighbors)) // two letters differ
        assertFalse(ShortWordGuard.isNeighborKeySlip("hr", "he", ::areNeighbors)) // two letter words without digit stay
        assertTrue(ShortWordGuard.isNeighborKeySlip("i5", "it") { a, b -> a == '5' && b == 't' })
        assertFalse(ShortWordGuard.isNeighborKeySlip("5", "t") { _, _ -> true }) // single digit stays
        assertFalse(ShortWordGuard.isNeighborKeySlip("hr1", "he1", ::areNeighbors)) // digits in the word stay
        assertTrue(ShortWordGuard.isNeighborKeySlip("th3", "the") { a, b -> a == '3' && b == 'e' })
        assertFalse(ShortWordGuard.isNeighborKeySlip("t3e", "the") { a, b -> a == '3' && b == 'e' })
        assertFalse(ShortWordGuard.isNeighborKeySlip("hey", "hey", ::areNeighbors))
    }

    @Test
    fun neighborPositionsIncludeStaggeredRows() {
        fun near(dxInKeys: Float, rows: Int) =
            ShortWordGuard.areNeighborPositions((dxInKeys * 110).toInt(), rows * 150, 100, 150)
        assertTrue(near(1f, 0)) // next key including the gap
        assertTrue(near(0.5f, 1))
        assertFalse(near(2f, 0))
        assertFalse(near(1.5f, 1))
        assertFalse(near(0.5f, 2))
    }

    @Test
    fun missingAccentsAreASlip() {
        assertTrue(ShortWordGuard.isMissingAccent("nao", "não"))
        assertTrue(ShortWordGuard.isMissingAccent("Fur", "für"))
        assertTrue(ShortWordGuard.isTypingSlip("nao", "não", { _, _ -> false }) { 0f })
        assertFalse(ShortWordGuard.isMissingAccent("nao", "nao"))
        assertFalse(ShortWordGuard.isMissingAccent("não", "nao")) // accents are never removed
        assertFalse(ShortWordGuard.isMissingAccent("nap", "não")) // another letter too
        assertFalse(ShortWordGuard.isMissingAccent("so", "só")) // two letters stay as typed
    }

    @Test
    fun closeSwapCandidateComesFirst() {
        val scores = floatArrayOf(0.26f, 0.25f, 0.18f)
        assertEquals(1, ShortWordGuard.swapToPromote("uot", listOf("hot", "out", "got"), scores::get))
        assertEquals(0, ShortWordGuard.swapToPromote("uot", listOf("out", "hot", "got"), scores::get))
        assertEquals(0, ShortWordGuard.swapToPromote("nao", listOf("não", "ano", "nap"), scores::get))
        // a swap that scores far below the first candidate stays where it is
        assertEquals(0, ShortWordGuard.swapToPromote("usb", listOf("USB", "sub"), floatArrayOf(1.6f, 0.2f)::get))
        assertEquals(0, ShortWordGuard.swapToPromote("uot", emptyList(), scores::get))
    }
}
