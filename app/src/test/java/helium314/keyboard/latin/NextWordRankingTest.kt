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
class NextWordRankingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val keyboard = Mockito.mock(Keyboard::class.java, Mockito.RETURNS_DEEP_STUBS)

    private val locale = Locale.US

    private fun source(type: String, word: String, score: Int, matched: Int = 0): ExpandableBinaryDictionary {
        val dictionary = Mockito.mock(ExpandableBinaryDictionary::class.java) { call ->
            when (call.method.name) {
                "isInDictionary" -> true
                "getSuggestions" -> arrayListOf(SuggestedWordInfo(
                    word, "", score, SuggestedWordInfo.KIND_PREDICTION or (matched shl 8), call.mock as Dictionary,
                    SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE
                ))
                else -> Mockito.RETURNS_DEFAULTS.answer(call)
            }
        }
        Mockito.`when`(dictionary.mDictType).thenReturn(type)
        Mockito.`when`(dictionary.mLocale).thenReturn(locale)
        return dictionary
    }

    private fun scores(
        historyMatch: Int = 1,
        packMatch: Int = 2,
        packScore: Int = 233, packType: String = Dictionary.TYPE_NGRAM,
        prioritize: Boolean = true, typed: String = "", glide: Boolean = false,
        previous: String = "you", personalScore: Int = 150, historyScore: Int = 242
    ): Map<String, Int> {
        Settings.init(context)
        context.prefs().edit()
            .putInt(Settings.PREF_SUGGESTION_BALANCE, Settings.SUGGESTION_BALANCE_BALANCED)
            .putBoolean(Settings.PREF_PRIORITIZE_PERSONAL_SUGGESTIONS, prioritize).apply()
        Settings.getInstance().loadSettings(context, locale, InputAttributes(EditorInfo(), false, context.packageName),
            ScriptUtils.SCRIPT_LATIN)
        val dictionaries = mapOf(
            Dictionary.TYPE_USER_HISTORY to source(Dictionary.TYPE_USER_HISTORY, "learned", historyScore, historyMatch),
            Dictionary.TYPE_USER to source(Dictionary.TYPE_USER, "personal", personalScore)
        )
        val group = Class.forName("helium314.keyboard.latin.DictionaryGroup").declaredConstructors
            .first { it.parameterCount == 4 }.apply { isAccessible = true }
            .newInstance(locale, source(packType, "pack", packScore, packMatch), dictionaries, null)
        val facilitator = DictionaryFacilitatorImpl()
        DictionaryFacilitatorImpl::class.java.getDeclaredField("dictionaryGroups")
            .apply { isAccessible = true }.set(facilitator, listOf(group))
        val words = NgramContext(NgramContext.WordInfo("for"), NgramContext.WordInfo(previous),
            NgramContext.WordInfo("thank"))
        return facilitator.getSuggestionResults(ComposedData(InputPointers(1), glide, typed),
            words, keyboard, SettingsValuesForSuggestion(false, false, ""),
            0, SuggestedWords.INPUT_STYLE_TYPING).associate { it.word to it.mScore }
    }

    @Test fun longerPhraseDiscountsOnlyShorterHistoryBeforeAddingTheBonus() {
        for (priority in listOf(true, false)) {
            val result = scores(prioritize = priority)
            assertEquals(listOf("pack", "learned", "personal"), result.keys.toList())
            assertEquals(233, result["pack"])
            assertEquals(201, result["learned"]) // floor(242 * 0.70) + 32
            assertEquals(182, result["personal"])
        }
        assertEquals(201, scores(historyMatch = 2, packMatch = 3)["learned"])
    }

    @Test fun equalAndLongerHistoryMatchesKeepTheirFullBonus() {
        assertEquals(274, scores(historyMatch = 1, packMatch = 1)["learned"])
        assertEquals(274, scores(historyMatch = 2, packMatch = 2)["learned"])
        assertEquals(286, scores(historyMatch = 3, historyScore = 254)["learned"])
        assertEquals(282, scores(personalScore = 250)["personal"])
    }

    @Test fun unknownContextWeakPredictionsAndOtherSourcesDoNotTriggerTheRule() {
        assertEquals(274, scores(historyMatch = 0)["learned"])
        assertEquals(274, scores(packMatch = 0)["learned"])
        assertEquals(274, scores(packScore = 180)["learned"])
        assertEquals(274, scores(packType = "addon")["learned"])
        assertEquals(274, scores(previous = "")["learned"])
        assertEquals(201, scores(packType = Dictionary.TYPE_MAIN)["learned"])
    }

    @Test fun typingAndGlidingAreUnaffected() {
        assertEquals(242, scores(typed = "le")["learned"])
        assertEquals(274, scores(glide = true)["learned"])
    }
}
