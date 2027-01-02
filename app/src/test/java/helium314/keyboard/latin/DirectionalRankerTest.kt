// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.latin.DirectionalRanker.Decision
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DirectionalRankerTest {
    private fun candidate(word: String, score: Int, locale: Locale = Locale.US, prior: Int = -1) =
        SuggestedWordInfo(word, "", score, SuggestedWordInfo.KIND_CORRECTION or ((prior + 1) shl 8) or
            SuggestedWordInfo.KIND_FLAG_APPROPRIATE_FOR_AUTO_CORRECTION,
            Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, locale), 0, 0)

    private val stroke = IntArray(3 * SwipeTypingProximity.STRIDE).apply {
        this[0] = 'p'.code or SwipeTypingProximity.FLICK
        this[1] = 'y'.code or (12 shl 21)
        this[2] = 'b'.code or (80 shl 21)
    }

    @Test fun nextWordDuplicateKeepsTheMainCorrectionForFlickRanking() {
        fun prediction(word: String, locale: Locale) = SuggestedWordInfo(word, "", 644000,
            SuggestedWordInfo.KIND_CORRECTION, Dictionary.PhonyDictionary(Dictionary.TYPE_NGRAM, locale), 0, 0)
        val main = candidate("you", 640000)
        val other = prediction("yours", Locale.US)
        val differentLocale = prediction("you", Locale.UK)
        val options = mutableListOf(prediction("you", Locale.ENGLISH), prediction("you", Locale.US),
            main, other, differentLocale)
        DirectionalRanker.preferMainCorrections(options)
        assertEquals(listOf(main, other, differentLocale), options)
        assertEquals(Decision.REPLACE, DirectionalRanker.rank("pou", null, false, stroke, options))
    }

    @Test fun historyDuplicatesYieldToTheMainCorrectionUnlessAlreadyFirst() {
        fun entry(type: String, locale: Locale = Locale.US) = SuggestedWordInfo("box", "", 800000,
            SuggestedWordInfo.KIND_CORRECTION, Dictionary.PhonyDictionary(type, locale), 0, 0)
        val history = entry(Dictionary.TYPE_USER_HISTORY)
        val main = candidate("box", 620000)
        val name = candidate("Mox", 1495000)
        val personal = entry(Dictionary.TYPE_USER)
        val other = entry(Dictionary.TYPE_USER_HISTORY, Locale.UK)
        val options = mutableListOf(name, history, main, personal, other)
        DirectionalRanker.preferMainCorrections(options)
        assertEquals(listOf(name, main, personal, other), options)

        val leading = mutableListOf(history, main)
        DirectionalRanker.preferMainCorrections(leading)
        assertEquals(listOf(history, main), leading)
    }

    @Test fun onlyTheMeasuredInteriorDelimiterCanChange() {
        val data = observations("c]t")
        data[SwipeTypingProximity.STRIDE] = ']'.code or SwipeTypingProximity.FLICK
        data[SwipeTypingProximity.STRIDE + 1] = 'u'.code or (30 shl 21)
        data[SwipeTypingProximity.STRIDE + 2] = 'a'.code or (200 shl 21)
        fun decide(word: String, literal: SuggestedWordInfo? = null) =
            DirectionalRanker.rank("c]t", literal, false, data, mutableListOf(candidate(word, 600000)))
        assertEquals(Decision.REPAIR_DELIMITER, decide("cut"))
        assertEquals(Decision.KEEP, decide("cat"))
        assertEquals(Decision.KEEP, decide("but"))
        assertEquals(Decision.KEEP, decide("cute"))
        assertEquals(Decision.KEEP, decide("cut", candidate("c]t", 1)))
        data[SwipeTypingProximity.STRIDE] = ']'.code
        assertEquals(Decision.KEEP, decide("cut"))
    }

    @Test fun learnedAgreementOnlyBreaksCloseContestsBetweenFlicks() {
        val data = observations("qoy")
        data[0] = 'q'.code or SwipeTypingProximity.FLICK
        data[1] = 'j'.code or (25 shl 21)
        data[2] = 'b'.code or (125 shl 21)
        fun winner(historyScore: Int, rivalScore: Int): String {
            val history = SuggestedWordInfo("boy", "", historyScore, SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.PhonyDictionary(Dictionary.TYPE_USER_HISTORY, Locale.US), 0, 0)
            val candidates = mutableListOf(candidate("boy", 410000), candidate("joy", rivalScore), history)
            val confirmed = DirectionalRanker.preferMainCorrections(candidates)
            DirectionalRanker.rank("qoy", null, false, data, candidates, confirmed = confirmed)
            return candidates.first().mWord
        }
        assertEquals("boy", winner(150000, 380000))
        assertEquals("joy", winner(-10000, 380000))
        assertEquals("joy", winner(150000, 409000))
    }

    @Test fun dictionaryBalanceDoesNotAmplifyTheExactMatchBonus() {
        val data = IntArray(3 * SwipeTypingProximity.STRIDE).apply {
            this[0] = 'm'.code or SwipeTypingProximity.FLICK
            this[1] = 'b'.code or (135 shl 21)
        }
        for (weight in listOf(0.90f, 0.95f, 1f, 1.05f, 1.10f)) {
            val name = candidate("Mox", (1495000 * weight).toInt())
            val word = candidate("box", (605000 * weight).toInt())
            val candidates = mutableListOf(name, word)
            assertEquals(Decision.REPLACE,
                DirectionalRanker.rank("mox", null, false, data, candidates, mainWeight = weight))
            assertEquals(listOf(word, name), candidates)
        }
    }

    @Test fun compareMotionAgainstBothRunnerUpAndLiteral() {
        val close = candidate("you", 400000)
        val far = candidate("bou", 410000)
        val candidates = mutableListOf(far, close)
        assertEquals(Decision.REPLACE, DirectionalRanker.rank("pou", null, false, stroke, candidates))
        assertEquals(close, candidates.first())
        assertEquals(Decision.KEEP, DirectionalRanker.rank("pou", candidate("pou", 1), false, stroke, candidates))
        assertEquals(Decision.KEEP, DirectionalRanker.rank("pou", null, false, stroke,
            mutableListOf(candidate("bou", 461000), close)))
        assertEquals(Decision.KEEP, DirectionalRanker.rank("pou", null, false, stroke,
            mutableListOf(candidate("you", 120000))))
        assertEquals(Decision.KEEP, DirectionalRanker.rank("pou", null, false, stroke,
            mutableListOf(candidate("you", 500000, Locale.FRENCH))))
    }

    @Test fun integerPenaltiesMatchAllEncodedDistances() {
        val data = IntArray(SwipeTypingProximity.STRIDE)
        data[0] = 'p'.code
        val rows = IntArray(12)
        for (distance in 0..255) {
            data[1] = 'я'.code or (distance shl 21)
            val expected = if (distance == 255) 500 else 25 + (distance / 255f * 230).toInt()
            assertEquals(expected, DirectionalRanker.cost("P", "Я", data, rows), "distance $distance")
        }
    }

    @Test fun alignmentHandlesMissingRepeatedAndTransposedLetters() {
        val rows = IntArray(64) { 555 }
        fun cost(a: String, b: String) = DirectionalRanker.cost(a, b, stroke.copyOf(a.length * SwipeTypingProximity.STRIDE), rows)
        assertTrue(cost("pou", "you") < cost("pou", "bou"))
        assertEquals(cost("tou", "you"), cost("tou", "bou"))
        assertTrue(cost("dont", "don't") < cost("dont", "donut"))
        assertTrue(cost("hello", "helo") < cost("hello", "hllo"))
        assertTrue(cost("hte", "the") < cost("hte", "tie"))
        assertEquals(cost("pou", "you") + cost("you", "your"), cost("pou", "your"))
        assertEquals(0, cost("hELLo", "hello"))
    }

    @Test fun missingLetterPreservesEveryObservedLetterInOrder() {
        assertTrue(DirectionalRanker.singleGap("helo", "hello"))
        assertTrue(DirectionalRanker.singleGap("caña", "cañas"))
        assertTrue(DirectionalRanker.singleGap("слво", "слово"))
        assertTrue(!DirectionalRanker.singleGap("helo", "heoll"))
        assertTrue(!DirectionalRanker.singleGap("helo", "heylo!"))
        assertTrue(!DirectionalRanker.singleGap("helo", "he-lo"))
        assertTrue(!DirectionalRanker.singleGap("helo", "he🙂lo"))
    }

    private fun observations(typed: String) = IntArray(typed.length * SwipeTypingProximity.STRIDE).apply {
        typed.forEachIndexed { i, ch -> this[i * SwipeTypingProximity.STRIDE] = ch.code or
            SwipeTypingProximity.FLICK or SwipeTypingProximity.CENTERED }
    }

    @Test fun onlyOneAnchoredGapCanBeatAnUnsupportedSubstitution() {
        val data = observations("retird")
        val omission = candidate("retired", 260_000, prior = 100)
        val unsupported = candidate("retire", 700_000, prior = 100)
        val options = mutableListOf(unsupported, omission)
        assertEquals(Decision.REPLACE, DirectionalRanker.rank("retird", null, false, data, options))
        assertEquals(omission, options.first())
        options.add(candidate("retaird", 50_000, prior = 70))
        DirectionalRanker.rank("retird", null, false, data, options)
        assertEquals(unsupported, options.first())
        for (word in listOf("aretird", "retirda")) {
            val edge = mutableListOf(unsupported, candidate(word, 260_000, prior = 100))
            DirectionalRanker.rank("retird", null, false, data, edge)
            assertEquals(unsupported, edge.first())
        }
    }

    @Test fun directFlickEvidenceKeepsItsLead() {
        val data = observations("retird")
        val last = 5 * SwipeTypingProximity.STRIDE
        data[last] = 'd'.code or SwipeTypingProximity.FLICK
        data[last + 1] = 'e'.code or (8 shl 21)
        val supported = candidate("retire", 150_000, prior = 100)
        val options = mutableListOf(supported, candidate("retired", 260_000, prior = 100))
        DirectionalRanker.rank("retird", null, false, data, options)
        assertEquals(supported, options.first())
    }

    @Test fun weakCompetingInsertionsShouldStaySuggestions() {
        val data = observations("abcd")
        val options = mutableListOf(candidate("abxcd", 150_000, prior = 120))
        assertEquals(Decision.REPLACE, DirectionalRanker.rank("abcd", null, false, data, options))
        options.add(candidate("abycd", 30_000, prior = 80))
        assertEquals(Decision.KEEP, DirectionalRanker.rank("abcd", null, false, data, options))
    }

    @Test fun automaticCapitalizationDoesNotOverrideOtherLanguagesOrPersonalEntries() {
        val suggestions = mutableListOf(candidate("You", 620000))
        val personal = SuggestedWordInfo("Pou", "", 1, SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.PhonyDictionary(Dictionary.TYPE_USER, Locale.US), 0, 0)
        for (literal in listOf(personal, candidate("Pou", 1, Locale.FRENCH))) {
            assertEquals(Decision.KEEP, DirectionalRanker.rank("Pou", literal, true, stroke, suggestions))
        }
        assertEquals(Decision.KEEP, DirectionalRanker.rank("pôu", null, false, stroke, suggestions))
    }

    @Test fun deliberateTitleAndSupplementaryLetterStayOutsideTheFit() {
        val row = IntArray(5 * SwipeTypingProximity.STRIDE)
        assertEquals(Decision.KEEP, DirectionalRanker.rank("Hullo", null, false, row,
            mutableListOf(candidate("Hello", 900000))))
        val learned = SuggestedWordInfo("Hello", "", 930000, SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.PhonyDictionary(Dictionary.TYPE_USER_HISTORY, Locale.US), 0, 0)
        assertEquals(Decision.KEEP, DirectionalRanker.rank("Hullo", null, false, row,
            mutableListOf(learned, candidate("Hello", 900000))))
        assertEquals(Decision.DEFAULT, DirectionalRanker.rank("𐐨ullo", null, false, row,
            mutableListOf(candidate("hello", 900000))))
        assertEquals(Decision.DEFAULT, DirectionalRanker.rank("ábcd", null, false, row,
            mutableListOf(candidate("abcd", 900000))))
    }

    @Test fun replacingAKnownTitleRequiresOneFlickAndStrongLanguageAndScoreLeads() {
        val data = observations("zon")
        data[1] = 'w'.code or (126 shl 21)
        val main = object : Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, Locale.US) {
            override fun getFrequency(word: String) = if (word == "won") 180 else -1
        }
        fun entry(word: String, score: Int, prior: Int) = SuggestedWordInfo(word, "", score,
            SuggestedWordInfo.KIND_CORRECTION or ((prior + 1) shl 8) or
                SuggestedWordInfo.KIND_FLAG_APPROPRIATE_FOR_AUTO_CORRECTION, main, 0, 0)
        for (auto in listOf(false, true)) {
            fun decide(score: Int = 700_000, prior: Int = 20, target: String = "Won") =
                DirectionalRanker.rank("Zon", entry("Zon", 1, prior), auto, data,
                    mutableListOf(entry(target, score, 180), entry("Zone", 480_000, 115)))
            assertEquals(Decision.REPLACE, decide())
            assertEquals(Decision.KEEP, decide(score = 500_000))
            assertEquals(Decision.KEEP, decide(prior = 100))
            assertEquals(Decision.KEEP, decide(prior = -1))
            assertEquals(Decision.KEEP, decide(target = "Mon"))
            data[0] = 'z'.code
            assertEquals(Decision.KEEP, decide())
            data[0] = 'z'.code or SwipeTypingProximity.FLICK
        }
    }

    @Test fun dictionaryShortcutCannotRewriteANameAcrossUnrelatedKeys() {
        val data = observations("lira")
        val main = Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, Locale.US)
        val shortcut = SuggestedWordInfo("lima", "", Int.MAX_VALUE, SuggestedWordInfo.KIND_WHITELIST, main, 0, 0)
        val name = SuggestedWordInfo("Lira", "", 1, SuggestedWordInfo.KIND_CORRECTION, main, 0, 0)
        for (auto in listOf(false, true))
            assertEquals(Decision.KEEP, DirectionalRanker.rank("Lira", name, auto, data, mutableListOf(shortcut)))
        fun supported() = DictionaryShortcut.matchesLayout("lira", "lima") { index, from, to ->
            DirectionalRanker.supportsStroke(data, index, from, to)
        }
        assertTrue(!supported())
        data[2 * SwipeTypingProximity.STRIDE + 1] = 'm'.code or (25 shl 21)
        assertTrue(supported())
    }

    @Test fun shortcutsCheckEachOriginalStrokeIncludingUncenteredFlicks() {
        val data = observations("ab'cd")
        fun accepts(word: String) = DictionaryShortcut.matchesLayout("ab'cd", word) { index, from, to ->
            DirectionalRanker.supportsStroke(data, index, from, to)
        }
        val row = 3 * SwipeTypingProximity.STRIDE
        data[row] = 'c'.code or SwipeTypingProximity.FLICK
        data[row + 1] = 'x'.code or (50 shl 21)
        assertTrue(accepts("Abxd"))
        assertTrue(!accepts("ab'yd"))
        assertTrue(!accepts("az'xd"))
        data[SwipeTypingProximity.STRIDE + 1] = 'z'.code or (20 shl 21)
        assertTrue(accepts("az'xd"))
        data[row] = 'k'.code
        assertTrue(!accepts("az'xd"))
    }

    @Test fun learnedSpellingRequiresOneObservedFlickAndAClearDictionaryChoice() {
        val data = observations("wprld")
        data[SwipeTypingProximity.STRIDE + 1] = 'o'.code or (35 shl 21)
        fun decide(score: Int) = DirectionalRanker.rank("wprld", null, false, data,
            mutableListOf(candidate("world", score, prior = 140)), learned = true)
        assertEquals(Decision.REPLACE, decide(550_000))
        assertEquals(Decision.KEEP, decide(180_000))
        data[SwipeTypingProximity.STRIDE] = 'p'.code
        assertEquals(Decision.KEEP, decide(550_000))
    }

    @Test fun calibratedDecisionSeparatesNearAndAmbiguousSwaps() {
        val good = DirectionalRanker.logOdds("sihft", "shift", 70, 350, 540)
        val poor = DirectionalRanker.logOdds("sihft", "shirt", 620, 2, 180)
        assertTrue(good > 0 && poor < 0)
        assertTrue(DirectionalRanker.supports("ru") && DirectionalRanker.supports("es"))
    }

    @Test fun aPairNeedsTwoMatchingObservationsAndAnUnbrokenAlignment() {
        val stride = SwipeTypingProximity.STRIDE
        val data = IntArray(4 * stride)
        val typed = "toeu"
        data[2 * stride] = 'e'.code or SwipeTypingProximity.FLICK
        data[3 * stride] = 'u'.code or SwipeTypingProximity.FLICK
        data[2 * stride + 1] = 'o'.code or (120 shl 21)
        data[3 * stride + 1] = 'l'.code or (120 shl 21)
        fun decision() = DirectionalRanker.rank(typed, null, false, data,
            mutableListOf(candidate("tool", 330000, prior = 124), candidate("toes", 430000, prior = 130)))
        fun odds() = DirectionalRanker.logOdds(typed, "tool", 266, 100, 330, data)
        val paired = odds()
        assertTrue(paired > 0f)
        assertEquals(Decision.REPLACE, decision())
        data[3 * stride + 1] = 'l'.code or (255 shl 21)
        assertTrue(odds() < 0f)
        assertEquals(Decision.KEEP, decision())
        data[3 * stride + 1] = 'l'.code or (120 shl 21)
        data[3 * stride] = 'v'.code
        assertTrue(odds() < 0f)
        data[3 * stride] = 'u'.code or SwipeTypingProximity.CENTERED
        data[2 * stride] = data[2 * stride] or SwipeTypingProximity.CENTERED
        assertTrue(odds() < paired)
    }

    @Test fun confidenceDoesNotCountASwapOrThreeSlipsAsAPair() {
        val data = IntArray(4 * SwipeTypingProximity.STRIDE)
        "abcd".forEachIndexed { i, a ->
            data[i * SwipeTypingProximity.STRIDE] = a.code
            data[i * SwipeTypingProximity.STRIDE + 1] = "bacx"[i].code
        }
        for ((word, cost) in listOf("bacd" to 70, "bacd" to 68, "bacx" to 230, "bbcx" to 230)) {
            assertEquals(DirectionalRanker.logOdds("abcd", word, cost, 100, 300),
                DirectionalRanker.logOdds("abcd", word, cost, 100, 300, data))
        }
    }

    @Test fun uncertainInsertionsRespectTheLiteralAndAUniqueRareProposalCanStillWin() {
        fun odds(prior: Int, gap: Int) =
            DirectionalRanker.logOdds("cove", "clove", 170, gap, 280, prior = prior)
        assertTrue(odds(40, 50) < 0f && odds(100, 50) > 0f)
        assertEquals(odds(40, 200), odds(100, 200))
        assertEquals(odds(0, 20), odds(40, 20))
        assertTrue(odds(0, 200) > 0f)
    }

    @Test fun aLargePairNeedsTwoUncertainRowsAndAConvincingLead() {
        val typed = "abxyefgh"
        val stride = SwipeTypingProximity.STRIDE
        val data = IntArray(typed.length * stride)
        typed.forEachIndexed { i, c -> data[i * stride] = c.code }
        fun odds(gap: Int, rows: IntArray? = data) =
            DirectionalRanker.logOdds(typed, "abcdefgh", 800, gap, 310, rows)
        assertEquals(odds(140, null), odds(140))
        assertTrue(odds(200) > odds(200, null))
        data[2 * stride] = 'x'.code or SwipeTypingProximity.CENTERED
        assertEquals(odds(200, null), odds(200))
        data[2 * stride] = 'z'.code
        assertEquals(odds(200, null), odds(200))
    }

    @Test fun supportedAmbiguousStrokeCanBreakANativeTie() {
        val stride = SwipeTypingProximity.STRIDE
        val data = IntArray(4 * stride)
        data[0] = 't'.code or SwipeTypingProximity.CENTERED
        data[1] = 'b'.code or (60 shl 21)
        data[stride] = 'o'.code
        data[stride + 1] = 'a'.code or (60 shl 21)
        val candidates = mutableListOf(candidate("bolt", 460000, prior = 100),
            candidate("talt", 450000, prior = 100))
        DirectionalRanker.rank("tolt", null, false, data, candidates)
        assertEquals("talt", candidates.first().mWord)
    }

    @Test fun aCollapsedPairNeedsASupportedChangeAndAnExactSuffix() {
        val stride = SwipeTypingProximity.STRIDE
        val data = IntArray(7 * stride)
        data[stride] = 'i'.code
        data[stride + 1] = 'o'.code or (140 shl 21)
        fun odds(target: String) = DirectionalRanker.logOdds("miivate", target, 320, 90, 156, data)
        val matched = odds("motivate")
        assertTrue(odds("motively") < matched)
        data[stride] = 'i'.code or SwipeTypingProximity.CENTERED
        assertTrue(odds("motivate") < matched)
        data[stride] = 'i'.code
        data[stride + 1] = 'o'.code or (255 shl 21)
        assertTrue(odds("motivate") < matched)
        data[stride + 1] = 't'.code or (140 shl 21)
        assertEquals(matched, odds("motivate"))
        data[stride] = 'x'.code
        assertTrue(odds("motivate") < matched)
    }

    @Test fun anUnfamiliarWordIsNotExpandedToAFrequentCompletion() {
        val suggestions = mutableListOf(candidate("pour", 900000))
        assertEquals(Decision.KEEP, DirectionalRanker.rank("pou", null, false, stroke, suggestions))
    }

    @Test fun aClearInternalGapCanAskForTheOmissionThreshold() {
        val typed = "dalier"
        val data = observations(typed)
        val word = candidate("dallier", 59_000, prior = 20)
        fun choose(vararg others: SuggestedWordInfo, literal: SuggestedWordInfo? = null) =
            DirectionalRanker.rank(typed, literal, false, data, mutableListOf(word, *others))
        assertEquals(Decision.RESTORE, choose())
        data[0] = 0
        assertEquals(Decision.REPLACE, choose())
        data[0] = 'd'.code
        assertEquals(Decision.KEEP, choose(literal = candidate(typed, 1)))
        assertEquals(Decision.REPLACE, choose(candidate("dalixer", -800_000, prior = 20)))
        assertEquals(Decision.KEEP, DirectionalRanker.rank(typed, null, false, data,
            mutableListOf(candidate("daliers", 800_000, prior = 150))))
        assertEquals(Decision.REPLACE, DirectionalRanker.rank(typed, null, false, data,
            mutableListOf(candidate("edalier", 700_000, prior = 150))))
    }

    @Test fun aSeparateSlipCanComeBeforeOrAfterTheMissingLetter() {
        for ((typed, i) in listOf("axcdfg" to 1, "abdefx" to 5)) {
            val data = observations(typed)
            val pos = i * SwipeTypingProximity.STRIDE
            val intended = if (i == 1) 'b' else 'g'
            val word = candidate("abcdefg", 60_000, prior = 90)
            fun choose() = DirectionalRanker.rank(typed, null, false, data, mutableListOf(word))
            data[pos + 1] = intended.code or (140 shl 21)
            assertTrue(choose() != Decision.RESTORE)
            data[pos] = 'x'.code or SwipeTypingProximity.FLICK
            assertEquals(Decision.RESTORE, choose())
            data[pos] = 'z'.code
            assertTrue(choose() != Decision.RESTORE)
            data[pos] = 'x'.code
            data[pos + 1] = intended.code or (255 shl 21)
            assertTrue(choose() != Decision.RESTORE)
        }
    }

    @Test fun alignedCompoundCanWinANearTieWithoutBeingSafeToCommit() {
        val typed = "axcdfg"
        val data = observations(typed)
        val pos = SwipeTypingProximity.STRIDE
        data[pos] = 'x'.code or SwipeTypingProximity.FLICK
        data[pos + 1] = 'b'.code or (140 shl 21)
        val gap = candidate("abcdefg", 340_000, prior = 100)
        val rival = candidate("aqxcdfgz", 400_000, prior = 100)
        val options = mutableListOf(rival, gap)
        assertEquals(Decision.KEEP, DirectionalRanker.rank(typed, null, false, data, options))
        assertEquals(gap, options.first())
        data[pos] = data[pos] or SwipeTypingProximity.CENTERED
        DirectionalRanker.rank(typed, null, false, data, options)
        assertEquals(rival, options.first())
    }

    @Test fun centeredConflictsProtectUnfamiliarSpellings() {
        val typed = "palad"
        val data = observations(typed)
        val pos = 4 * SwipeTypingProximity.STRIDE
        data[pos + 1] = 'e'.code or (49 shl 21)
        val options = mutableListOf(candidate("palace", 189_472, prior = 126),
            candidate("paladin", 219_000, prior = 67))
        assertEquals(Decision.KEEP, DirectionalRanker.rank(typed, null, false, data, options))
        data[pos] = 'd'.code or SwipeTypingProximity.FLICK
        assertEquals(Decision.REPLACE, DirectionalRanker.rank(typed, null, false, data, options))
    }

    @Test fun aNearbyFlickCanStillBeMissedOnACenteredStroke() {
        val data = observations("ekey")
        data[SwipeTypingProximity.STRIDE + 1] = 'v'.code or (32 shl 21)
        val options = mutableListOf(candidate("every", 226_433, prior = 155),
            candidate("ebkeyw", 350_000, prior = 100))
        assertEquals(Decision.REPLACE, DirectionalRanker.rank("ekey", null, false, data, options))
        assertEquals("every", options.first().mWord)
    }

    @Test fun aSecondUnexplainedChangeBreaksTheAlignment() {
        val typed = "axcdyg"
        val data = observations(typed)
        for ((i, ch) in listOf(1 to 'b', 4 to 'f')) {
            val pos = i * SwipeTypingProximity.STRIDE
            data[pos] = typed[i].code
            data[pos + 1] = ch.code or (30 shl 21)
        }
        val options = mutableListOf(candidate("abcdefg", 90_000, prior = 50))
        assertTrue(DirectionalRanker.rank(typed, null, false, data, options) != Decision.RESTORE)
    }

    @Test fun longRepairsNeedTheObservedWordAndARealLead() {
        val typed = "abcdefx"
        val data = observations(typed)
        val last = typed.lastIndex * SwipeTypingProximity.STRIDE
        data[last] = 'x'.code or SwipeTypingProximity.FLICK
        data[last + 1] = 'g'.code or (30 shl 21)
        val direct = candidate("abcdefg", 59_000, prior = 60)
        fun choose(vararg others: SuggestedWordInfo, literal: SuggestedWordInfo? = null) =
            DirectionalRanker.rank(typed, literal, false, data, mutableListOf(direct, *others))
        assertEquals(Decision.RESTORE, choose())
        assertEquals(Decision.KEEP, choose(literal = candidate(typed, 1)))
        data[last + 2] = 's'.code or (31 shl 21)
        assertEquals(Decision.REPLACE, choose(candidate("abcdefs", 58_000, prior = 60)))
        data[last] = data[last] or SwipeTypingProximity.CENTERED
        assertTrue(choose() != Decision.RESTORE)
        data[last] = 'x'.code
        data[0] = 'q'.code
        assertTrue(choose() != Decision.RESTORE)
    }

    @Test fun aLongSwapOrDuplicateCanPassButAnUnrelatedDeletionCannot() {
        fun decide(typed: String, word: String) = DirectionalRanker.rank(typed, null, false,
            observations(typed), mutableListOf(candidate(word, 59_000, prior = 60)))
        assertEquals(Decision.RESTORE, decide("abcedfg", "abcdefg"))
        assertEquals(Decision.RESTORE, decide("abccdefg", "abcdefg"))
        assertTrue(decide("abcxdefg", "abcdefg") != Decision.RESTORE)
        assertTrue(decide("abcedf", "abcdef") != Decision.RESTORE)
    }

    @Test fun oneSupportedSlipCanDisplaceTwoUnrelatedChangesWithoutUnlockingStrength() {
        val typed = "abcdefx"
        val data = observations(typed)
        val last = typed.lastIndex * SwipeTypingProximity.STRIDE
        data[last] = 'x'.code or SwipeTypingProximity.FLICK
        data[last + 1] = 'g'.code
        val direct = candidate("abcdefg", 200_000, prior = 100)
        fun choose(score: Int): Pair<Decision, String> {
            val options = mutableListOf(candidate("abqdefh", score, prior = 100), direct)
            val decision = DirectionalRanker.rank(typed, null, false, data, options)
            return decision to options.first().mWord
        }
        assertEquals(Decision.REPLACE to direct.mWord, choose(1_350_000))
        assertEquals("abqdefh", choose(1_500_000).second)
        data[last] = data[last] or SwipeTypingProximity.CENTERED
        assertEquals("abqdefh", choose(1_350_000).second)
    }

    @Test fun twoWellAimedStrokesNeedMoreThanACloseDictionaryWin() {
        val typed = "abcdef"
        val data = observations(typed)
        val pos = 2 * SwipeTypingProximity.STRIDE
        data[pos + 1] = 'q'.code or (110 shl 21)
        data[pos + SwipeTypingProximity.STRIDE + 1] = 'r'.code or (110 shl 21)
        val pair = candidate("abqref", 380_000, prior = 100)
        fun choose() = DirectionalRanker.rank(typed, null, false, data,
            mutableListOf(pair, candidate("abcdefg", 120_000, prior = 100)))
        assertEquals(Decision.KEEP, choose())
        data[pos] = 'c'.code
        data[pos + SwipeTypingProximity.STRIDE] = 'd'.code
        assertTrue(choose().requestsCorrection)
    }

    @Test fun aSeparatedSlipNeedsBothPhysicalAndDictionarySupport() {
        val typed = "axcdfg"
        val data = observations(typed)
        val pos = SwipeTypingProximity.STRIDE
        data[pos] = 'x'.code or SwipeTypingProximity.FLICK
        data[pos + 1] = 'b'.code or (140 shl 21)
        fun choose(prior: Int) = DirectionalRanker.rank(typed, null, false, data, mutableListOf(
            candidate("abcdefg", 200_000, prior = prior), candidate("axcdfgs", -80_000, prior = 20)))
        assertEquals(Decision.REPLACE, choose(100))
        assertEquals(Decision.KEEP, choose(99))
        data[pos] = data[pos] or SwipeTypingProximity.CENTERED
        assertEquals(Decision.KEEP, choose(100))
    }
}
