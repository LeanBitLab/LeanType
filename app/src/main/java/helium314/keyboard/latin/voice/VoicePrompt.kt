// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/**
 * The prompt of an online transcription: the user's vocabulary hints, then the text spoken just before,
 * so a piece of a long dictation continues that text instead of starting a new sentence with a capital letter.
 */
fun transcriptionPrompt(customPrompt: String?, previousText: String?): String? =
    listOf(customPrompt, previousText).mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }.joinToString(" ").ifEmpty { null }
