// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class SuggestionScoringTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val keyboard = Mockito.mock(Keyboard::class.java, Mockito.RETURNS_DEEP_STUBS)

    // Use fixed scores so the test is independent of downloaded dictionaries and training data.
    private fun source(
        type: String, locale: Locale, word: String, score: Int, others: List<Int> = emptyList()
    ): ExpandableBinaryDictionary {
        val dictionary = Mockito.mock(ExpandableBinaryDictionary::class.java) { call ->
            if (call.method.name == "isInDictionary") true
            else if (call.method.name == "getSuggestions") {
                fun candidate(text: String, value: Int) = SuggestedWordInfo(
                    text, "", value, SuggestedWordInfo.KIND_PREDICTION, call.mock as Dictionary,
                    SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
                )
                others.mapIndexedTo(arrayListOf(candidate(word, score))) { i, value -> candidate("$word$i", value) }
            } else Mockito.RETURNS_DEFAULTS.answer(call)
        }
        Mockito.`when`(dictionary.mDictType).thenReturn(type)
        Mockito.`when`(dictionary.mLocale).thenReturn(locale)
        return dictionary
    }

    private fun scores(
        type: String, score: Int,
        prioritize: Boolean = false, typed: String = "", glide: Boolean = false,
        balance: Int = Settings.SUGGESTION_BALANCE_BALANCED, boost: Int = 500,
        otherPackScores: List<Int> = emptyList()
    ): Map<String, Int> {
        val locale = Locale.ENGLISH
        Settings.init(context)
        context.prefs().edit()
            .putInt(Settings.PREF_SUGGESTION_BALANCE, balance)
            .putString(Settings.PREF_NEXT_WORD_BOOST_LEVEL, boost.toString())
            .putBoolean(Settings.PREF_PRIORITIZE_PERSONAL_SUGGESTIONS, prioritize).apply()
        Settings.getInstance().loadSettings(context, locale, InputAttributes(EditorInfo(), false, context.packageName),
            ScriptUtils.SCRIPT_LATIN)
        val dictionaries = mapOf(
            Dictionary.TYPE_USER_HISTORY to source(Dictionary.TYPE_USER_HISTORY, locale, "learned", 200),
            Dictionary.TYPE_USER to source(Dictionary.TYPE_USER, locale, "personal", 150)
        )
        val group = Class.forName("helium314.keyboard.latin.DictionaryGroup").declaredConstructors
            .first { it.parameterCount == 4 }.apply { isAccessible = true }
            .newInstance(locale, source(type, locale, "pack", score, otherPackScores), dictionaries, null)
        val facilitator = DictionaryFacilitatorImpl()
        DictionaryFacilitatorImpl::class.java.getDeclaredField("dictionaryGroups")
            .apply { isAccessible = true }.set(facilitator, listOf(group))
        return facilitator.getSuggestionResults(ComposedData(InputPointers(1), glide, typed),
            NgramContext(NgramContext.WordInfo("with")), keyboard, SettingsValuesForSuggestion(false, false, ""),
            0, SuggestedWords.INPUT_STYLE_TYPING).associate { it.word to it.mScore }
    }

    // next words in history are always learned word pairs, so a sure main dictionary must not push them down
    @Test fun strongMainPredictionsDoNotReduceLearnedWordPairs() {
        for (mainScore in listOf(180, 181, 230)) {
            val result = scores(Dictionary.TYPE_MAIN, mainScore)
            assertEquals(232, result["learned"])
            assertEquals(182, result["personal"])
        }
    }

    @Test fun priorityCanIncreaseThePresetBonusUpToTheExistingLimit() {
        val conservative = Settings.SUGGESTION_BALANCE_CONSERVATIVE
        val result = scores(Dictionary.TYPE_MAIN, 80, balance = conservative, prioritize = true)
        assertEquals(202, result["learned"])
        assertEquals(182, result["personal"])
    }

    @Test fun anEmptyGlideKeepsTheBonusWhileTypingDoesNot() {
        assertEquals(232, scores("ngram", 220, glide = true)["learned"])
        val typed = scores(Dictionary.TYPE_MAIN, 233, prioritize = true, typed = "le")
        assertEquals(200, typed["learned"])
        assertEquals(150, typed["personal"])
    }

    @Test fun pruningKeepsTheTopThreeAndAnyOtherWordsWithinSixtyPoints() {
        val others = listOf(172, 171, 90)
        val close = scores(Dictionary.TYPE_MAIN, 180, otherPackScores = others)
        assertEquals(listOf(232, 182, 180, 172), close.values.toList())
        val clearWinner = scores(Dictionary.TYPE_MAIN, 250, otherPackScores = others)
        assertEquals(listOf(250, 232, 182), clearWinner.values.toList())
    }

    @Test fun balanceScalesEachSourceBeforeAddingThePersonalBonus() {
        val presets = listOf(
            Settings.SUGGESTION_BALANCE_DICTIONARY_FOCUSED to listOf(88, 150, 150, 0),
            Settings.SUGGESTION_BALANCE_CONSERVATIVE to listOf(84, 170, 150, 16),
            Settings.SUGGESTION_BALANCE_BALANCED to listOf(80, 200, 150, 32),
            Settings.SUGGESTION_BALANCE_PERSONALIZED to listOf(76, 230, 180, 48),
            Settings.SUGGESTION_BALANCE_HIGHLY_PERSONALIZED to listOf(72, 260, 210, 64)
        )
        for ((balance, expected) in presets) {
            val (main, history, personal, bonus) = expected
            val result = scores(Dictionary.TYPE_MAIN, 80, balance = balance)
            assertEquals(main, result["pack"])
            assertEquals(history + bonus, result["learned"])
            assertEquals(personal + bonus, result["personal"])
            val priority = scores(Dictionary.TYPE_MAIN, 80, balance = balance, prioritize = true, boost = 0)
            assertEquals(history + bonus, priority["learned"])
            assertEquals(personal + bonus, priority["personal"])
        }
    }
}
