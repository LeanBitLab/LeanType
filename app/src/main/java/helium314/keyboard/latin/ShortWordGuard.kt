// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.common.InputPointers
import java.util.Locale
import kotlin.math.abs

/**
 * Protects slang and abbreviations like "omg", "idk" or "db" from auto-correction (see [Suggest]): a short word
 * that is in no dictionary is often intended, and some common word is always only one letter away. So it is only
 * corrected if the difference looks like a typing slip:
 * - two neighboring letters typed in the wrong order, like "teh" for "the"
 * - a neighbor key hit instead of the right one, like "hry" for "hey", if the dictionary is confident enough
 */
object ShortWordGuard {
    const val LENGTH = 3

    // normalized score a neighbor key slip needs, even if the user's auto-correction threshold is lower.
    // Measured with the English dictionary: slang like "omg" -> "IMG" reaches up to 0.13, typos start at 0.21
    const val MIN_NEIGHBOR_KEY_SCORE = 0.17f

    // share of the digit key height, from the top, below which a tap counts as a slip towards a letter
    private const val LOW_TAP = 0.7f

    // how far apart the centers of neighbor keys may be, relative to the key size (includes gaps and row stagger)
    private const val NEIGHBOR_DISTANCE = 1.3f

    fun isTypingSlip(typed: String, word: String, areNeighborKeys: (Char, Char) -> Boolean, score: () -> Float): Boolean =
        isSwapOfNeighbors(typed, word)
            || (isNeighborKeySlip(typed, word, areNeighborKeys) && score() >= MIN_NEIGHBOR_KEY_SCORE)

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
        if (typed.length != LENGTH || word.length != LENGTH) return false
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

    /**
     * Whether the tap at [index] was low on the key of [digit], towards the letters below the number row.
     * A digit tapped in the middle of its key is meant, like in "2nd" or "co2".
     */
    fun isLowTap(keyboard: Keyboard, digit: Char, pointers: InputPointers, index: Int): Boolean {
        val key = keyboard.getKey(digit.code) ?: return false
        if (index !in 0 until pointers.pointerSize) return false
        return isLowOnKey(pointers.yCoordinates[index], key.y, key.height)
    }

    fun isLowOnKey(tapY: Int, keyY: Int, keyHeight: Int): Boolean = tapY >= keyY + keyHeight * LOW_TAP

    fun areNeighborPositions(dx: Int, dy: Int, keyWidth: Int, keyHeight: Int): Boolean =
        abs(dx) <= keyWidth * NEIGHBOR_DISTANCE && abs(dy) <= keyHeight * NEIGHBOR_DISTANCE
}
