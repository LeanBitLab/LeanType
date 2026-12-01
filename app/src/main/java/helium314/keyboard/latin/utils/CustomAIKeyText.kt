// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ClipboardManager
import android.content.Context
import helium314.keyboard.compat.ClipboardManagerCompat

/** Text handling of the custom AI keys that does not need an input connection */
object CustomAIKeyText {
    const val TEXT_PLACEHOLDER = "{text}"
    const val CLIPBOARD_PLACEHOLDER = "{clipboard}"

    private val PLACEHOLDERS = Regex("""\{\s*(text|clipboard)\s*\}""", RegexOption.IGNORE_CASE)

    /**
     * Instructions of the selected keywords go before the user's prompt, so a prompt that ends
     * with an answer start (e.g. "Answer:") or embeds the text with `{text}` keeps its ending.
     */
    fun withInstructions(prompt: String, instructions: String): String {
        val trimmed = instructions.trim()
        return if (trimmed.isEmpty()) prompt else "$trimmed\n\n$prompt"
    }

    /** `{Text}`, `{ TEXT }` and the like are meant as placeholders too */
    fun normalizePlaceholders(prompt: String): String =
        PLACEHOLDERS.replace(prompt) { "{" + it.groupValues[1].lowercase() + "}" }

    fun usesText(prompt: String) = prompt.contains(TEXT_PLACEHOLDER)

    fun usesClipboard(prompt: String) = prompt.contains(CLIPBOARD_PLACEHOLDER)

    /**
     * Text in the clipboard, or null if it is empty, marked sensitive (e.g. passwords),
     * contains an image, or can't be read.
     */
    fun readClipboard(context: Context): String? = runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip?.takeIf { it.itemCount > 0 } ?: return@runCatching null
        val description = clip.description
        if (ClipboardManagerCompat.getClipSensitivity(description) == true) return@runCatching null
        if (description?.hasMimeType("image/*") == true) return@runCatching null
        val item = clip.getItemAt(0) ?: return@runCatching null
        if (item.text == null && item.uri != null &&
            context.contentResolver.getType(item.uri)?.startsWith("image/", ignoreCase = true) == true
        ) {
            return@runCatching null
        }
        item.coerceToText(context)?.toString()?.takeUnless { it.isBlank() }
    }.getOrNull()

    /**
     * Replaces `{clipboard}` and/or `{text}` in a single pass so placeholders occurring inside
     * the inserted text or clipboard are not expanded a second time.
     */
    fun insertPlaceholders(prompt: String, text: String? = null, clipboard: String? = null): String {
        if (text == null && clipboard == null) return prompt
        val trimmedClipboard = clipboard?.trim()
        return PLACEHOLDERS.replace(prompt) { match ->
            when (match.groupValues[1].lowercase()) {
                "clipboard" -> trimmedClipboard ?: match.value
                "text" -> text ?: match.value
                else -> match.value
            }
        }
    }

    /** Combines a custom key's [prompt] with [text], embedding it at `{text}` if present */
    fun formatPrompt(prompt: String, text: String): String = when {
        text.isNotBlank() && usesText(prompt) -> prompt.replace(TEXT_PLACEHOLDER, text)
        text.isNotBlank() -> "$prompt\n\n$text"
        else -> prompt
    }

    /** Line breaks to put before a result appended after [textBefore], so it starts in a new paragraph */
    fun separatorBefore(textBefore: CharSequence): String {
        if (textBefore.isBlank()) return ""
        return when (trailingLineBreaks(textBefore)) {
            0 -> "\n\n"
            1 -> "\n"
            else -> ""
        }
    }

    /** Line breaks to put after a result inserted before [textAfter], so the original starts in a new paragraph */
    fun separatorAfter(textAfter: CharSequence): String {
        if (textAfter.isBlank()) return ""
        return when (leadingLineBreaks(textAfter)) {
            0 -> "\n\n"
            1 -> "\n"
            else -> ""
        }
    }

    /** The result as it is inserted, with paragraph breaks to the text around it */
    fun resultToInsert(result: String, textBefore: CharSequence, textAfter: CharSequence): String =
        separatorBefore(textBefore) + result.trim() + separatorAfter(textAfter)

    private fun trailingLineBreaks(text: CharSequence): Int {
        var count = 0
        var i = text.length - 1
        while (i >= 0 && count < 2) {
            when (text[i]) {
                '\n' -> {
                    count++
                    i--
                    if (i >= 0 && text[i] == '\r') i--
                }
                '\r' -> {
                    count++
                    i--
                }
                else -> break
            }
        }
        return count
    }

    private fun leadingLineBreaks(text: CharSequence): Int {
        var count = 0
        var i = 0
        while (i < text.length && count < 2) {
            when (text[i]) {
                '\r' -> {
                    count++
                    i++
                    if (i < text.length && text[i] == '\n') i++
                }
                '\n' -> {
                    count++
                    i++
                }
                else -> break
            }
        }
        return count
    }
}
