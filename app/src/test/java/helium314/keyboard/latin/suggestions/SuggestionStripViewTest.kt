// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.content.Context
import android.view.ContextThemeWrapper
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.R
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

    @Test fun `all words are shown next to the missing dictionary button`() {
        val strip = LinearLayout(context).apply { layout(0, 0, 1000, 80) }
        val helper = get<SuggestionStripLayoutHelper>("layoutHelper")
        for (count in 2..6) {
            helper.setSuggestionsCountInStrip(5)
            strip.removeAllViews()
            val all = listOf("one", "two", "three", "four", "five", "six").take(count)
            val button = TextView(context)
            helper.layoutAndReturnStartIndexOfMoreSuggestions(context, words("typed", *all.toTypedArray()), strip, view, button)
            val shown = (0 until strip.childCount).map { strip.getChildAt(it) }.filterIsInstance<TextView>().filter { it.tag is Int || it === button }
            assertEquals(all.take(4).toSet() + "", shown.map { it.text.toString() }.toSet())
            assertEquals(minOf(count, 4) + 1, shown.size)
            assertEquals(button, strip.getChildAt(strip.childCount - 1))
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
