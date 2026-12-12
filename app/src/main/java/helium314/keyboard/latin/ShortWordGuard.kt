// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.keyboard.Keyboard
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Protects slang and abbreviations like "omg", "idk" or "db" from auto-correction (see [Suggest]): a short word
 * that is in no dictionary is often intended, and some common word is always only one letter away. So it is only
 * corrected if the difference looks like a typing slip:
 * - missing accents, like "nao" for "não"
 * - two neighboring letters typed in the wrong order, like "teh" for "the"
 * - a neighbor key hit instead of the right one, like "hry" for "hey", if the dictionary is confident enough
 * Two letter words are only corrected if the slip is a digit, like "i5" for "it" (needs auto-correction of numbers).
 */
object ShortWordGuard {
    const val LENGTH = 3

    // normalized score a neighbor key slip needs, even if the user's auto-correction threshold is lower.
    // Measured with the English dictionary: slang like "omg" -> "IMG" reaches up to 0.13, typos start at 0.21
    const val MIN_NEIGHBOR_KEY_SCORE = 0.17f

    // how far apart the centers of neighbor keys may be, relative to the key size (includes gaps and row stagger)
    private const val NEIGHBOR_DISTANCE = 1.3f

    // share of the first candidate's score a swapped-letter candidate needs to be preferred. Measured with the LeanType
    // English dictionary: 0.5 to 0.7 gives "out" for "uot" and keeps "usb" and "cpu", no minimum turns them into "sub", "cup"
    private const val MIN_SWAP_SCORE_SHARE = 0.6f

    /**
     * Index of the candidate that is [typed] with two letters swapped and should come first, or 0 if the order stays.
     * [words] are the candidates, best first, [score] gives the normalized score of the one at an index.
     */
    fun swapToPromote(typed: String, words: List<String>, score: (Int) -> Float): Int {
        val first = words.firstOrNull() ?: return 0
        if (isSwapOfNeighbors(typed, first) || isMissingAccent(typed, first)) return 0
        val index = words.indexOfFirst { isSwapOfNeighbors(typed, it) }
        return if (index > 0 && score(index) >= MIN_SWAP_SCORE_SHARE * score(0)) index else 0
    }

    fun isTypingSlip(
        typed: String,
        word: String,
        areNeighborKeys: (Char, Char) -> Boolean,
        areSwipeNeighbors: (Char, Char) -> Boolean = { _, _ -> false },
        score: () -> Float,
    ): Boolean = isSwapOfNeighbors(typed, word)
        || isMissingAccent(typed, word)
        || ((isNeighborKeySlip(typed, word, areNeighborKeys) || isSwipeKeySlip(typed, word, areSwipeNeighbors))
            && score() >= MIN_NEIGHBOR_KEY_SCORE)

    private fun isSwipeKeySlip(typed: String, word: String, areSwipeNeighbors: (Char, Char) -> Boolean): Boolean {
        if (typed.length != LENGTH || word.length != typed.length || !typed.all { it.isLetter() }) return false
        val index = singleCaseInsensitiveDifference(typed, word) ?: return false
        return areSwipeNeighbors(typed[index], word[index])
    }

    internal fun singleCaseInsensitiveDifference(typed: String, word: String): Int? {
        if (typed.length != word.length) return null
        return typed.indices.singleOrNull { !typed[it].equals(word[it], ignoreCase = true) }
    }

    /** Whether [word] is the three letter [typed] with accents added, like "não" for "nao" */
    fun isMissingAccent(typed: String, word: String): Boolean {
        if (typed.length != LENGTH || word.length != LENGTH) return false
        val bare = Normalizer.normalize(word, Normalizer.Form.NFD).replace(combiningMarks, "")
        return bare.equals(typed, ignoreCase = true) && !word.equals(typed, ignoreCase = true)
    }

    private val combiningMarks = Regex("\\p{Mn}+")

    /** Whether [word] is [typed] with two neighboring (different) letters swapped, case is ignored */
    fun isSwapOfNeighbors(typed: String, word: String): Boolean {
        if (typed.length != LENGTH || word.length != LENGTH) return false
        val a = typed.lowercase(Locale.ROOT)
        val b = word.lowercase(Locale.ROOT)
        val i = a.indices.firstOrNull { a[it] != b[it] } ?: return false
        if (i + 1 >= a.length) return false
        return a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
            && a.all { it.isLetter() }
    }

    /** Whether [word] is [typed] with exactly one letter replaced by one on a neighbor key, case is ignored */
    fun isNeighborKeySlip(typed: String, word: String, areNeighborKeys: (Char, Char) -> Boolean): Boolean {
        val shortest = if (typed.any { it.isDigit() }) LENGTH - 1 else LENGTH
        if (typed.length !in shortest..LENGTH || word.length != typed.length) return false
        val a = typed.lowercase(Locale.ROOT)
        val b = word.lowercase(Locale.ROOT)
        // a digit can be the slip itself, from the number row (only reached with auto-correction of numbers on)
        if (!a.all { it.isLetterOrDigit() } || !b.all { it.isLetter() }) return false
        val i = a.indices.singleOrNull { a[it] != b[it] } ?: return false
        return areNeighborKeys(a[i], b[i])
    }

    /** Whether the two letters are on touching keys of [keyboard] */
    fun areNeighborKeys(keyboard: Keyboard, first: Char, second: Char): Boolean {
        // a shifted keyboard has the upper case letters
        fun key(c: Char) = keyboard.getKey(c.code) ?: keyboard.getKey(c.uppercaseChar().code)
        val a = key(first) ?: return false
        val b = key(second) ?: return false
        return areNeighborPositions(
            (a.x + a.width / 2) - (b.x + b.width / 2), a.y - b.y, keyboard.mMostCommonKeyWidth, a.height
        )
    }

    fun areNeighborPositions(dx: Int, dy: Int, keyWidth: Int, keyHeight: Int): Boolean =
        abs(dx) <= keyWidth * NEIGHBOR_DISTANCE && abs(dy) <= keyHeight * NEIGHBOR_DISTANCE
}
