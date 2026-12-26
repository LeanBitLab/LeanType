// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TextExpanderAuditTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun shortcuts(vararg entries: Pair<String, String>) {
        context.prefs().edit()
            .putBoolean(TextExpanderUtils.PREF_ENABLED, true)
            .putBoolean(TextExpanderUtils.PREF_SUGGESTIONS, true)
            .commit()
        TextExpanderUtils.saveShortcuts(context, entries.associate { (key, template) ->
            key to TextExpanderUtils.ShortcutEntry(template = template, prefix = "")
        })
    }

    @Test
    fun regexMatchingTheEndOfAWordKeepsItsStart() {
        shortcuts(TextExpanderUtils.REGEX_PREFIX + "tion" to "X")
        val expanded = TextExpanderUtils.getExpandedWordForTyped("nation", "nation", context)!!
        assertEquals("naX", expanded.expandedText)
        assertEquals("nation", expanded.matchedString)
        assertEquals(0, expanded.prefixLength)
        val offer = TextExpanderUtils.getMatchingSuggestions("nation", "nation", context).single()
        assertEquals("naX", offer.template)
        assertEquals("X", offer.previewLabel)
        assertEquals(0, offer.prefixLength)
    }

    @Test
    fun regexOfferUsesItsGroupsAndCoversTextBeforeTheWord() {
        shortcuts(TextExpanderUtils.REGEX_PREFIX + "(\\d+) eur" to "$1 Euro")
        val offer = TextExpanderUtils.getMatchingSuggestions("eur", "10 eur", context).single()
        assertEquals("10 Euro", offer.template)
        assertEquals(3, offer.prefixLength)
    }

    @Test
    fun regexTemplateWithDollarSign() {
        shortcuts(TextExpanderUtils.REGEX_PREFIX + "(\\d+)usd" to "$1 = $50\\")
        assertEquals("7 = $50\\", TextExpanderUtils.getExpandedWordForTyped(null, "7usd", context)?.expandedText)
        assertEquals("7 = $50\\", TextExpanderUtils.getMatchingSuggestions("7usd", "7usd", context).single().template)
    }

    @Test
    fun clipboardTextIsNotSearchedForPlaceholders() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "%year% %day%"))
        assertEquals("%year% %day%", TextExpanderUtils.expand("%clipboard%", context))
    }

    @Test
    fun olderSuggestionsLeaveOutExpanderOffers() {
        fun info(word: String, kind: Int, label: String?) = SuggestedWordInfo(word, "", 1, kind,
            Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE, label)
        val typed = info("adq", SuggestedWordInfo.KIND_TYPED, null)
        val previous = SuggestedWords(arrayListOf(typed, info("Billing address", SuggestedWordInfo.KIND_SHORTCUT, "Billing"),
            info("add", SuggestedWordInfo.KIND_CORRECTION, null)), null, typed, false, false, false,
            SuggestedWords.INPUT_STYLE_TYPING, SuggestedWords.NOT_A_SEQUENCE_NUMBER)
        val kept = SuggestedWords.getTypedWordAndPreviousSuggestions(info("adqz", SuggestedWordInfo.KIND_TYPED, null), previous)
        assertEquals(listOf("adqz", "add"), kept.map { it.mWord })
    }

    @Test fun `long texts are not cut inside an emoji`() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "a".repeat(4999) + "😀b"))
        assertEquals("a".repeat(4999), TextExpanderUtils.expand("%clipboard%", context))
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "a".repeat(4998) + "😀b"))
        assertEquals("a".repeat(4998) + "😀", TextExpanderUtils.expand("%clipboard%", context))
        clipboard.setPrimaryClip(ClipData.newPlainText("t", "a".repeat(4998) + "😀"))
        assertEquals("a".repeat(4998) + "😀", TextExpanderUtils.expand("%clipboard%", context))
    }

    @Test
    fun shortcutAtTheEndOfALongerWordIsNotOffered() {
        shortcuts("ok" to "Okay", "@ok" to "Mail")
        fun offers(typed: String, text: String = typed) =
            TextExpanderUtils.getMatchingSuggestions(typed, text, context).map { it.template }
        assertEquals(emptyList<String>(), offers("book"))
        assertEquals(emptyList<String>(), offers("e\u0301ok")) // after a combining mark
        assertEquals(listOf("Okay"), offers("ok", "a ok"))
        assertEquals(listOf("Okay"), offers("\u4f60ok")) // no spaces between words in Chinese
        assertEquals("Mail", offers("ok", "me@ok").first())
    }
}
