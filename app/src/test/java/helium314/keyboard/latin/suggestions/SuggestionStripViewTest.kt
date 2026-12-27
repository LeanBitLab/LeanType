// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.PhysicalKeyChoices
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SuggestionStripViewTest {
    private val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.platformActivityTheme)
    private val view by lazy { Settings.init(context); SuggestionStripView(context, null) }

    @Suppress("UNCHECKED_CAST")
    private fun <T> get(name: String) = SuggestionStripView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(view) as T

    private fun words(vararg words: String) = SuggestedWords(
        ArrayList(words.map { SuggestedWordInfo(it, "", 1, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0) }),
        null, null, false, false, false, SuggestedWords.INPUT_STYLE_TYPING, 0
    )

    @Test fun `an unrelated setting keeps the clipboard suggestion`() {
        view.setExternalSuggestionView(TextView(context), false)
        SuggestionStripView::class.java.getDeclaredMethod("updateKeys").apply { isAccessible = true }.invoke(view)
        assertTrue(view.isExternalSuggestionVisible)
        view.onStartInputView()
        assertEquals(false, view.isExternalSuggestionVisible)
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun `only the download button is shown while the dictionary is missing`() {
        view // initializes the settings
        RichInputMethodManager.init(context)
        val locale = RichInputMethodManager.getInstance().currentSubtypeLocale
        val missing = Class.forName("helium314.keyboard.latin.utils.DictionaryUtilsKt").getDeclaredField("missingDictCache")
            .apply { isAccessible = true }.get(null) as MutableMap<String, Boolean>
        val strip = get<ViewGroup>("suggestionsStrip")
        fun shown() = strip.children.filterIsInstance<TextView>().map { it.text.toString() }.toList()
        val button = context.getString(R.string.download_dictionary_chip)
        try {
            missing[locale.toLanguageTag()] = true
            for (suggestions in listOf(words("typed", "one"), words("typed", "one", "two", "three"), SuggestedWords.getEmptyInstance())) {
                view.setSuggestions(suggestions, false)
                assertEquals(listOf(button), shown())
            }
            view.setSuggestions(PhysicalKeyChoices(listOf("a", "b")), false)
            assertFalse(button in shown())
            val typed = SuggestedWordInfo("typed", "", 1, SuggestedWordInfo.KIND_TYPED, Dictionary.DICTIONARY_USER_TYPED, 0, 0)
            val handwritten = SuggestedWordInfo("other", "", 1, SuggestedWordInfo.KIND_TYPED, Dictionary.DICTIONARY_USER_TYPED, 0, 0)
            val offer = SuggestedWordInfo("template", "", 1, SuggestedWordInfo.KIND_SHORTCUT, Dictionary.DICTIONARY_USER_TYPED, 0, 0, "label", 0, null)
            for (info in listOf(handwritten, offer)) {
                view.setSuggestions(SuggestedWords(arrayListOf(typed, info), null, typed, false, false, false, SuggestedWords.INPUT_STYLE_TYPING, 0), false)
                assertFalse(button in shown())
                assertTrue(shown().any { it == info.mWord || it == info.mDisplayLabel }, shown().toString())
            }
            missing[locale.toLanguageTag()] = false
            view.setSuggestions(words("typed", "one", "two", "three"), false)
            assertTrue("one" in shown() && button !in shown())
        } finally {
            missing.clear()
        }
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun `no separators are shown without suggestions`() {
        view // initializes the settings
        RichInputMethodManager.init(context)
        val missing = Class.forName("helium314.keyboard.latin.utils.DictionaryUtilsKt").getDeclaredField("missingDictCache")
            .apply { isAccessible = true }.get(null) as MutableMap<String, Boolean>
        val strip = get<ViewGroup>("suggestionsStrip")
        try {
            missing[RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()] = false // else the download button is shown
            val separators = listOf(0, 1000).map { width -> // 0: not laid out yet, when the keyboard opens
                strip.layout(0, 0, width, 100)
                view.setSuggestions(words("typed", "one", "two", "three"), false)
                assertTrue(strip.childCount > 1)
                view.setSuggestions(SuggestedWords.getEmptyInstance(), false)
                strip.children.count { it !is TextView }
            }
            assertEquals(listOf(0, 0), separators)
        } finally {
            missing.clear()
        }
    }

    @Test fun `removes the word and not the shown text`() {
        val listener = mock(SuggestionStripView.Listener::class.java)
        SuggestionStripView::class.java.getDeclaredField("listener").apply { isAccessible = true }.set(view, listener)
        SuggestionStripView::class.java.getDeclaredField("suggestedWords").apply { isAccessible = true }.set(view, words("one", "two"))
        val shown = TextView(context).apply { text = "two \u00B2"; tag = 1 }
        // the strip is filled again afterwards, that needs a keyboard
        runCatching { SuggestionStripView::class.java.getDeclaredMethod("removeSuggestion", TextView::class.java).apply { isAccessible = true }.invoke(view, shown) }
        verify(listener).removeSuggestion("two")
    }
}
