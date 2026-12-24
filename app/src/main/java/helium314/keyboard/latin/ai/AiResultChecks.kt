// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai

/** Checks on what an AI model returned, before it replaces the user's text */
object AiResultChecks {
    /** a corrected text keeps about its length */
    const val MIN_PROOFREAD_SHARE = 0.7
    /** a translation can be much shorter than its source, e.g. into Chinese */
    const val MIN_TRANSLATION_SHARE = 0.3

    /**
     * The thoughts a model put in front of its answer in <think> tags, and the answer. No thoughts: "" and the whole
     * [output]. Thoughts that never end leave no answer.
     */
    fun splitThoughts(output: String): Pair<String, String> {
        val text = output.trimStart()
        if (!text.startsWith("<think>", ignoreCase = true)) return "" to output
        val inner = text.substring("<think>".length)
        val end = inner.indexOf("</think>", ignoreCase = true)
        return if (end < 0) inner.trim() to "" else inner.substring(0, end).trim() to inner.substring(end + "</think>".length).trim()
    }

    /** whether [result] is so much shorter than [input] that parts of it are most likely missing */
    fun isCutOff(result: String, input: String, minShare: Double): Boolean =
        input.length > 20 && comparableLength(result) < comparableLength(input) * minShare

    /** whether [result] is so much longer than [input] that the model most likely made something up */
    fun isFarTooLong(result: String, input: String): Boolean =
        comparableLength(result) > comparableLength(input) * 2 + 20

    /** a Chinese, Japanese or Korean character says about as much as 3 letters: "I'll be there shortly" is 5 of them */
    private fun comparableLength(text: String): Int = text.sumOf { c ->
        // kana, Han, Hangul; Character.UnicodeScript needs Android 7
        val dense = c in '\u3040'..'\u30FF' || c in '\u3400'..'\u9FFF' || c in '\uAC00'..'\uD7A3'
        if (dense) 3 else 1
    }

    // only at the start of the answer, and only with a colon: other lines belong to the translation
    private val TRANSLATION_PREAMBLE = Regex(
        "^(?:sure[,!.]\\s*(?=here))?" +
            "(?:(?:here(?:'s|\\s+is)\\s+(?:the\\s+)?)?(?:translated\\s+text|translation)|text\\s+to\\s+translate|output|result|response)" +
            "(?:\\s+(?:in|into|to)\\s+\\p{L}+)?\\s*:\\s*",
        RegexOption.IGNORE_CASE
    )

    fun stripTranslationPreamble(text: String): String = text.replace(TRANSLATION_PREAMBLE, "").trim()
}
