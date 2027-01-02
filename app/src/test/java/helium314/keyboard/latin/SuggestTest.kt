// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import androidx.core.content.edit
import helium314.keyboard.ShadowBinaryDictionaryUtils
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.RevertedCorrectionHistory
import helium314.keyboard.latin.utils.SuggestionResults
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import java.util.*
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Suppress("NonAsciiCharacters")
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowLocaleManagerCompat::class,
    ShadowInputMethodManager2::class,
    ShadowBinaryDictionaryUtils::class,
    ShadowFacilitator::class,
])
class SuggestTest {
    private lateinit var latinIME: LatinIME
    private val suggest get() = latinIME.mInputLogic.suggest

    // values taken from the string array auto_correction_threshold_mode_indexes
    private val thresholdModest = 0.185f
    private val thresholdAggressive = 0.067f
    private val thresholdVeryAggressive = -1f

    @BeforeTest fun setUp() {
        latinIME = Robolectric.setupService(LatinIME::class.java)
        // start logging only after latinIME is created, avoids showing the stack traces if library is not found
        ShadowLog.setupLogging()
        ShadowLog.stream = System.out
        DeviceProtectedUtils.getSharedPreferences(latinIME)
            .edit { putBoolean(Settings.PREF_AUTO_CORRECTION, true) } // need to enable, off by default
    }

    @Test fun `dictionary casing follows the locale and preserves unrelated rankings`() {
        for ((locale, typed, expected) in listOf(
            Triple(Locale.GERMANY, "haus", "Haus"),
            Triple(Locale.forLanguageTag("tr"), "izmir", "İzmir"),
            Triple(Locale.forLanguageTag("uk"), "київ", "Київ"),
            Triple(Locale.FRENCH, "d’azur", "D’azur"),
            Triple(Locale.US, "virel", "Virel"),
            Triple(Locale.US, "tala’ven", "Tala’ven")
        )) {
            val main = Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, locale)
            val history = Dictionary.PhonyDictionary(Dictionary.TYPE_USER_HISTORY, locale)
            val engine = Suggest(SingleDictionaryFacilitator(main))
            val spelling = expected.replace('’', '\'')
            val stronger = entry("another", main, 900_000)
            val candidates = mutableListOf(entry(typed, history), stronger, entry(spelling, main), entry(spelling, main, 10))
            engine.preferDictionaryCasing(typed, candidates)
            assertEquals(listOf("another", expected), candidates.map { it.mWord })
            assertEquals(600_000, candidates.last().mScore)
            assertEquals(main, candidates.last().mSourceDict)
        }
    }

    @Test fun `learned lowercase spellings do not suppress dictionary contraction casing`() {
        val main = Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, Locale.US)
        val history = Dictionary.PhonyDictionary(Dictionary.TYPE_USER_HISTORY, Locale.US)
        val engine = Suggest(SingleDictionaryFacilitator(main))
        for ((typed, expected) in listOf("i'm" to "I'm", "i’ve" to "I’ve", "i'd" to "I'd", "i’ll" to "I’ll",
            "im" to "I'm", "ive" to "I've")) {
            val match = entry(expected.replace('’', '\''), main)
            val candidates = mutableListOf(entry(match.mWord.lowercase(), history), match)
            engine.preferDictionaryCasing(typed, candidates)
            assertEquals(listOf(expected), candidates.map { it.mWord })
            assertEquals(match.mScore, candidates.first().mScore)
            assertEquals(main, candidates.first().mSourceDict)
        }
    }

    @Test fun `casing resolves adjacent pairs in rank order and respects a late shortcut`() {
        val main = Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, Locale.US)
        val history = Dictionary.PhonyDictionary(Dictionary.TYPE_USER_HISTORY, Locale.US)
        val engine = Suggest(SingleDictionaryFacilitator(main))
        val first = entry("Virel", main)
        val second = entry("Liora", main)
        val candidates = mutableListOf(entry("virel", history), first, entry("Virel", main, 10),
            second, entry("liora", history), exactShortcut("shortcut", 1_000_000, Locale.US))
        val original = candidates.toList()
        engine.preferDictionaryCasing("virel", candidates)
        assertEquals(original, candidates)
        candidates.removeAt(candidates.lastIndex)
        engine.preferDictionaryCasing("virel", candidates)
        assertEquals(listOf(first, second), candidates)
    }

    @Test fun `dictionary casing protects valid spellings personal entries and shortcuts`() {
        val main = Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, Locale.US)
        val engine = Suggest(SingleDictionaryFacilitator(main))
        val match = entry("I'm", main)
        for (type in listOf(Dictionary.TYPE_MAIN, Dictionary.TYPE_USER, Dictionary.TYPE_APPS)) {
            val literal = entry("i'm", Dictionary.PhonyDictionary(type, Locale.US))
            val candidates = mutableListOf(literal, match)
            engine.preferDictionaryCasing("i'm", candidates)
            assertEquals(listOf(literal, match), candidates)
        }
        for (word in listOf("the", "we're", "don't", "o'neil", "i'M", "i'")) {
            val candidates = mutableListOf(match)
            engine.preferDictionaryCasing(word, candidates)
            assertEquals(listOf(match), candidates)
        }
        val shortcut = exactShortcut("shortcut", 1_000_000, Locale.US)
        val candidates = mutableListOf(shortcut, match)
        engine.preferDictionaryCasing("i'm", candidates)
        assertEquals(listOf(shortcut, match), candidates)
    }

    @Test fun `case repair preserves acronyms mixed case and independently valid lowercase words`() {
        val main = object : Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, Locale.US) {
            override fun isInDictionary(word: String) = word == "may"
        }
        val history = Dictionary.PhonyDictionary(Dictionary.TYPE_USER_HISTORY, Locale.US)
        val engine = Suggest(SingleDictionaryFacilitator(main))
        for ((typed, candidate) in listOf("us" to "US", "macbook" to "MacBook", "mAy" to "May", "may" to "May")) {
            val original = listOf(entry(typed, history), entry(candidate, main))
            val candidates = original.toMutableList()
            engine.preferDictionaryCasing(typed, candidates)
            assertEquals(original, candidates)
        }
    }

    private fun entry(word: String, dictionary: Dictionary, score: Int = 600_000) = SuggestedWordInfo(word, "", score,
        SuggestedWordInfo.KIND_CORRECTION or SuggestedWordInfo.KIND_FLAG_APPROPRIATE_FOR_AUTO_CORRECTION,
        dictionary, 0, 0)

    @Test fun `words with digits are only autocorrected if the setting is on`() {
        fun isCorrected() = shouldBeAutoCorrected(
            "typ8ng", listOf(suggestion("typing", 1800000, Locale.ENGLISH)), null, null, Locale.ENGLISH,
            thresholdVeryAggressive
        ).last()
        assert(!isCorrected()) // off by default
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS, true) }
        assert(isCorrected())
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS, false) }
        assert(!isCorrected())
    }

    @Test fun `a symbol at the end of a word is not dropped by autocorrect`() {
        fun corrects(word: String) = shouldBeAutoCorrected(
            word, listOf(suggestion("date", 1800000, Locale.ENGLISH)), null, null, Locale.ENGLISH, thresholdVeryAggressive
        ).last()
        assert(corrects("datr"))
        for (word in listOf("date%", "date#", "date$")) assert(!corrects(word)) { word }
    }

    // with only an emoji dictionary (no word list), emojis are the only candidates for any unknown word
    @Test fun `unknown word is not autocorrected to an emoji`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "lov",
            listOf(suggestion("\uD83D\uDE0D", Int.MAX_VALUE, locale)),
            null,
            null,
            locale,
            thresholdVeryAggressive
        )
        assert(!result.last()) // should not be corrected
    }

    @Test fun `'on' to 'in' if 'in' was used before in this context`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "on",
            listOf(suggestion("on", 1800000, locale), suggestion("in", 600000, locale)),
            suggestion("in", 240, locale),
            null, // never typed "on" in this context
            locale,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
        // not corrected because first suggestion score is too low
    }

    @Test fun `'ill' to 'I'll' if 'ill' not used before in this context, and I'll is whitelisted`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "ill",
            listOf(suggestion("I'll", Int.MAX_VALUE, locale), suggestion("ill", 1500000, locale)),
            null,
            null,
            locale,
            thresholdModest
        )
        assert(result.last()) // should be corrected
        // correction because both empty scores are 0, which should be fine (next check is comparing empty scores)
    }

    @Test fun `not 'ill' to 'I'll' if only 'ill' was used before in this context`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "ill",
            listOf(suggestion("I'll", Int.MAX_VALUE, locale), suggestion("ill", 1500000, locale)),
            null,
            suggestion("ill", 200, locale),
            locale,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
        // not corrected because first empty score not high enough
    }

    @Test fun `'ill' to 'I'll' if both have same ngram score`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "ill",
            listOf(suggestion("I'll", Int.MAX_VALUE, locale), suggestion("ill", 1500000, locale)),
            suggestion("I'll", 200, locale),
            suggestion("ill", 200, locale),
            locale,
            thresholdModest
        )
        assert(result.last()) // should be corrected
    }

    @Test fun `no 'ill' to 'I'll' if 'ill' has somewhat better ngram score`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "ill",
            listOf(suggestion("I'll", Int.MAX_VALUE, locale), suggestion("ill", 1500000, locale)),
            suggestion("I'll", 200, locale),
            suggestion("ill", 211, locale),
            locale,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
    }

    @Test fun `no English 'I' for Polish 'i' when typing in Polish`() {
        val result = shouldBeAutoCorrected(
            "i",
            listOf(suggestion("I", Int.MAX_VALUE, Locale.ENGLISH), suggestion("i", 1500000, Locale("pl"))),
            null,
            null,
            Locale("pl"),
            thresholdVeryAggressive
        )
        assert(!result.last()) // should not be corrected
        // not even checking at modest and aggressive thresholds, this is a locale thing
        // if very aggressive, still no correction because locale matches with typed word only
    }

    @Test fun `English 'I' instead of Polish 'i' when typing in English`() {
        val result = shouldBeAutoCorrected(
            "i",
            listOf(suggestion("I", Int.MAX_VALUE, Locale.ENGLISH), suggestion("i", 1500000, Locale("pl"))),
            null,
            null,
            Locale.ENGLISH,
            thresholdModest
        )
        assert(result.last()) // should be corrected
        // only corrected because it's whitelisted (int max value)
        // if it wasn't whitelisted, it would never be allowed due to utoCorrectionUtils.suggestionExceedsThreshold (unless set to very aggressive)
        //  -> maybe normalizedScore needs adjustment if the only difference is upper/lowercase
        //     todo: consider special score for case-only difference?
    }

    @Test fun `no English 'in' instead of French 'un' when typing in French`() {
        val result = shouldBeAutoCorrected(
            "un",
            listOf(suggestion("in", Int.MAX_VALUE, Locale.ENGLISH), suggestion("un", 1500000, Locale.FRENCH)),
            null,
            null,
            Locale.FRENCH,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
        // not corrected because of locale matching
    }

    @Test fun `no 'né' instead of 'ne'`() {
        val result = shouldBeAutoCorrected(
            "ne",
            listOf(suggestion("ne", 1900000, Locale.FRENCH), suggestion("né", 1900000-1, Locale.FRENCH)),
            null,
            null,
            Locale.FRENCH,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
        // not corrected because score is lower
    }

    @Test fun `'né' instead of 'ne' if 'né' in ngram context`() {
        val locale = Locale.FRENCH
        val result = shouldBeAutoCorrected(
            "ne",
            listOf(suggestion("ne", 1900000, locale), suggestion("né", 1900000-1, locale)),
            suggestion("né", 200, locale),
            null,
            locale,
            thresholdModest
        )
        assert(result.last()) // should be corrected
    }

    @Test fun `'né' instead of 'ne' if 'né' has clearly better score in ngram context`() {
        val locale = Locale.FRENCH
        val result = shouldBeAutoCorrected(
            "ne",
            listOf(suggestion("ne", 1900000, locale), suggestion("né", 1900000-1, locale)),
            suggestion("né", 215, locale),
            suggestion("ne", 200, locale),
            locale,
            thresholdModest
        )
        assert(result.last()) // should be corrected
    }

    @Test fun `no 'né' instead of 'ne' if both with same score in ngram context`() {
        val locale = Locale.FRENCH
        val result = shouldBeAutoCorrected(
            "ne",
            listOf(suggestion("ne", 1900000, locale), suggestion("né", 1900000-1, locale)),
            suggestion("né", 200, locale),
            suggestion("ne", 200, locale),
            locale,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
    }

    @Test fun `no 'ne' instead of 'né'`() {
        val locale = Locale.FRENCH
        val result = shouldBeAutoCorrected(
            "né",
            listOf(suggestion("ne", 600000, locale), suggestion("né", 1600000, locale)),
            suggestion("né", 200, locale),
            suggestion("ne", 200, locale),
            locale,
            thresholdModest
        )
        assert(!result.last()) // should not be corrected
        // not even allowed to check because of low score for ne
    }

    @Test fun `the final dictionary shortcut needs layout support even at maximum score`() {
        val main = TestDict(Locale.FRENCH, Dictionary.TYPE_MAIN)
        val decoder = suggest
        decoder.setAutoCorrectionThreshold(thresholdAggressive)
        fun accepts(kind: Int, neighboring: Boolean, recorded: Boolean? = null): Boolean {
            val candidate = SuggestedWordInfo("cat", "", Int.MAX_VALUE, kind, main, 0, 0)
            val results = SuggestionResults(1, false, false).apply { add(candidate) }
            return decoder.shouldBeAutoCorrected(0, "bat", candidate, { null to null }, true,
                WordComposer.getComposerForTest(false), results, -1, null, shortcutSupported = recorded) { a, b ->
                check(recorded == null)
                neighboring && a == 'b' && b == 'c'
            }.second
        }
        for (kind in listOf(SuggestedWordInfo.KIND_WHITELIST, SuggestedWordInfo.KIND_SHORTCUT)) {
            assertFalse(accepts(kind, false))
            assertTrue(accepts(kind, true))
            assertFalse(accepts(kind, true, recorded = false))
            assertTrue(accepts(kind, false, recorded = true))
        }
    }

    @Test fun shortcutsKeepSpellingChangesThatDoNotRequireAnotherKey() {
        fun accepts(typed: String, word: String) =
            DictionaryShortcut.matchesLayout(typed, word) { _, _, _ -> false }
        assertTrue(accepts("youre", "you're"))
        assertTrue(accepts("cafe", "café"))
        assertTrue(accepts("coeur", "cœur"))
        assertTrue(accepts("inteh", "in the"))
        assertTrue(accepts("acomodate", "accommodate"))
        assertTrue(accepts("didint", "didn't"))
        assertTrue(!accepts("ab", "axc"))
        assertTrue(!accepts("hoes", "how's"))
    }

    @Test fun `shortcuts might be autocorrected by default`() {
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "gd",
            listOf(suggestion("good", 700000, locale, true)),
            null,
            null,
            locale,
            thresholdAggressive
        )
        assert(result.last()) // should be corrected

        val result2 = shouldBeAutoCorrected(
            "gd",
            listOf(suggestion("good", 300000, locale, true)),
            null,
            null,
            locale,
            thresholdModest
        )
        assert(!result2.last()) // should not be corrected
    }

    @Test fun `valid typed word is autocorrected to an exact personal dictionary shortcut`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOCORRECT_SHORTCUTS, true) }
        val locale = Locale.ENGLISH
        // "fir" is valid, but the user added "for" with shortcut "fir"
        val result = shouldBeAutoCorrected(
            "fir",
            listOf(exactShortcut("for", 1500000, locale), suggestion("fir", 1500000, locale)),
            null, null, locale, thresholdModest
        )
        assert(result.last()) // should be corrected

        // a shortcut reached by a fuzzy match ("fit" near key "fir") must not override a valid word
        val fuzzy = shouldBeAutoCorrected(
            "fit",
            listOf(suggestion("for", 1500000, locale, true), suggestion("fit", 1500000, locale)),
            null, null, locale, thresholdModest
        )
        assert(!fuzzy.last()) // should not be corrected
    }

    // emoji dictionaries store each emoji as a shortcut of its keywords, so typing a keyword matches it exactly
    @Test fun `exact emoji dictionary shortcut is neither promoted nor autocorrected`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOCORRECT_SHORTCUTS, true) }
        val locale = Locale.GERMAN
        val emoji = exactShortcut("\u2764\uFE0F", 1500000, locale, Dictionary.TYPE_EMOJI)
        val words = mutableListOf(suggestion("Herz", 1600000, locale), emoji)
        Suggest.promoteExactShortcut(words)
        assertEquals("Herz", words.first().mWord)

        val result = shouldBeAutoCorrected(
            "herz",
            listOf(emoji, suggestion("herz", 1500000, locale)),
            null, null, locale, thresholdModest
        )
        assert(!result.last()) // should not be corrected
    }

    @Test fun `exact shortcut is not autocorrected when setting is off`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOCORRECT_SHORTCUTS, false) }
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "fir",
            listOf(exactShortcut("for", 1500000, locale), suggestion("fir", 1500000, locale)),
            null, null, locale, thresholdModest
        )
        assert(!result.last()) // should not be corrected
    }

    @Test fun `exact shortcut is promoted to first suggestion`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOCORRECT_SHORTCUTS, true) }
        val locale = Locale.ENGLISH
        val words = mutableListOf(suggestion("fit", 1600000, locale), suggestion("far", 1550000, locale),
            exactShortcut("for", 1500000, locale))
        Suggest.promoteExactShortcut(words)
        assertEquals("for", words.first().mWord)
    }

    @Test fun `shortcuts are not autocorrected when setting is off`() {
        val prefs = latinIME.prefs()
        prefs.edit { putBoolean(Settings.PREF_AUTOCORRECT_SHORTCUTS, false) }
        val locale = Locale.ENGLISH
        val result = shouldBeAutoCorrected(
            "gd",
            listOf(suggestion("good", 12000000, locale, true)),
            null,
            null,
            locale,
            thresholdAggressive
        )
        assert(!result.last()) // should not be corrected
    }

    @Test fun `quotes are added to suggestions when needed`() {
        val result = Suggest.getTransformedSuggestedWordInfo(suggestion("word", 1, Locale.ENGLISH, true),
            Locale.ENGLISH, false, false, 1)
        assertEquals("word'", result.mWord)
    }

    @Test fun `misspelled word is corrected using relaxed threshold even with low score`() {
        val locale = Locale.ENGLISH
        // typed word: "recpa" (length 5) -> not in dictionary
        // suggestion: "recep" (score 300,000)
        // edit distance is 2, normalizedScore is 0.3 * (1 - 2/5) = 0.18
        // 0.18 < 0.185 (threshold), but adjustedThreshold is 0.185 * (3/5) = 0.111
        // Since score 300,000 > scoreLimit / 4 (237,500) and length > 3, it should correct!
        val result = shouldBeAutoCorrected(
            "recpa",
            listOf(suggestion("recep", 300000, locale)),
            null,
            null,
            locale,
            thresholdModest
        )
        assert(result.last()) // should be corrected
    }


    @Test fun `no Turkish 'Of' for valid English 'of'`() {
        val turkish = Locale.forLanguageTag("tr")
        val candidates = mutableListOf(suggestion("Of", 500000, turkish), suggestion("if", 400000, Locale.ENGLISH))
        Suggest.removeTitleCaseVariants(suggestion("of", 1500000, Locale.ENGLISH), candidates, Locale.ENGLISH)
        assertEquals(listOf("if"), candidates.map { it.mWord })
    }

    @Test fun `no capitalized duplicate of another candidate, also from Turkish dictionary`() {
        val turkish = Locale.forLanguageTag("tr")
        val candidates = mutableListOf(suggestion("If", 500000, turkish), suggestion("Of", 450000, Locale.ENGLISH),
            suggestion("if", 400000, Locale.ENGLISH), suggestion("of", 300000, Locale.ENGLISH))
        Suggest.removeTitleCaseVariants(null, candidates, Locale.ENGLISH)
        assertEquals(listOf("if", "of"), candidates.map { it.mWord })
    }

    @Test fun `keep English 'I' for Polish 'i' when typing in English, remove it when typing in Polish`() {
        val polish = Locale.forLanguageTag("pl")
        val typed = suggestion("i", 1500000, polish)
        val candidates = mutableListOf(suggestion("I", 1500000, Locale.ENGLISH))
        Suggest.removeTitleCaseVariants(typed, candidates, Locale.ENGLISH)
        assertEquals(listOf("I"), candidates.map { it.mWord })
        Suggest.removeTitleCaseVariants(typed, candidates, polish)
        assertEquals(emptyList(), candidates.map { it.mWord })
    }

    @Test fun `keep the dictionary's whitelist correction 'I' for a typed or learned 'i'`() {
        // #961: "i" can be valid or learned, but the dictionary asks to correct it to "I"
        val candidates = mutableListOf(suggestion("I", Int.MAX_VALUE, Locale.ENGLISH), suggestion("i", 300000, Locale.ENGLISH))
        Suggest.removeTitleCaseVariants(suggestion("i", 300000, Locale.ENGLISH), candidates, Locale.ENGLISH)
        assertEquals(listOf("I", "i"), candidates.map { it.mWord })
    }

    @Test fun `keep proper nouns and all caps words`() {
        val candidates = mutableListOf(suggestion("London", 500000, Locale.ENGLISH), suggestion("OK", 400000, Locale.ENGLISH))
        Suggest.removeTitleCaseVariants(suggestion("ok", 300000, Locale.ENGLISH), candidates, Locale.ENGLISH)
        // "london" typed is not valid (typedWordInfo null) so "London" stays; "OK" is not title case
        Suggest.removeTitleCaseVariants(null, candidates, Locale.ENGLISH)
        assertEquals(listOf("London", "OK"), candidates.map { it.mWord })
    }

    @Test fun `all caps variant of a more likely lowercase word is dropped`() {
        val typed = suggestion("now", 1709823, Locale.ENGLISH)
        val candidates = mutableListOf(suggestion("NOW", 1459295, Locale.ENGLISH), suggestion("Noe", 671391, Locale.ENGLISH))
        Suggest.removeTitleCaseVariants(typed, candidates, Locale.ENGLISH)
        // "Noe" has no lowercase counterpart, so it stays
        assertEquals(listOf("Noe"), candidates.map { it.mWord })
    }

    @Test fun `a swiped noun is followed by the lowercase word it also is`() {
        fun swiped(vararg words: String) = words.mapIndexed { i, word -> suggestion(word, 1000000 - i * 1000, Locale.GERMAN) }.toMutableList()
        fun words(candidates: MutableList<SuggestedWordInfo>): List<String> {
            Suggest.addLowercaseForm(candidates, Locale.GERMAN) { it.lowercase(Locale.GERMAN) in setOf("unternehmen", "übel", "us", "i") }
            return candidates.map { it.mWord }
        }
        assertEquals(listOf("Unternehmen", "unternehmen", "Unternehmer"), words(swiped("Unternehmen", "Unternehmer")))
        assertEquals(listOf("Übel", "übel"), words(swiped("Übel")))
        // already offered further down: moved, not doubled
        assertEquals(listOf("Unternehmen", "unternehmen", "Unternehmer"), words(swiped("Unternehmen", "Unternehmer", "unternehmen")))
        // no such word in lowercase, already lowercase, all caps, a single letter, nothing
        assertEquals(listOf("Berlin"), words(swiped("Berlin")))
        assertEquals(listOf("unternehmen", "Unternehmer"), words(swiped("unternehmen", "Unternehmer")))
        assertEquals(listOf("US"), words(swiped("US")))
        assertEquals(listOf("I"), words(swiped("I")))
        assertEquals(emptyList(), words(mutableListOf()))
    }

    @Test fun `no autocorrect into three or more words with several languages`() {
        val en = Locale.ENGLISH
        fun corrects(word: String) = shouldBeAutoCorrected("hotovogratulujem", listOf(suggestion(word, 1500000, en)),
            null, null, en, thresholdVeryAggressive).last()
        val longSplit = "hot of rat you"
        assertEquals(true, corrects(longSplit))
        languagesAndConfidences = "en 1, sk 1"
        try {
            assertEquals(false, corrects(longSplit))
            assertEquals(true, corrects("hotovo gratulujem"))
        } finally {
            languagesAndConfidences = null
        }
    }

    @Test fun `likely slip is promoted only over dictionary words for an unknown typed word`() {
        val en = Locale.ENGLISH
        fun candidates(first: SuggestedWords.SuggestedWordInfo = suggestion("nobles", 345934, en)) =
            mutableListOf(first, suggestion("movies", 283794, en), suggestion("novels", 279162, en))
        fun promoted(typedInfo: SuggestedWords.SuggestedWordInfo?, list: MutableList<SuggestedWords.SuggestedWordInfo>) =
            list.also { Suggest.promoteLikelySlip("novles", typedInfo, it) }.map { it.mWord }

        assertEquals(listOf("novels", "nobles", "movies"), promoted(null, candidates()))
        // the typed word is valid
        assertEquals(listOf("nobles", "movies", "novels"), promoted(suggestion("novles", 100, en), candidates()))
        // dictionary replacements and the user's own words stay first
        assertEquals("nobles", promoted(null, candidates(suggestion("nobles", 345934, en, shortcut = true))).first())
        assertEquals("nobles", promoted(null, candidates(exactShortcut("nobles", 345934, en))).first())
        val personal = SuggestedWords.SuggestedWordInfo("nobles", "", 345934, SuggestedWords.SuggestedWordInfo.KIND_CORRECTION,
            TestDict(en, Dictionary.TYPE_USER_HISTORY), 0, 0)
        assertEquals("nobles", promoted(null, candidates(personal)).first())
        // nothing to promote
        assertEquals(emptyList(), promoted(null, mutableListOf()))
        assertEquals(listOf("nobles"), promoted(null, mutableListOf(suggestion("nobles", 345934, en))))
    }

    @Test fun `missing apostrophe contraction is moved first, so auto-correct commits it`() {
        val candidates = mutableListOf(suggestion("did", 1000000, Locale.ENGLISH), suggestion("didn't", 900000, Locale.ENGLISH))
        Suggest.promoteMissingApostropheContraction("didnt", null, candidates)
        assertEquals(listOf("didn't", "did"), candidates.map { it.mWord })
        // valid typed word: nothing moved
        val valid = mutableListOf(suggestion("it", 1000000, Locale.ENGLISH), suggestion("it's", 900000, Locale.ENGLISH))
        Suggest.promoteMissingApostropheContraction("its", suggestion("its", 1500000, Locale.ENGLISH), valid)
        assertEquals(listOf("it", "it's"), valid.map { it.mWord })
    }

    @Test fun `promoted contraction is auto-corrected`() {
        val candidates = mutableListOf(suggestion("did", 1000000, Locale.ENGLISH), suggestion("didn't", 900000, Locale.ENGLISH))
        Suggest.promoteMissingApostropheContraction("didnt", null, candidates)
        val result = shouldBeAutoCorrected("didnt", candidates, null, null, Locale.ENGLISH, thresholdModest)
        assert(result.last())
    }

    @Test fun `undo applies to capitalization with and without a typed apostrophe`() {
        val candidates = listOf(suggestion("I'm", 900000, Locale.ENGLISH))
        for (typed in listOf("i'm", "im")) {
            fun corrects() = shouldBeAutoCorrected(typed, candidates, null, null, Locale.ENGLISH, thresholdModest).last()
            assertTrue(corrects())
            RevertedCorrectionHistory.record(typed, "I'm", remember = false)
            try {
                assertEquals(false, corrects())
            } finally {
                RevertedCorrectionHistory.remove(typed, "I'm")
            }
            assertTrue(corrects())
        }
    }

    @Test fun `lowercase word that only exists capitalized is corrected, like German nouns`() {
        val german = Locale.GERMAN
        val result = shouldBeAutoCorrected("haus", listOf(suggestion("Haus", 1500000, german)), null, null, german, thresholdModest)
        assert(result.last())
    }

    @Test fun `valid lowercase word is not corrected to its capitalized form (#482)`() {
        val result = shouldBeAutoCorrected("last",
            listOf(suggestion("Last", 1800000, Locale.ENGLISH), suggestion("last", 1500000, Locale.ENGLISH)),
            null, null, Locale.ENGLISH, thresholdModest)
        assert(!result.last())
    }

    @Test fun `unknown short word is only corrected if it looks like a typing slip`() {
        val neighbors = { a: Char, b: Char -> "$a$b" in setOf("re", "oi") }
        // the pref in shouldBeAutoCorrected below does not reach suggest, so set the (default) threshold here
        suggest.setAutoCorrectionThreshold(0.067f)
        // the shadow score is score / 1000000, weighted by 2/3 for one wrong letter in three
        fun corrects(typed: String, word: String, score: Int, areNeighbors: (Char, Char) -> Boolean = neighbors) =
            shouldBeAutoCorrected(typed, listOf(suggestion(word, score, Locale.ENGLISH)), null, null, Locale.ENGLISH,
                0.067f, areNeighbors).last()
        assert(corrects("hry", "hey", 300000)) // 0.2
        assert(!corrects("omg", "img", 180000)) // 0.12: above the user threshold, but too weak for a short word
        assert(!corrects("hry", "hey", 900000) { _, _ -> false }) // confident, but not a neighbor key
        assert(corrects("teh", "the", 300000) { _, _ -> false }) // swapped letters don't need neighbor keys
    }

    @Test fun `word is not auto-corrected to all caps unless the dictionary asks for it`() {
        suggest.setAutoCorrectionThreshold(0.067f)
        fun corrects(typed: String, word: String) = shouldBeAutoCorrected(typed,
            listOf(suggestion(word, 1500000, Locale.ENGLISH)), null, null, Locale.ENGLISH, 0.067f).last()
        // lower case, and with only the first letter capitalized at a sentence start
        listOf("btw" to "BTW", "Btw" to "BTW", "tv" to "TV", "usa" to "USA", "nasa" to "NASA").forEach { (typed, word) ->
            assert(!corrects(typed, word)) { "$typed -> $word" }
        }
        // capitalizing the first letter still works
        listOf("london" to "London", "uhr" to "Uhr").forEach { (typed, word) ->
            assert(corrects(typed, word)) { "$typed -> $word" }
        }
        // a whitelist entry is a replacement the dictionary asks for
        fun correctsWhitelisted(typed: String, word: String) = shouldBeAutoCorrected(typed,
            listOf(SuggestedWordInfo(word, "", 1500000, SuggestedWordInfo.KIND_WHITELIST,
                suggestion("a", 1, Locale.ENGLISH).mSourceDict, 0, 0)), null, null, Locale.ENGLISH, 0.067f).last()
        assert(correctsWhitelisted("btw", "BTW"))
        assert(correctsWhitelisted("i", "I"))
    }

    @Test fun `swiped word is not committed in all caps`() {
        fun swiped(vararg words: String, capitalizeFirst: Boolean = false): List<String> {
            val candidates = words.map { suggestion(it, 1000, Locale.ENGLISH) }.toMutableList()
            Suggest.putNonAllCapsFirst(candidates, capitalizeFirst, Locale.ENGLISH)
            return candidates.map { it.mWord }
        }
        assertEquals(listOf("tv", "TV", "to"), swiped("TV", "to"))
        assertEquals(listOf("Btw", "BTW"), swiped("BTW", capitalizeFirst = true))
        assertEquals(listOf("ok", "OK"), swiped("OK", "ok")) // no duplicate
        listOf("I", "London", "hello", "iPhone").forEach { assertEquals(listOf(it), swiped(it)) }

        val dictionary = suggestion("a", 1, Locale.ENGLISH).mSourceDict
        val whitelisted = mutableListOf(SuggestedWordInfo("TV", "", 1000, SuggestedWordInfo.KIND_WHITELIST, dictionary, 0, 0))
        Suggest.putNonAllCapsFirst(whitelisted, false, Locale.ENGLISH)
        assertEquals(listOf("TV"), whitelisted.map { it.mWord })
    }

    @Test fun `moving emojis out of the first two places keeps the order of words`() {
        val words = mutableListOf(suggestion("\uD83D\uDE00", 900, Locale.ENGLISH), suggestion("one", 800, Locale.ENGLISH),
            suggestion("two", 700, Locale.ENGLISH), suggestion("\uD83D\uDE01", 600, Locale.ENGLISH))
        Suggest.makeFirstTwoSuggestionsNonEmoji(words)
        assertEquals(listOf("one", "two"), words.take(2).map { it.mWord })
    }

    @Test fun `a single stray capital does not block auto-correction of an unknown word`() {
        fun corrected(typed: String, suggestion: String) = shouldBeAutoCorrected(
            typed, listOf(suggestion(suggestion, 1900000, Locale.ENGLISH)), null, null, Locale.ENGLISH, 0.067f
        ).last()
        assertTrue(corrected("chanGs", "changes"))
        assertTrue(corrected("THe", "The"))
        assertFalse(corrected("onClick", "OnClick")) // the suggestion is no ordinary word
        assertFalse(corrected("myVarName", "myvarname")) // two capitals: deliberate
        assertFalse(corrected("iPhoe", "iPhone"))
    }

    @Test fun `a digit is replaced only by a letter below its key that completes one word`() {
        val words = setOf("world", "hello", "WORLD")
        fun slip(typed: String) = Suggest.numberSlipWord(typed, { if (it == '0') listOf('o', 'p') else listOf('e') }) { it in words }
        assertEquals("world", slip("w0rld"))
        assertEquals("hello", slip("hell0"))
        assertEquals("WORLD", slip("W0RLD"))
        assertEquals(null, slip("he0lo")) // neither letter below 0 makes a word
        assertEquals(null, slip("w0r1d")) // two digits
        assertEquals(null, slip("0rld")) // starts with a digit
        assertEquals(null, slip("mp3")) // too short
    }

    @Test fun `correction rules keep the capitals of the typed word`() {
        val rules = mapOf("dont" to "don't", "i" to "I", "monday" to "Monday")
        fun correct(typed: String) = CorrectionRules.correct(typed, rules, Locale.ENGLISH)
        assertEquals("don't", correct("dont"))
        assertEquals("Don't", correct("Dont"))
        assertEquals("DON'T", correct("DONT"))
        assertEquals("I", correct("i"))
        assertEquals("Monday", correct("monday"))
        assertEquals(null, correct("Monday")) // already right
        assertEquals(null, correct("dOnt"))
        assertEquals(null, correct("done"))
    }

    @Test fun `correction rule files are well-formed`() {
        val files = java.io.File("src/main/assets/correction_rules").listFiles().orEmpty()
        assertTrue(files.isNotEmpty())
        files.forEach { file ->
            val rules = file.readLines().map { it.split('\t') }
            val locale = Locale(file.nameWithoutExtension)
            assertTrue(rules.all { it.size == 2 && it[0] == it[0].lowercase(locale) && it[0] != it[1] }, file.name)
            assertEquals(rules.size, rules.map { it[0] }.toSet().size, file.name)
        }
    }

    @Test fun `Romanian rules add the hyphen but leave real words alone`() { // #1389
        val rules = java.io.File("src/main/assets/correction_rules/ro.tsv").readLines()
            .map { it.split('\t') }.associate { it[0] to it[1] }
        fun correct(typed: String) = CorrectionRules.correct(typed, rules, Locale("ro"))
        assertEquals("m-am", correct("mam"))
        assertEquals("L-am", correct("Lam"))
        assertEquals("dă-mi", correct("da-mi"))
        assertEquals("v-ați", correct("vati"))
        for (word in listOf("neam", "sami", "sam", "sa", "ia", "la", "mai")) assertEquals(null, correct(word))
    }

    private fun shouldBeAutoCorrected(word: String, // typed word
                              suggestions: List<SuggestedWordInfo>, // suggestions ordered by score, including suggestion for typed word if in dictionary
                              firstSuggestionForEmpty: SuggestedWordInfo?, // first suggestion if typed word would be empty (null if none)
                              typedWordSuggestionForEmpty: SuggestedWordInfo?, // suggestion for actually typed word if typed word would be empty (null if none)
                              typingLocale: Locale, // used for checking whether suggestion locale is the same, relevant e.g. for English i -> I shortcut, but we want Polish i
                              autoCorrectThreshold: Float,
                              areNeighborKeys: (Char, Char) -> Boolean = { _, _ -> false }
    ): List<Boolean> {
        latinIME.prefs().edit { putFloat(Settings.PREF_AUTO_CORRECT_THRESHOLD, autoCorrectThreshold) }
        // enable "more autocorrect" so we actually have autocorrect even though we don't set a compatible input type
        latinIME.prefs().edit { putBoolean(Settings.PREF_MORE_AUTO_CORRECTION, true) }
        currentTypingLocale = typingLocale
        val suggestionsContainer = ArrayList<SuggestedWordInfo>().apply { addAll(suggestions) }
        val suggestionResults = SuggestionResults(suggestions.size, false, false)
        suggestions.forEach { suggestionResults.add(it) }

        // store the original SuggestedWordInfo for typed word, as it will be removed
        // we may want to re-add it in case auto-correction happens, so that the original word can at least be selected
        val typedWordFirstOccurrenceWordInfo: SuggestedWordInfo? = suggestionsContainer.firstOrNull { it.mWord == word }

        val firstOccurrenceOfTypedWordInSuggestions =
            SuggestedWordInfo.removeDupsAndTypedWord(word, suggestionsContainer)

        return suggest.shouldBeAutoCorrected(
            StringUtils.getTrailingSingleQuotesCount(word),
            word,
            suggestionsContainer.firstOrNull(), // todo: get from suggestions? mostly it's just removing the typed word, right?
            { firstSuggestionForEmpty to typedWordSuggestionForEmpty },
            true, // doesn't make sense otherwise
            // the composer only needs the actual word if it has digits
            if (word.none { it.isDigit() }) WordComposer.getComposerForTest(false)
            else WordComposer().apply {
                val codePoints = StringUtils.toCodePointArray(word)
                setComposingWord(codePoints, CoordinateUtils.newCoordinateArray(
                    codePoints.size, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE), false)
            },
            suggestionResults,
            firstOccurrenceOfTypedWordInSuggestions,
            typedWordFirstOccurrenceWordInfo,
            areNeighborKeys = areNeighborKeys
        ).toList()
    }
}

private var currentTypingLocale = Locale.ENGLISH
private var languagesAndConfidences: String? = null // null for a single language

/** A shortcut whose key was typed exactly, as flagged by the native dictionary */
fun exactShortcut(word: String, score: Int, locale: Locale, dictType: String = Dictionary.TYPE_USER) = SuggestedWordInfo(word, "",
    score, SuggestedWordInfo.KIND_SHORTCUT or SuggestedWordInfo.KIND_FLAG_EXACT_MATCH, TestDict(locale, dictType), 0, 0)

fun suggestion(word: String, score: Int, locale: Locale, shortcut: Boolean = false) =
    SuggestedWordInfo(
        /* word */ word,
        /* prevWordsContext */ "", // irrelevant

        // typically 2B for whitelisted, 1.5M for exact match, 600k for close match
        // when previous word context is empty, scores are usually 200+ if word is known and somewhat often used, 0 if unknown
        /* score */ score,

        /* kindAndFlags */ if (score == Int.MAX_VALUE) SuggestedWordInfo.KIND_WHITELIST
            else if (shortcut) SuggestedWordInfo.KIND_SHORTCUT // whitelist & shortcut only counts a whitelist
            else SuggestedWordInfo.KIND_FLAG_APPROPRIATE_FOR_AUTO_CORRECTION, // shortcuts seem to never have this flag
        /* sourceDict */ TestDict(locale),
        /* indexOfTouchPointOfSecondWord */ 0, // irrelevant
        /* autoCommitFirstWordConfidence */ 0 // irrelevant?
    )

@Implements(DictionaryFacilitatorImpl::class)
class ShadowFacilitator {
    @Implementation
    fun getCurrentLocale(): Locale = currentTypingLocale
    @Implementation
    fun localesAndConfidences(): String? = languagesAndConfidences
    @Implementation
    fun hasAtLeastOneInitializedMainDictionary() = true // otherwise no autocorrect
}

private class TestDict(locale: Locale, dictType: String = "testDict") : Dictionary(dictType, locale) {
    override fun getSuggestions(
        composedData: ComposedData,
        ngramContext: NgramContext,
        proximityInfoHandle: Long,
        settingsValuesForSuggestion: SettingsValuesForSuggestion,
        sessionId: Int,
        weightForLocale: Float,
        inOutWeightOfLangModelVsSpatialModel: FloatArray?
    ): ArrayList<SuggestedWordInfo>? {
        TODO("Not yet implemented")
    }

    override fun isInDictionary(word: String): Boolean {
        TODO("Not yet implemented")
    }
}
