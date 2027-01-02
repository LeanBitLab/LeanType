// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.text.InputType
import android.util.LruCache
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.personalization.SessionWordBoost
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers
import java.util.Locale
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class DictionaryLearningTest {
    private val facilitator = DictionaryFacilitatorImpl()
    private val spelling = LruCache<String, Boolean>(10)
    private lateinit var counts: SessionWordBoost

    @BeforeTest fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.init(context)
        context.prefs().edit().putBoolean(Settings.PREF_ADD_TO_PERSONAL_DICTIONARY, true).apply()
        val editor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        Settings.getInstance().loadSettings(context, Locale.US,
            InputAttributes(editor, false, context.packageName), ScriptUtils.SCRIPT_LATIN)
        useDictionaries(group(Locale.US, "I'm", "I've", "London", "May", "may", "the", "US"))
        counts = SessionWordBoost.getInstance(context)
        ReflectionHelpers.setField(facilitator, "sessionWordBoost", counts)
        facilitator.setValidSpellingWordWriteCache(spelling)
    }

    private fun group(locale: Locale, vararg words: String): Any {
        val main = object : Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, locale) {
            override fun isInDictionary(word: String) = word in words
        }
        val constructor = Class.forName("helium314.keyboard.latin.DictionaryGroup")
            .declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true
        return constructor.newInstance(locale, main, emptyMap<String, Any>(), null)
    }

    private fun useDictionaries(vararg groups: Any) =
        ReflectionHelpers.setField(facilitator, "dictionaryGroups", groups.toList())

    private fun commit(word: String, autoShift: Boolean = false) =
        facilitator.addToUserHistory(word, autoShift, NgramContext.EMPTY_PREV_WORDS_INFO, 1, false)

    @Test fun `case variants never reach the learning count or spelling cache`() {
        for (word in listOf("i'm", "i’m", "i've", "i’ve", "london")) {
            repeat(4) { commit(word) }
            assertEquals(0, counts.getCount(word), word)
        }
        assertEquals(0, spelling.size())
    }

    @Test fun `only the active dictionaries determine which lowercase spellings count`() {
        val german = group(Locale.GERMAN, "Haus", "Virel", "Tala'ven")
        useDictionaries(german)
        for (word in listOf("haus", "virel", "tala’ven")) {
            commit(word)
            assertEquals(0, counts.getCount(word), word)
        }
        useDictionaries(german, group(Locale.FRENCH, "virel"))
        commit("virel")
        assertEquals(1, counts.getCount("virel"))
        useDictionaries(group(Locale.forLanguageTag("tr"), "İzmir"))
        commit("izmir")
        assertEquals(0, counts.getCount("izmir"))
    }

    @Test fun `correct capitalization does not reinforce a legacy lowercase count`() {
        counts.recordWord("i'm")
        repeat(3) {
            commit("i'm")
            commit("I'm", autoShift = true)
        }
        assertEquals(1, counts.getCount("i'm"))
        assertEquals(3, counts.getCount("I'm"))
    }

    @Test fun `valid lowercase forms and new words still count`() {
        for (word in listOf("may", "us", "gromvax", "iPhony")) {
            repeat(2) { commit(word) }
            assertEquals(2, counts.getCount(word), word)
        }
        commit("The", autoShift = true)
        assertEquals(1, counts.getCount("the"))
    }
}
