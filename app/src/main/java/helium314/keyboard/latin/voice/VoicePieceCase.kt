// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

private val FIRST_WORD = Regex("^\\p{L}[\\p{L}'\u2019]*")

/**
 * A piece of a dictation that continues a sentence (the piece before it did not end with . ! or ?): the capital letter the
 * transcription put on its first word is dropped when that word is a normal lowercase word ([isLowercaseWord], e.g. "And" for
 * "and"). Names, acronyms and "I" keep it, because their lowercase form is not a word or they are not in the form Xxx.
 */
fun lowercaseContinuation(text: String, isLowercaseWord: (String) -> Boolean): String {
    val word = FIRST_WORD.find(text)?.value ?: return text
    if (!word[0].isUpperCase() || word.drop(1) != word.drop(1).lowercase()) return text
    if (word == "I" || word.startsWith("I'") || word.startsWith("I\u2019")) return text
    return if (isLowercaseWord(word)) word[0].lowercaseChar() + text.drop(1) else text
}
