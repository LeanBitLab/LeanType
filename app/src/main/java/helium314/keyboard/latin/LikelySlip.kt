// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import java.util.Locale

/**
 * The decoder weighs every difference by key distance and word frequency, so it often prefers a neighbor key
 * replacement over a more likely explanation ("novles" -> "nobles" instead of "novels"). These explanations need
 * no other letter than the typed ones, so such a candidate wins if the decoder rates it nearly as high.
 * Measured with tools/autocorrect_bench.
 */
object LikelySlip {
    // shorter words have too many such candidates, see ShortWordGuard
    const val MIN_LENGTH = 4

    // how much of the first candidate's score the likely one needs
    const val MIN_SCORE_RATIO = 0.7f

    fun isBetterExplanation(typed: String, first: String, firstScore: Int, other: String, otherScore: Int): Boolean =
        typed.length >= MIN_LENGTH && otherScore > 0 && otherScore >= firstScore * MIN_SCORE_RATIO
            && explains(typed, other) && !explains(typed, first)

    /** Whether [typed] is [word] with two neighboring letters swapped or with one letter typed twice, case is ignored */
    fun explains(typed: String, word: String): Boolean {
        val a = typed.lowercase(Locale.ROOT)
        val b = word.lowercase(Locale.ROOT)
        return isSwapOfNeighbors(a, b) || isDoubledLetter(a, b)
    }

    private fun isSwapOfNeighbors(typed: String, word: String): Boolean {
        if (typed.length != word.length) return false
        val i = typed.indices.firstOrNull { typed[it] != word[it] } ?: return false
        return i + 1 < typed.length && typed[i] == word[i + 1] && typed[i + 1] == word[i]
            && typed.substring(i + 2) == word.substring(i + 2)
            && typed[i].isLetter() && typed[i + 1].isLetter()
    }

    private fun isDoubledLetter(typed: String, word: String): Boolean {
        if (typed.length != word.length + 1) return false
        // the first difference is where the extra letter is, or the end
        val i = word.indices.firstOrNull { typed[it] != word[it] } ?: word.length
        return i > 0 && typed[i] == typed[i - 1] && typed[i].isLetter() && typed.removeRange(i, i + 1) == word
    }
}
