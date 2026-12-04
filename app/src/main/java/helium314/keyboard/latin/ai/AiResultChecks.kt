// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai

/** Checks on what an AI model returned, before it replaces the user's text */
object AiResultChecks {
    /** a corrected text keeps about its length */
    const val MIN_PROOFREAD_SHARE = 0.7
    /** a translation can be much shorter than its source, e.g. into Chinese */
    const val MIN_TRANSLATION_SHARE = 0.3

    /** whether [result] is so much shorter than [input] that parts of it are most likely missing */
    fun isCutOff(result: String, input: String, minShare: Double): Boolean =
        input.length > 20 && result.length < input.length * minShare

    // only at the start of the answer, and only with a colon: other lines belong to the translation
    private val TRANSLATION_PREAMBLE = Regex(
        "^(?:sure[,!.]\\s*(?=here))?" +
            "(?:(?:here(?:'s|\\s+is)\\s+(?:the\\s+)?)?(?:translated\\s+text|translation)|text\\s+to\\s+translate|output|result|response)" +
            "(?:\\s+(?:in|into|to)\\s+\\p{L}+)?\\s*:\\s*",
        RegexOption.IGNORE_CASE
    )

    fun stripTranslationPreamble(text: String): String = text.replace(TRANSLATION_PREAMBLE, "").trim()
}
