// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

/** AI proofreading overuses semicolons and long dashes: turn the ones it added into commas. */
object ProofreadPunctuation {
    private val SEMICOLON = Regex(";(?=\\s)")
    // between words only: not at a line start, after other punctuation, or in a double dash
    private val LONG_DASH = Regex("(?<=[\\p{L}\\p{N})\\]\"'’”])[ \\t]*—[ \\t]*(?=[^\\s—])")
    // ';' is the Greek question mark
    private val GREEK = Regex("\\p{IsGreek}")

    /** A character already present in [original] is the writer's own, so it is left alone. */
    fun removeAdded(original: String, result: String): String {
        var cleaned = result
        if (';' !in original && !GREEK.containsMatchIn(cleaned)) cleaned = cleaned.replace(SEMICOLON, ",")
        if ('—' !in original) cleaned = cleaned.replace(LONG_DASH, ", ")
        return cleaned
    }
}
