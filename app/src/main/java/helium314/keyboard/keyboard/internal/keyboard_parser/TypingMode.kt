// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal.keyboard_parser

/** Optional first line of a LeanType layout, shared by simple text and JSON layouts. */
enum class TypingMode(val value: String) {
    FLICK("flick"), GLIDE("glide"), NONE("none"), INHERIT("inherit");

    companion object {
        private const val PREFIX = "// typing-mode "

        fun hasHeader(content: String) = content.trimStart().startsWith(PREFIX)

        fun declared(content: String): TypingMode? {
            if (!hasHeader(content)) return null
            val value = content.trimStart().substringBefore('\n').removePrefix(PREFIX).trim()
            return entries.firstOrNull { it.value == value }
        }

        fun body(content: String) =
            if (hasHeader(content)) content.trimStart().substringAfter('\n', "") else content
    }
}
