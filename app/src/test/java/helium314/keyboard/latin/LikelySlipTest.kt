// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LikelySlipTest {
    @Test
    fun swapsAndDoubledLettersExplainTheTypedWord() {
        for ((typed, word) in listOf("novles" to "novels", "noce" to "once", "Paek" to "peak", "peka" to "peak",
                "marrked" to "marked", "showw" to "show", "mmoney" to "money", "monney" to "Money", "tooo" to "too")) {
            assertTrue("$typed -> $word", LikelySlip.explains(typed, word))
        }
    }

    @Test
    fun otherDifferencesDoNot() {
        for ((typed, word) in listOf("novles" to "nobles", "novels" to "novels", "marked" to "marred",
                "show" to "shows", "tols" to "tolls", "marrked" to "married", "abcd" to "cbad", "a12b" to "a21b",
                "x11y" to "x1y", "word" to "wor", "" to "", "a" to "", "ab" to "ab c")) {
            assertFalse("$typed -> $word", LikelySlip.explains(typed, word))
        }
    }

    @Test
    fun onlyNearlyAsLikelyCandidatesWin() {
        fun better(typed: String, first: String, firstScore: Int, other: String, otherScore: Int) =
            LikelySlip.isBetterExplanation(typed, first, firstScore, other, otherScore)
        assertTrue(better("novles", "nobles", 345934, "novels", 279162))
        assertFalse(better("novles", "nobles", 345934, "novels", 200000)) // decoder is much less sure
        assertFalse(better("fwe", "fee", 500000, "few", 500000)) // too short
        assertFalse(better("fomr", "form", 500000, "from", 500000)) // the first one explains it too
        assertFalse(better("novles", "nobles", -100000, "novels", -90000)) // scores without any confidence
        assertTrue(better("novles", "nobles", -100000, "novels", 1000))
        assertTrue(better("novles", "nobles", Int.MAX_VALUE, "novels", Int.MAX_VALUE))
    }
}
