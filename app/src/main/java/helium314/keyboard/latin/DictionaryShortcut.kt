// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import java.text.Collator
import java.util.Locale

/** A built-in shortcut must explain every letter substitution on the active layout. */
internal object DictionaryShortcut {
    // Primary collation preserves orthographic changes such as accents and ligatures.
    private val baseLetters: ThreadLocal<Collator> = object : ThreadLocal<Collator>() {
        override fun initialValue() = Collator.getInstance(Locale.ROOT).apply { strength = Collator.PRIMARY }
    }

    inline fun allows(typed: String, first: SuggestedWordInfo, supports: (Int, Char, Char) -> Boolean): Boolean {
        if (!first.isKindOf(SuggestedWordInfo.KIND_WHITELIST) && !first.isKindOf(SuggestedWordInfo.KIND_SHORTCUT))
            return true
        return first.mSourceDict.isUserSpecific() || matchesLayout(typed, first.mWord, supports)
    }

    inline fun matchesLayout(typed: String, word: String, supports: (Int, Char, Char) -> Boolean): Boolean {
        // Keep stroke indices in the original string. Most shortcuts only change
        // punctuation or casing, so defer collation and letter counts until a mismatch.
        var gaps: Int? = null
        var i = typed.nextLetter(0)
        var j = word.nextLetter(0)
        while (i < typed.length && j < word.length) {
            val a = typed[i].lowercaseChar()
            val b = word[j].lowercaseChar()
            val nextI = typed.nextLetter(i + 1)
            val nextJ = word.nextLetter(j + 1)
            if (a == b) {
                i = nextI
                j = nextJ
                continue
            }
            if (nextI < typed.length && nextJ < word.length &&
                typed[nextI].lowercaseChar() == b && word[nextJ].lowercaseChar() == a) {
                // An adjacent swap uses both original letters.
                i = typed.nextLetter(nextI + 1)
                j = word.nextLetter(nextJ + 1)
                continue
            }
            if (gaps == null) {
                if (sameBaseLetters(typed, word)) return true
                gaps = word.count { it.isLetter() } - typed.count { it.isLetter() }
            }
            // Only the longer side may skip letters. A delete followed by an
            // insert must never hide an unsupported substitution.
            if (supports(i, a, b)) {
                i = nextI
                j = nextJ
            } else if (gaps > 0) {
                j = nextJ
                gaps--
            } else if (gaps < 0) {
                i = nextI
                gaps++
            } else return false
        }
        return true
    }

    private fun sameBaseLetters(typed: String, word: String) =
        (typed.any { it.code > 127 } || word.any { it.code > 127 }) &&
            checkNotNull(baseLetters.get()).compare(typed, word) == 0

    private fun String.nextLetter(start: Int): Int {
        var i = start
        while (i < length && !this[i].isLetter()) i++
        return i
    }
}
