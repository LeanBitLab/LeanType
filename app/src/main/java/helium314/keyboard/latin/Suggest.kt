/*
 * Copyright (C) 2008 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin

import android.text.TextUtils
import android.util.LruCache
import com.android.inputmethod.latin.utils.BinaryDictionaryUtils
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.DirectionalRanker.Decision
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.calculator.MathEvaluator
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.define.DecoderSpecificConstants.SHOULD_AUTO_CORRECT_USING_NON_WHITE_LISTED_SUGGESTION
import helium314.keyboard.latin.define.DecoderSpecificConstants.SHOULD_REMOVE_PREVIOUSLY_REJECTED_SUGGESTION
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.AutoCorrectionUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.RevertedCorrectionHistory
import helium314.keyboard.latin.utils.SuggestionResults
import helium314.keyboard.latin.utils.TextExpanderUtils
import helium314.keyboard.latin.utils.ExecutorUtils
import java.util.concurrent.atomic.AtomicInteger
import java.util.Locale
import kotlin.math.min

/**
 * This class loads a dictionary and provides a list of suggestions for a given sequence of
 * characters. This includes corrections and completions.
 */
class Suggest(private val mDictionaryFacilitator: DictionaryFacilitator) {
    private var mAutoCorrectionThreshold = 0f
    private val mPlausibilityThreshold = 0f
    // Use LRU cache with size limit instead of HashMap to avoid clearing and preserve frequently used entries
    // Cache size of 50 should cover most typing scenarios while limiting memory usage
    private val nextWordSuggestionsCache = object : LruCache<NgramContext, SuggestionResults>(50) {
        override fun entryRemoved(evicted: Boolean, key: NgramContext, oldValue: SuggestionResults, newValue: SuggestionResults?) {
            // Optionally log evicted entries for debugging
        }
    }
    // Cached scoreLimit to avoid repeated Settings lookups in hot path
    // The read-then-write of (mLastScoreLimitUpdateTime, mCachedScoreLimitForAutocorrect)
    // is guarded by `synchronized(this)` in shouldBeAutoCorrected() to make the update atomic
    // when called from multiple threads (e.g. main IME thread + SuggestionSpan / TextClassifier).
    @Volatile private var mCachedScoreLimitForAutocorrect = 0
    @Volatile private var mLastScoreLimitUpdateTime = 0L

    // cache cleared whenever LatinIME.loadSettings is called, notably on changing layout and switching input fields
    fun clearNextWordSuggestionsCache() {
        nextWordSuggestionsCache.evictAll()
        // Also reset scoreLimit cache to force refresh on next use
        synchronized(this) {
            mLastScoreLimitUpdateTime = 0
        }
    }

    /**
     * Set the normalized-score threshold for a suggestion to be considered strong enough that we
     * will auto-correct to this.
     * @param threshold the threshold
     */
    fun setAutoCorrectionThreshold(threshold: Float) {
        mAutoCorrectionThreshold = threshold
    }

    // todo: remove when InputLogic is ready
    fun interface OnGetSuggestedWordsCallback {
        fun onGetSuggestedWords(suggestedWords: SuggestedWords?)
    }

    fun getSuggestedWords(wordComposer: WordComposer, ngramContext: NgramContext, keyboard: Keyboard,
                          settingsValuesForSuggestion: SettingsValuesForSuggestion, isCorrectionEnabled: Boolean,
                          inputStyle: Int, sequenceNumber: Int): SuggestedWords =
        if (wordComposer.isBatchMode()) {
            getSuggestedWordsForBatchInput(wordComposer, ngramContext, keyboard, settingsValuesForSuggestion,
                inputStyle, sequenceNumber)
        } else {
            getSuggestedWordsForNonBatchInput(wordComposer, ngramContext, keyboard, settingsValuesForSuggestion,
                inputStyle, isCorrectionEnabled, sequenceNumber)
        }

    // Retrieves suggestions for non-batch input (typing, recorrection, predictions...)
    // and calls the callback function with the suggestions.
    private fun getSuggestedWordsForNonBatchInput(wordComposer: WordComposer, ngramContext: NgramContext, keyboard: Keyboard,
                      settingsValuesForSuggestion: SettingsValuesForSuggestion, inputStyleIfNotPrediction: Int,
                      isCorrectionEnabled: Boolean, sequenceNumber: Int): SuggestedWords {
        val typedWordString = wordComposer.typedWord
        val resultsArePredictions = !wordComposer.isComposingWord()
        val version = if (wordComposer.hasDirectionalInput()) wordComposer.directionVersion else -1L
        val composed = when {
            typedWordString.isEmpty() -> null
            version < 0 -> wordComposer.getComposedDataSnapshot()
            else -> wordComposer.getComposedDataSnapshot(keyboard.directionalLayout)
        }
        val suggestionResults = if (composed == null)
                getNextWordSuggestions(ngramContext, keyboard, inputStyleIfNotPrediction, settingsValuesForSuggestion)
            else mDictionaryFacilitator.getSuggestionResults(composed, ngramContext, keyboard,
                settingsValuesForSuggestion, SESSION_ID_TYPING, inputStyleIfNotPrediction)
        // filter out blacklisted words
        suggestionResults.removeAll { mDictionaryFacilitator.isBlacklisted(it.mWord) }
        // ponytail: filter out multi-word suggestions if enabled
        if (Settings.getValues().mDisableMultiWordSuggestions) {
            suggestionResults.removeAll { it.mWord.contains(' ') }
        }
        if (!Settings.getValues().mSuggestEmojis) {
            suggestionResults.removeAll { it.isEmoji || it.mSourceDict?.mDictType == Dictionary.TYPE_EMOJI }
        }
        val trailingSingleQuotesCount = StringUtils.getTrailingSingleQuotesCount(typedWordString)
        val suggestionsContainer = getTransformedSuggestedWordInfoList(wordComposer, suggestionResults,
            trailingSingleQuotesCount, mDictionaryFacilitator.mainLocale, keyboard)
        val keyboardShiftMode = keyboard.mId.keyboardCapsMode
        val capitalizedTypedWord = capitalize(typedWordString, keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFT_LOCKED,
            keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFTED, mDictionaryFacilitator.mainLocale)

        val directions = composed?.directions?.takeIf {
            DirectionalRanker.supports(mDictionaryFacilitator.currentLocale.language)
        }
        val confirmed = if (directions != null) DirectionalRanker.preferMainCorrections(suggestionsContainer) else null
        // Keep the original dictionary entry so the user can still choose it.
        val typedWordFirstOccurrenceWordInfo = suggestionsContainer.firstOrNull { it.mWord == capitalizedTypedWord }
        // Look before deduplication. History can mask a dictionary match or its capitalization.
        val recovered = if (directions != null && trailingSingleQuotesCount == 0 && capitalizedTypedWord == typedWordString)
            correctionMaskedByHistory(typedWordString, typedWordFirstOccurrenceWordInfo, wordComposer.wasAutoCapitalized(),
                directions, suggestionsContainer, suggestionResults.mainDictionaryWeight)
        else null
        val firstOccurrenceOfTypedWordInSuggestions = SuggestedWordInfo.removeDupsAndTypedWord(capitalizedTypedWord, suggestionsContainer)
        if (capitalizedTypedWord == typedWordString && !wordComposer.wasShiftedNoLock()
            && !wordComposer.wasAutoCapitalized() && !wordComposer.isAllUpperCase()) {
            removeTitleCaseVariants(typedWordFirstOccurrenceWordInfo, suggestionsContainer, mDictionaryFacilitator.currentLocale)
        }
        makeFirstTwoSuggestionsNonEmoji(suggestionsContainer)
        val spelling = typedWordString.dropLast(trailingSingleQuotesCount)
        promoteMissingApostropheContraction(spelling, typedWordFirstOccurrenceWordInfo, suggestionsContainer)
        val decision = when {
            directions == null -> {
                promoteLikelySlip(spelling, typedWordFirstOccurrenceWordInfo, suggestionsContainer)
                promoteSwappedLetters(spelling, typedWordFirstOccurrenceWordInfo, suggestionsContainer)
                Decision.DEFAULT
            }
            trailingSingleQuotesCount > 0 || spelling.lowercase(Locale.ROOT) in COMMON_CONTRACTIONS -> Decision.DEFAULT
            recovered != null -> {
                suggestionsContainer.removeAll { it.mWord == recovered.mWord }
                suggestionsContainer.add(0, recovered)
                Decision.REPLACE
            }
            else -> DirectionalRanker.rank(spelling, typedWordFirstOccurrenceWordInfo,
                wordComposer.wasAutoCapitalized(), directions, suggestionsContainer,
                mainWeight = suggestionResults.mainDictionaryWeight, confirmed = confirmed)
        }
        promoteExactShortcut(suggestionsContainer)
        applyCapitalSlipCasing(spelling,
            typedWordFirstOccurrenceWordInfo, suggestionsContainer)
        val ruleApplies = trailingSingleQuotesCount == 0
                && promoteRuleCorrection(typedWordString, typedWordFirstOccurrenceWordInfo, suggestionsContainer)
        // corrections already checked against the dictionary, applied without the score checks
        val sureCorrection = ruleApplies || typedWordFirstOccurrenceWordInfo == null && trailingSingleQuotesCount == 0
                && promoteNumberSlip(typedWordString, keyboard, suggestionsContainer)

        // Use the same snapshot as the dictionary, even outside the fitted languages.
        val strokes = composed?.directions
        val leading = suggestionsContainer.firstOrNull()
        val shortcutSupported = if (strokes == null || sureCorrection || !isCorrectionEnabled) null
        else (leading ?: suggestionResults.firstOrNull())?.let { candidate ->
            DictionaryShortcut.allows(capitalizedTypedWord, candidate) { index, from, to ->
                DirectionalRanker.supportsStroke(strokes, index, from, to)
            }
        }

        val (allowsToBeAutoCorrected, hasAutoCorrection) = shouldBeAutoCorrected(
            trailingSingleQuotesCount,
            capitalizedTypedWord,
            leading,
            {
                val first = suggestionsContainer.firstOrNull() ?: suggestionResults.first()
                val suggestions = getNextWordSuggestions(ngramContext, keyboard, inputStyleIfNotPrediction, settingsValuesForSuggestion)
                val suggestionForFirstInContainer = suggestions.firstOrNull { it.mWord == first.word }
                val suggestionForTypedWord = suggestions.firstOrNull { it.mWord == capitalizedTypedWord }
                suggestionForFirstInContainer to suggestionForTypedWord
            },
            isCorrectionEnabled,
            wordComposer,
            suggestionResults,
            firstOccurrenceOfTypedWordInSuggestions,
            typedWordFirstOccurrenceWordInfo,
            decision,
            sureCorrection,
            shortcutSupported
        ) { first, second -> ShortWordGuard.areNeighborKeys(keyboard, first, second) }
        val typedWordInfo = SuggestedWordInfo(capitalizedTypedWord, "", SuggestedWordInfo.MAX_SCORE,
            SuggestedWordInfo.KIND_TYPED, typedWordFirstOccurrenceWordInfo?.mSourceDict ?: Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX , SuggestedWordInfo.NOT_A_CONFIDENCE)
        if (!TextUtils.isEmpty(capitalizedTypedWord)) {
            suggestionsContainer.add(0, typedWordInfo)
        }

        // Inline math calculation: offer calculated result chip if typing an arithmetic expression ending in '='
        val mathMatch = if (Settings.getValues().mInlineMathCalculation) {
            MathEvaluator.evaluateInline(typedWordString)
        } else null
        if (mathMatch != null) {
            val mathSuggestion = SuggestedWordInfo(
                mathMatch.resultFormatted,
                "",
                SuggestedWordInfo.MAX_SCORE,
                SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_USER_TYPED,
                SuggestedWordInfo.NOT_AN_INDEX,
                SuggestedWordInfo.NOT_A_CONFIDENCE
            )
            val insertIdx = if (suggestionsContainer.isNotEmpty()) 1 else 0
            suggestionsContainer.add(insertIdx, mathSuggestion)
        }

        // Text Expander: offer matching expandable text snippet chips in suggestion strip
        val ime = LatinIME.getInstance()
        if (ime != null && TextExpanderUtils.isEnabled(ime) && TextExpanderUtils.isSuggestionsEnabled(ime) && typedWordString.isNotEmpty()) {
            val textBefore = ime.inputLogic.connection.getTextBeforeCursor(50, 0)?.toString() ?: ""
            val matches = TextExpanderUtils.getMatchingSuggestions(
                typedWordString, textBefore, ime, Settings.getValues().mSuggestionsCountInStrip
            )
            // Keep INDEX_OF_AUTO_CORRECTION (index 1) intact when auto-correct is active.
            var insertPos = if (hasAutoCorrection) {
                minOf(2, suggestionsContainer.size)
            } else if (suggestionsContainer.isNotEmpty()) {
                1
            } else {
                0
            }
            for (match in matches) {
                val expanderSuggestion = SuggestedWordInfo(
                    match.template,
                    "",
                    SuggestedWordInfo.MAX_SCORE,
                    SuggestedWordInfo.KIND_SHORTCUT,
                    Dictionary.DICTIONARY_USER_TYPED,
                    SuggestedWordInfo.NOT_AN_INDEX,
                    SuggestedWordInfo.NOT_A_CONFIDENCE,
                    match.previewLabel,
                    match.prefixLength,
                    match.imageUri
                )
                suggestionsContainer.add(insertPos, expanderSuggestion)
                insertPos++
            }
        }

        val suggestionsList = if (SuggestionStripView.DEBUG_SUGGESTIONS && suggestionsContainer.isNotEmpty())
                getSuggestionsInfoListWithDebugInfo(capitalizedTypedWord, suggestionsContainer)
            else suggestionsContainer

        val inputStyle = if (resultsArePredictions) {
            if (suggestionResults.mIsBeginningOfSentence) SuggestedWords.INPUT_STYLE_BEGINNING_OF_SENTENCE_PREDICTION
            else SuggestedWords.INPUT_STYLE_PREDICTION
        } else {
            inputStyleIfNotPrediction
        }

        // If there is an incoming autocorrection, make sure typed word is shown, so user is able to override it.
        // Otherwise, if one of the relevant settings is enabled, show the typed word in the middle.
        // (with mCenterTypedWord, the strip additionally moves the typed word to the middle when there is an autocorrection)
        val indexOfTypedWord = if (hasAutoCorrection) 2 else 1
        val centerTypedWord = Settings.getValues().mCenterSuggestionTextToEnter || Settings.getValues().mCenterTypedWord
        if ((hasAutoCorrection || (centerTypedWord && !wordComposer.isResumed())
                || capitalizedTypedWord != typedWordString)
            && suggestionsList.size >= indexOfTypedWord && !TextUtils.isEmpty(capitalizedTypedWord)) {
            if (typedWordFirstOccurrenceWordInfo != null) {
                addDebugInfo(typedWordFirstOccurrenceWordInfo, capitalizedTypedWord)
                suggestionsList.add(indexOfTypedWord, typedWordFirstOccurrenceWordInfo)
            } else {
                suggestionsList.add(indexOfTypedWord,
                    SuggestedWordInfo(capitalizedTypedWord, "", 0, SuggestedWordInfo.KIND_TYPED,
                        Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)
                )
            }
        }
        val isTypedWordValid = firstOccurrenceOfTypedWordInSuggestions > -1 || (!resultsArePredictions && !allowsToBeAutoCorrected)
        return SuggestedWords(suggestionsList, suggestionResults.mRawSuggestions,
            typedWordInfo, isTypedWordValid, hasAutoCorrection, false, inputStyle, sequenceNumber).also {
                it.directionVersion = version
            }
    }

    // History is learned from committed text, including earlier misses. It can also supply
    // a lowercase variant of a contraction even when the literal itself has never been learned.
    private fun correctionMaskedByHistory(typed: String, literal: SuggestedWordInfo?, autoCaps: Boolean,
                                          data: IntArray, candidates: List<SuggestedWordInfo>,
                                          mainWeight: Float): SuggestedWordInfo? {
        if (literal != null && literal.mSourceDict.mDictType != Dictionary.TYPE_USER_HISTORY) return null
        val locale = mDictionaryFacilitator.currentLocale
        if (locale.language != "en" || typed.length < 3 || !autoCaps && typed.any { it.isUpperCase() }) return null
        val learned = literal ?: candidates.firstOrNull { entry ->
            entry.mSourceDict.mDictType == Dictionary.TYPE_USER_HISTORY &&
                entry.mWord.length == typed.length && entry.mWord[0].isLowerCase() &&
                candidates.any { main -> main.mSourceDict.mDictType == Dictionary.TYPE_MAIN &&
                    main.mWord.firstOrNull()?.isUpperCase() == true && main.mWord.equals(entry.mWord, ignoreCase = true) }
        } ?: return null
        // Consult the dictionaries directly. The spelling cache can include learned words.
        if (learned.mSourceDict.mLocale != locale || mDictionaryFacilitator.localesAndConfidences() != null ||
            candidates.any { isExactShortcut(it) || it.isKindOf(SuggestedWordInfo.KIND_WHITELIST) ||
                it.mWord == learned.mWord && it.mSourceDict.mDictType != Dictionary.TYPE_USER_HISTORY } ||
            mDictionaryFacilitator.isValidSuggestionWord(learned.mWord.lowercase(locale))) return null

        val main = candidates.filterTo(ArrayList()) {
            it.mSourceDict.mDictType == Dictionary.TYPE_MAIN && it.mSourceDict.mLocale == locale
        }
        SuggestedWordInfo.removeDupsAndTypedWord(typed, main)
        val decision = DirectionalRanker.rank(typed, null, autoCaps, data, main, learned = true, mainWeight = mainWeight)
        if (!decision.requestsCorrection) return null
        val chosen = main.first()
        if (literal == null && !chosen.mWord.equals(learned.mWord, ignoreCase = true)) return null
        return chosen
    }

    /** Puts the fixed correction of the typed word first, see [CorrectionRules]. */
    private fun promoteRuleCorrection(typed: String, typedWordInfo: SuggestedWordInfo?,
                                      candidates: MutableList<SuggestedWordInfo>): Boolean {
        val locale = mDictionaryFacilitator.currentLocale
        // A word the user added, an app name, or one of another language ("i" in Polish), stays. A learned word does not:
        // it was often only learned because nothing corrected it.
        val source = typedWordInfo?.mSourceDict
        if (source?.mDictType == Dictionary.TYPE_USER || source?.mDictType == Dictionary.TYPE_APPS
            || (source?.mDictType == Dictionary.TYPE_MAIN && source.mLocale?.language != locale.language)) return false
        val rules = CorrectionRules.forLanguage(Settings.getCurrentContext(), locale.language)
        val word = CorrectionRules.correct(typed, rules, locale) ?: return false
        if (mDictionaryFacilitator.isBlacklisted(word) || RevertedCorrectionHistory.isRecentlyReverted(typed, word)) return false
        candidates.removeAll { it.mWord == word }
        candidates.add(0, SuggestedWordInfo(word, "", SuggestedWordInfo.MAX_SCORE, SuggestedWordInfo.KIND_WHITELIST,
            Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        return true
    }

    /** Puts the word meant by a slip onto the number row first ("w0rld" -> "world"), if there is exactly one. */
    private fun promoteNumberSlip(typed: String, keyboard: Keyboard, candidates: MutableList<SuggestedWordInfo>): Boolean {
        val word = numberSlipWord(typed, { lettersBelow(keyboard, it) }) {
            mDictionaryFacilitator.isValidSpellingWord(it) || mDictionaryFacilitator.isValidSpellingWord(it.lowercase())
        } ?: return false
        if (mDictionaryFacilitator.isBlacklisted(word) || RevertedCorrectionHistory.isRecentlyReverted(typed, word)) return false
        candidates.removeAll { it.mWord == word }
        candidates.add(0, SuggestedWordInfo(word, "", SuggestedWordInfo.MAX_SCORE, SuggestedWordInfo.KIND_CORRECTION,
            Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        return true
    }

    /** Letters on the keys right below the number key of [digit], none without a number row */
    private fun lettersBelow(keyboard: Keyboard, digit: Char): List<Char> {
        val key = keyboard.getKey(digit.code) ?: return emptyList()
        val y = key.y + key.height + key.height / 2
        return listOf(key.x + 1, key.x + key.width / 2, key.x + key.width - 1).mapNotNull { x ->
            keyboard.sortedKeys.firstOrNull { Character.isLetter(it.code) && it.hitBox.contains(x, y) }?.code?.toChar()
        }.distinct()
    }

    // returns [allowsToBeAutoCorrected, hasAutoCorrection]
    internal fun shouldBeAutoCorrected(
        trailingSingleQuotesCount: Int,
        typedWordString: String,
        firstSuggestionInContainer: SuggestedWordInfo?,
        getEmptyWordSuggestions: () -> Pair<SuggestedWordInfo?, SuggestedWordInfo?>,
        isCorrectionEnabled: Boolean,
        wordComposer: WordComposer,
        suggestionResults: SuggestionResults,
        firstOccurrenceOfTypedWordInSuggestions: Int,
        typedWordInfo: SuggestedWordInfo?,
        directionalCorrection: Decision = Decision.DEFAULT,
        sureCorrection: Boolean = false,
        shortcutSupported: Boolean? = null,
        areNeighborKeys: (Char, Char) -> Boolean = { _, _ -> false }
    ): Pair<Boolean, Boolean> {
        val consideredWord = typedWordString.dropLast(trailingSingleQuotesCount)
        if (directionalCorrection == Decision.KEEP && !sureCorrection &&
            firstSuggestionInContainer?.let(::isExactShortcut) != true) return (typedWordInfo == null) to false
        val firstAndTypedEmptyInfos by lazy { getEmptyWordSuggestions() }

        // Use cached scoreLimit to avoid repeated Settings lookups in hot path.
        // The read-then-write is guarded by `synchronized(this)` to make the cache
        // update atomic across threads.
        val scoreLimit: Int = synchronized(this) {
            val currentTime = System.currentTimeMillis()
            if (currentTime - mLastScoreLimitUpdateTime > SCORE_LIMIT_CACHE_UPDATE_INTERVAL_MS) {
                mCachedScoreLimitForAutocorrect = Settings.getValues().mScoreLimitForAutocorrect
                mLastScoreLimitUpdateTime = currentTime
            }
            mCachedScoreLimitForAutocorrect
        }
        // We allow auto-correction if whitelisting is not required or the word is whitelisted,
        // or if the word had more than one char and was not suggested.
        val allowsToBeAutoCorrected: Boolean
        if (directionalCorrection.requestsCorrection || SHOULD_AUTO_CORRECT_USING_NON_WHITE_LISTED_SUGGESTION
                || firstSuggestionInContainer?.isKindOf(SuggestedWordInfo.KIND_WHITELIST) == true
                || (firstSuggestionInContainer != null && isExactShortcut(firstSuggestionInContainer))
                || (consideredWord.length > 1
                    && typedWordInfo?.mSourceDict == null // more than 1 letter and not in dictionary
                    // if the typed word contains @ or ., the suggestion also needs to contain it
                    // (avoid autocorrecting mail addresses, URLs & similar to something different)
                    && (!typedWordString.contains('@') || firstSuggestionInContainer?.mWord?.contains('@') == true)
                    && (!typedWordString.contains('.') || firstSuggestionInContainer?.mWord?.contains('.') == true)
                    )
            ) {
            allowsToBeAutoCorrected = true
        } else if (firstSuggestionInContainer != null && typedWordString.isNotEmpty()) {
            // maybe allow autocorrect, depending on scores and emptyWordSuggestions
            val first = firstAndTypedEmptyInfos.first
            val typed = firstAndTypedEmptyInfos.second
            allowsToBeAutoCorrected = when {
                firstSuggestionInContainer.mScore > scoreLimit -> true // suggestion has good score, allow
                first == null -> false // no autocorrect if first suggestion unknown in this ngram context
                typed == null -> true // allow autocorrect if typed word not known in this ngram context, todo: this may be too aggressive
                else -> first.mScore - typed.mScore > 20 // autocorrect if suggested word has clearly higher score for empty word suggestions
            }
        } else {
            allowsToBeAutoCorrected = false
        }
        // If correction is not enabled, we never auto-correct. This is for example for when
        // the setting "Auto-correction" is "off": we still suggest, but we don't auto-correct.
        val hasAutoCorrection: Boolean
        // a capital hit by accident ("chanGs", "THe") doesn't make an unknown word deliberate
        val capitalSlip = typedWordInfo == null && isCapitalSlip(consideredWord)
                && firstSuggestionInContainer?.let { isOrdinaryWordFor(consideredWord, it.mWord) } == true
        if (!isCorrectionEnabled
            || shortcutSupported == false
            // todo: can some parts be moved to isCorrectionEnabled? e.g. keyboardIdMode only depends on input type
            //  i guess then not mAutoCorrectionEnabledPerUserSettings should be read, but rather some isAutocorrectEnabled()
            // If the word does not allow to be auto-corrected, then we don't auto-correct.
            || !allowsToBeAutoCorrected // If we are doing prediction, then we never auto-correct of course
            || !wordComposer.isComposingWord() // If we don't have suggestion results, we can't evaluate the first suggestion
            // for auto-correction
            || suggestionResults.isEmpty() // If the word has digits, we don't auto-correct because it's likely the word
            // was type with a lot of care, unless the user wants it
            || (wordComposer.hasDigits() && !Settings.getValues().mAutoCorrectWordsWithNumbers && !sureCorrection)
            // If the word is mostly caps, we never auto-correct because this is almost
            // certainly intentional (and careful input)
            || (wordComposer.isMostlyCaps() && !wordComposer.isAllUpperCase() && !capitalSlip) // We never auto-correct when suggestions are resumed because it would be unexpected
            || wordComposer.isResumed() // If we don't have a main dictionary, we never want to auto-correct. The reason
            || (isDeveloperTokenOrSpecialSyntax(consideredWord) && !capitalSlip && directionalCorrection != Decision.REPAIR_DELIMITER)
            // a symbol at the end is typed on purpose, as in "%date%", and a correction would drop it
            || (consideredWord.lastOrNull()?.let { it in "%#$~^" } == true
                && firstSuggestionInContainer?.let { isExactShortcut(it) } != true)
            // never replace a typed word with an emoji, unless the user mapped it as a shortcut. The emoji dictionary
            // is part of the main dictionary, so without a word list emojis can be the only candidates
            || (firstSuggestionInContainer?.isEmoji == true && !isExactShortcut(firstSuggestionInContainer))
            // for this is, the user may have a contact whose name happens to match a valid
            // word in their language, and it will unexpectedly auto-correct. For example, if
            // the user types in English with no dictionary and has a "Will" in their contact
            // list, "will" would always auto-correct to "Will" which is unwanted. Hence, no
            // main dict => no auto-correct. Also, it would probably get obnoxious quickly.
            // TODO: now that we have personalization, we may want to re-evaluate this decision
            || !mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary()
        ) {
            hasAutoCorrection = false
        } else {
            val firstSuggestion = firstSuggestionInContainer ?: suggestionResults.first()
            // the word was checked against the dictionary already, so no score threshold applies
            if (sureCorrection) return true to true
            // Fall back to the keyboard only when the input supplied no per-stroke verdict.
            if (shortcutSupported == null && !DictionaryShortcut.allows(typedWordString, firstSuggestion) { _, from, to ->
                    areNeighborKeys(from, to)
                }) return true to false
            if (suggestionResults.mFirstSuggestionExceedsConfidenceThreshold && firstOccurrenceOfTypedWordInSuggestions != 0) {
                // mFirstSuggestionExceedsConfidenceThreshold is always set to false, so currently this branch is useless
                return true to true
            }

            if (RevertedCorrectionHistory.isRecentlyReverted(consideredWord, firstSuggestion.mWord)) {
                return true to false
            }
            val lowerConsidered = consideredWord.lowercase(Locale.ROOT)
            val expectedContraction = COMMON_CONTRACTIONS[lowerConsidered]
            if (expectedContraction != null && typedWordInfo == null) {
                // If typed word matches a missing-apostrophe contraction (e.g. dont -> don't), correct to it.
                // Only if it is the first suggestion (see promoteMissingApostropheContraction), as auto-correct commits that one.
                if (firstSuggestion.mWord.equals(expectedContraction, ignoreCase = true)) {
                    return true to true
                }
            }

            // Preserve a valid command or path component even if replacing its separator
            // would also produce a dictionary word.
            if (directionalCorrection == Decision.REPAIR_DELIMITER &&
                SwipeTypingProximity.isPathSeparator(consideredWord.first().code) &&
                mDictionaryFacilitator.isValidSpellingWord(consideredWord.substring(1))) return true to false

            // Short words not in the dictionary (e.g. Ab, yt, tg, idk) are often slang or abbreviations: only
            // correct them if there is other evidence than a similar common word, see ShortWordGuard
            if (!directionalCorrection.requestsCorrection && typedWordInfo == null && consideredWord.length <= ShortWordGuard.LENGTH) {
                val isExactOrCaseMatch = firstSuggestion.mWord.equals(consideredWord, ignoreCase = true)
                val isUserHistory = firstSuggestion.mSourceDict?.mDictType == Dictionary.TYPE_USER_HISTORY
                val isWhitelist = firstSuggestion.isKindOf(SuggestedWordInfo.KIND_WHITELIST)
                val isShortcut = firstSuggestion.isKindOf(SuggestedWordInfo.KIND_SHORTCUT) && Settings.getValues().mAutoCorrectShortcuts
                if (!isExactOrCaseMatch && !isUserHistory && !isWhitelist && !isShortcut && expectedContraction == null
                    && !ShortWordGuard.isTypingSlip(consideredWord, firstSuggestion.mWord, areNeighborKeys) {
                        BinaryDictionaryUtils.calcNormalizedScore(consideredWord, firstSuggestion.mWord, firstSuggestion.mScore)
                    }) {
                    return true to false
                }
            }

            // Suppress auto-correcting to a titlecase/uppercase variant when user deliberately typed all lowercase mid-sentence (Issue #482)
            // Only if the lowercase word is valid ("the" -> "The"): when only the capitalized form exists
            // (German nouns, names), correcting the case is wanted
            val isMidSentenceLowercase = typedWordInfo != null
                && !wordComposer.wasShiftedNoLock()
                && !wordComposer.wasAutoCapitalized()
                && !wordComposer.isAllUpperCase()
                && consideredWord.all { !it.isLetter() || it.isLowerCase() }
            if (isMidSentenceLowercase) {
                val isCaseVariantOnly = !firstSuggestion.mWord.equals(consideredWord, ignoreCase = false)
                    && firstSuggestion.mWord.equals(consideredWord, ignoreCase = true)
                val isWhitelist = firstSuggestion.isKindOf(SuggestedWordInfo.KIND_WHITELIST)
                if (isCaseVariantOnly && !isWhitelist) {
                    return true to false
                }
            }

            // Don't turn a word into all caps if it wasn't typed like that: "btw" may be meant as written, even
            // if the dictionary only knows "BTW". It stays available as suggestion.
            if (isAllCapsVariant(consideredWord, firstSuggestion.mWord) && !wordComposer.isAllUpperCase()
                && !isWantedAllCaps(firstSuggestion) && !isExactShortcut(firstSuggestion)) {
                return true to false
            }

            // The user mapped exactly this typed word to a word in the personal dictionary ("fir" -> "for"),
            // so correct it even when the typed word is valid or short
            if (isExactShortcut(firstSuggestion)) {
                return true to true
            }

            // With several languages, a word of one language is easily split into short words of another one
            // ("hotovogratulujem" -> "hot of of rat you men"). Such a split stays available as suggestion.
            if (firstSuggestion.mWord.count { it == ' ' } > 1 && !firstSuggestion.isKindOf(SuggestedWordInfo.KIND_WHITELIST)
                    && mDictionaryFacilitator.localesAndConfidences() != null) { // null for a single language
                return true to false
            }

            // Only relax the default strength for a clear, aligned repair.
            // The stricter setting, explicit vetoes and dictionary checks still apply.
            val threshold = if (directionalCorrection == Decision.RESTORE && typedWordInfo == null &&
                mAutoCorrectionThreshold == Defaults.PREF_AUTO_CORRECT_THRESHOLD)
                mAutoCorrectionThreshold * .5f else mAutoCorrectionThreshold
            if (!AutoCorrectionUtils.suggestionExceedsThreshold(firstSuggestion, consideredWord, threshold)) {
                // Score is too low for autocorrect — but for long words, the normalized score
                // formula penalizes proportionally (weight = 1 - editDist/len), so a single typo
                // in a 12-char word gets unfairly suppressed. Use a relaxed threshold for long words.
                // ponytail: relax limits for misspelled words (not in dictionary) to match Gboard-like behaviour
                val isTypedWordInDict = typedWordInfo != null
                val minScore = if (isTypedWordInDict) (scoreLimit / 2) else (scoreLimit / 4)
                val minLength = if (isTypedWordInDict) 6 else 3
                if (consideredWord.length > minLength && firstSuggestion.mScore > minScore) {
                    val normalizedScore = BinaryDictionaryUtils.calcNormalizedScore(
                        consideredWord, firstSuggestion.mWord, firstSuggestion.mScore)
                    val adjustedThreshold = mAutoCorrectionThreshold *
                        (minLength.toFloat() / consideredWord.length.coerceAtMost(15))
                    if (normalizedScore < adjustedThreshold) {
                        return true to false
                    }
                    // Falls through with adjusted threshold — allow autocorrection
                } else {
                    return true to false
                }
            }
            // We have a high score, so we need to check if this suggestion is in the correct
            // form to allow auto-correcting to it in this language. For details of how this
            // is determined, see #isAllowedByAutoCorrectionWithSpaceFilter.
            val allowed = isAllowedByAutoCorrectionWithSpaceFilter(firstSuggestion)
            if (allowed && !directionalCorrection.requestsCorrection && typedWordInfo != null && typedWordInfo.mScore > scoreLimit) {
                val isExactOrCaseMatch = firstSuggestion.mWord.equals(typedWordString, ignoreCase = true)
                val isWhitelist = firstSuggestion.isKindOf(SuggestedWordInfo.KIND_WHITELIST)
                val isDiacriticMatch = isSameIgnoringAccents(firstSuggestion.mWord, typedWordString)

                // If user typed a completely valid dictionary word, never auto-replace it with a different word or contraction
                // (e.g. "does" -> "doesn't", "do" -> "don't") unless the suggestion is an explicit dictionary whitelist replacement or diacritic variation
                if (!isWhitelist && !isExactOrCaseMatch && !isDiacriticMatch) {
                    return true to false
                }

                // typed word is valid and has good score
                // do not auto-correct if typed word is better match than first suggestion
                val dictLocale = mDictionaryFacilitator.currentLocale
                if (firstSuggestion.mScore < scoreLimit) {
                    // don't allow if suggestion has too low score
                    return true to false
                }
                if (firstSuggestion.mSourceDict.mLocale != typedWordInfo.mSourceDict.mLocale) {
                    // dict locale different -> return the better match
                    return true to (dictLocale == firstSuggestion.mSourceDict.mLocale)
                }
                // the score difference may need tuning, but so far it seems alright
                val firstWordBonusScore =
                    ((if (firstSuggestion.isKindOf(SuggestedWordInfo.KIND_WHITELIST)) 20 else 0) // large bonus because it's wanted by dictionary
                            + (if (StringUtils.isLowerCaseAscii(typedWordString)) 5 else 0) // small bonus because typically only lower case ascii is typed (applies to latin keyboards only)
                            + (if (firstSuggestion.mScore > typedWordInfo.mScore) 5 else 0) // small bonus if score is higher
                            + getLongWordCorrectionBonus(typedWordString, firstSuggestion)) // boost corrections for long words with proportionally small edit distance
                val firstScoreForEmpty = firstAndTypedEmptyInfos.first?.mScore ?: 0
                val typedScoreForEmpty = firstAndTypedEmptyInfos.second?.mScore ?: 0
                // For long words, a single typo is proportionally less significant —
                // reduce the margin needed for the correction to win over the typed word
                val contextMargin = if (typedWordString.length > 6)
                    (20 * 6 / typedWordString.length) else 20
                if (firstScoreForEmpty + firstWordBonusScore >= typedScoreForEmpty + contextMargin) {
                    // first word is clearly better match for this ngram context
                    return true to true
                }
                hasAutoCorrection = false
            } else {
                hasAutoCorrection = allowed
            }
        }
        return allowsToBeAutoCorrected to hasAutoCorrection
    }

    /**
     * For long words (>6 chars), a correction candidate deserves a bonus because
     * a single typo in a 12-char word is proportionally less significant than in a 4-char word.
     * This compensates for the native calcNormalizedScore formula which penalizes longer words.
     */
    private fun getLongWordCorrectionBonus(typed: String, suggestion: SuggestedWordInfo): Int {
        if (typed.length <= 6) return 0
        if (suggestion.isKindOf(SuggestedWordInfo.KIND_CORRECTION)
            || suggestion.isKindOf(SuggestedWordInfo.KIND_WHITELIST)) {
            // Bonus scales with length: 7 chars → 2, 8 → 4, ... 16+ → 20
            return (typed.length - 6).coerceAtMost(10) * 2
        }
        return 0
    }

    // Retrieves suggestions for the batch input
    // and calls the callback function with the suggestions.
    private fun getSuggestedWordsForBatchInput(
        wordComposer: WordComposer,
        ngramContext: NgramContext, keyboard: Keyboard,
        settingsValuesForSuggestion: SettingsValuesForSuggestion,
        inputStyle: Int, sequenceNumber: Int
    ): SuggestedWords {
        val composed = wordComposer.getComposedDataSnapshot()
        val pointers = composed.mInputPointers
        val suggestionResults = if (SwipeDecoder.libraryDecides()) mDictionaryFacilitator.getSuggestionResults(
            composed, ngramContext, keyboard,
            settingsValuesForSuggestion, SESSION_ID_GESTURE, inputStyle
        ) else builtInSwipeResults(pointers, ngramContext, keyboard)
        // filter out blacklisted words
        suggestionResults.removeAll { mDictionaryFacilitator.isBlacklisted(it.mWord) }
        // ponytail: filter out multi-word suggestions if enabled
        if (Settings.getValues().mDisableMultiWordSuggestions) {
            suggestionResults.removeAll { it.mWord.contains(' ') }
        }
        if (!Settings.getValues().mSuggestEmojis) {
            suggestionResults.removeAll { it.isEmoji || it.mSourceDict?.mDictType == Dictionary.TYPE_EMOJI }
        }
        replaceSingleLetterFirstSuggestion(suggestionResults)
        adjustToTooSuggestions(suggestionResults, pointers, keyboard)

        // For transforming words that don't come from a dictionary, because it's our best bet
        val locale = mDictionaryFacilitator.mainLocale
        val suggestionsContainer = ArrayList(suggestionResults)
        val suggestionsCount = suggestionsContainer.size
        val keyboardShiftMode = keyboard.mId.keyboardCapsMode
        val shouldMakeSuggestionsOnlyFirstCharCapitalized = wordComposer.wasShiftedNoLock()
            || keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFTED
        val shouldMakeSuggestionsAllUpperCase = wordComposer.isAllUpperCase()
            || keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFT_LOCKED
        if (shouldMakeSuggestionsOnlyFirstCharCapitalized || shouldMakeSuggestionsAllUpperCase) {
            for (i in 0 until suggestionsCount) {
                val wordInfo = suggestionsContainer[i] ?: continue
                val wordLocale = wordInfo.mSourceDict.mLocale
                val transformedWordInfo = getTransformedSuggestedWordInfo(
                    wordInfo, wordLocale ?: locale, shouldMakeSuggestionsAllUpperCase,
                    shouldMakeSuggestionsOnlyFirstCharCapitalized, 0
                )
                suggestionsContainer[i] = transformedWordInfo
            }
        }
        val rejected: SuggestedWordInfo?
        val firstSuggestion = suggestionsContainer.firstOrNull()
        if (SHOULD_REMOVE_PREVIOUSLY_REJECTED_SUGGESTION && suggestionsContainer.size > 1 && firstSuggestion != null && TextUtils.equals(
                firstSuggestion.mWord,
                wordComposer.getRejectedBatchModeSuggestion()
            )
        ) {
            rejected = suggestionsContainer.removeAt(0)
            suggestionsContainer.add(1, rejected)
        } else {
            rejected = null
        }
        SuggestedWordInfo.removeDupsAndTypedWord(null, suggestionsContainer)
        // Same as for typing: a word swiped mid-sentence without shift should not come out as "Well" or "So"
        if (keyboardShiftMode == WordComposer.CAPS_MODE_OFF && !wordComposer.wasAutoCapitalized()) {
            removeTitleCaseVariants(null, suggestionsContainer, mDictionaryFacilitator.currentLocale)
        }
        makeFirstTwoSuggestionsNonEmoji(suggestionsContainer)
        // Same as for typing: don't commit a swiped word in all caps unless shift lock asks for it
        if (!shouldMakeSuggestionsAllUpperCase) {
            val capitalizeFirst = shouldMakeSuggestionsOnlyFirstCharCapitalized
                || keyboardShiftMode != WordComposer.CAPS_MODE_OFF || wordComposer.wasAutoCapitalized()
            putNonAllCapsFirst(suggestionsContainer, capitalizeFirst, mDictionaryFacilitator.currentLocale)
            if (!capitalizeFirst)
                addLowercaseForm(suggestionsContainer, mDictionaryFacilitator.currentLocale, mDictionaryFacilitator::isLowercaseFormMainDictWord)
        }

        // For some reason some suggestions with MIN_VALUE are making their way here.
        // TODO: Find a more robust way to detect distracters.
        for (i in suggestionsContainer.indices.reversed()) {
            val suggestion = suggestionsContainer[i]
            if (suggestion != null && suggestion.mScore < SUPPRESS_SUGGEST_THRESHOLD) {
                suggestionsContainer.removeAt(i)
            }
        }

        val capitalizedTypedWord = capitalize(wordComposer.typedWord, keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFT_LOCKED,
            keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFTED, locale)
        if (capitalizedTypedWord != wordComposer.typedWord && suggestionsContainer.drop(1).none { it.mWord == capitalizedTypedWord }) {
            suggestionsContainer.add(min(1, suggestionsContainer.size),
                SuggestedWordInfo(capitalizedTypedWord, "", 0, SuggestedWordInfo.KIND_TYPED,
                    Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)
            )
        }

        // In the batch input mode, the most relevant suggested word should act as a "typed word"
        // (typedWordValid=true), not as an "auto correct word" (willAutoCorrect=false).
        // Note that because this method is never used to get predictions, there is no need to
        // modify inputType such in getSuggestedWordsForNonBatchInput.
        val pseudoTypedWordInfo = preferNextWordSuggestion(
            suggestionsContainer.firstOrNull(),
            suggestionsContainer, getNextWordSuggestions(ngramContext, keyboard, inputStyle, settingsValuesForSuggestion), rejected
        )
        val suggestionsList = if (SuggestionStripView.DEBUG_SUGGESTIONS && suggestionsContainer.isNotEmpty()) {
            getSuggestionsInfoListWithDebugInfo(suggestionResults.first().mWord, suggestionsContainer)
        } else {
            suggestionsContainer
        }
        return SuggestedWords(suggestionsList, suggestionResults.mRawSuggestions, pseudoTypedWordInfo, true,
            false, false, inputStyle, sequenceNumber)
    }

    /** get suggestions based on the current ngram context, with an empty typed word (that's what next word suggestions do)  */
    private fun getNextWordSuggestions(ngramContext: NgramContext, keyboard: Keyboard, inputStyle: Int,
                                       settingsValuesForSuggestion: SettingsValuesForSuggestion): SuggestionResults {
        val cachedResults = nextWordSuggestionsCache.get(ngramContext)
        if (cachedResults != null) {
            if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT) {
                Log.i("ScoreAudit", "nextWord: cacheHit=true prevCount=${ngramContext.prevWordCount} isBOS=${ngramContext.isBeginningOfSentenceContext} count=${cachedResults.size}")
            }
            return cachedResults.copy()
        }
        val newResults = mDictionaryFacilitator.getSuggestionResults(ComposedData(InputPointers(1),
            false, ""), ngramContext, keyboard, settingsValuesForSuggestion, SESSION_ID_TYPING, inputStyle)
        // filter out blacklisted words
        newResults.removeAll { mDictionaryFacilitator.isBlacklisted(it.mWord) }
        // ponytail: filter out multi-word suggestions if enabled
        if (Settings.getValues().mDisableMultiWordSuggestions) {
            newResults.removeAll { it.mWord.contains(' ') }
        }
        if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT) {
            Log.i("ScoreAudit", "nextWord: cacheHit=false prevCount=${ngramContext.prevWordCount} isBOS=${ngramContext.isBeginningOfSentenceContext} count=${newResults.size}")
        }
        val mainReady = mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary()
        val mainLoadPending = mDictionaryFacilitator.isMainDictionaryLoadPending()
        val shouldCache = newResults.isNotEmpty() || mainReady || !mainLoadPending
        if (shouldCache) {
            nextWordSuggestionsCache.put(ngramContext, newResults.copy())
        }
        return newResults
    }

    private fun builtInSwipeResults(pointers: InputPointers, ngramContext: NgramContext, keyboard: Keyboard): SuggestionResults {
        val results = SuggestionResults(SuggestedWords.MAX_SUGGESTIONS, ngramContext.isBeginningOfSentenceContext, false)
        val locale = mDictionaryFacilitator.mainLocale
        val source = object : Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN, locale) {}
        for ((word, nats) in SwipeDecoder.decode(pointers, keyboard, SuggestedWords.MAX_SUGGESTIONS)) {
            results.add(SuggestedWordInfo(word, "", swipeScore(nats), SuggestedWordInfo.KIND_CORRECTION,
                source, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        }
        mDictionaryFacilitator.personalizeGestureResults(results, ngramContext.isBeginningOfSentenceContext)
        return results
    }

    // keeps the scale of the gesture library, so the learned bias of a few percent only decides close calls (about 1 nat)
    private fun swipeScore(nats: Float): Int = (1_000_000 + (nats * 30_000).toInt()).coerceAtLeast(1)

    private fun adjustToTooSuggestions(suggestionResults: SuggestionResults, pointers: InputPointers, keyboard: Keyboard) {
        if (suggestionResults.size < 2) return
        val hasLoop = false
        if (!hasLoop) {
            var toInfo: SuggestedWordInfo? = null
            var tooInfo: SuggestedWordInfo? = null
            for (info in suggestionResults) {
                val lower = info.mWord.lowercase(Locale.ROOT)
                if (lower == "to") {
                    toInfo = info
                } else if (lower == "too") {
                    tooInfo = info
                }
            }
            if (toInfo != null && tooInfo != null && tooInfo.mScore >= toInfo.mScore) {
                suggestionResults.remove(toInfo)
                suggestionResults.remove(tooInfo)
                val toScore = tooInfo.mScore
                val tooScore = if (tooInfo.mScore > toInfo.mScore) toInfo.mScore else tooInfo.mScore - 1
                suggestionResults.add(
                    SuggestedWordInfo(
                        toInfo.mWord, toInfo.mPrevWordsContext, toScore,
                        toInfo.mKindAndFlags, toInfo.mSourceDict, toInfo.mIndexOfTouchPointOfSecondWord, toInfo.mAutoCommitFirstWordConfidence
                    )
                )
                suggestionResults.add(
                    SuggestedWordInfo(
                        tooInfo.mWord, tooInfo.mPrevWordsContext, tooScore,
                        tooInfo.mKindAndFlags, tooInfo.mSourceDict, tooInfo.mIndexOfTouchPointOfSecondWord, tooInfo.mAutoCommitFirstWordConfidence
                    )
                )
            }
        }
    }

    companion object {
        private val TAG: String = Suggest::class.java.simpleName
        private const val SCORE_LIMIT_CACHE_UPDATE_INTERVAL_MS = 100L

        // Session id for {@link #getSuggestedWords(WordComposer,String,ProximityInfo,boolean,int)}.
        // We are sharing the same ID between typing and gesture to save RAM footprint.
        const val SESSION_ID_TYPING = 0
        const val SESSION_ID_GESTURE = 0

        // Close to -2**31
        private const val SUPPRESS_SUGGEST_THRESHOLD = -2000000000

        private const val MAXIMUM_AUTO_CORRECT_LENGTH_FOR_GERMAN = 12
        private val sLanguageToMaximumAutoCorrectionWithSpaceLength = hashMapOf(Locale.GERMAN.language to MAXIMUM_AUTO_CORRECT_LENGTH_FOR_GERMAN)

        private val COMMON_CONTRACTIONS = mapOf(
            "dont" to "don't", "cant" to "can't", "wont" to "won't",
            "im" to "I'm", "ive" to "I've", "id" to "I'd",
            "theyre" to "they're", "youre" to "you're", "weve" to "we've", "theyve" to "they've",
            "isnt" to "isn't", "arent" to "aren't", "wasnt" to "wasn't", "werent" to "weren't",
            "couldnt" to "couldn't", "shouldnt" to "shouldn't", "wouldnt" to "wouldn't",
            "didnt" to "didn't", "doesnt" to "doesn't", "hadnt" to "hadn't",
            "havent" to "haven't", "hasnt" to "hasn't", "whats" to "what's", "thats" to "that's",
            "theres" to "there's", "heres" to "here's", "wheres" to "where's", "whos" to "who's",
            "lets" to "let's", "itll" to "it'll", "youll" to "you'll", "theyll" to "they'll"
        )

        /**
         * For a word typed in lowercase without shift, removes title-case candidates ("Of", "If") whose lowercase
         * form is the valid typed word or another candidate. Such a candidate is only kept if it is from the
         * language currently typed and its lowercase form comes from another language (English "I" vs Polish "i").
         * [typedWordInfo] is the dictionary entry of the typed word, null if the typed word is not valid.
         */
        /** A personal dictionary shortcut whose key is exactly the typed word, with "Auto-correct shortcuts" on */
        fun isExactShortcut(info: SuggestedWordInfo): Boolean =
            info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT) && info.isExactMatch
                // other dictionaries have shortcuts too, e.g. the emoji dictionary maps keywords to emojis
                && info.mSourceDict.mDictType == Dictionary.TYPE_USER
                && Settings.getValues().mAutoCorrectShortcuts

        /** Moves an exact shortcut first, as auto-correction commits the first suggestion */
        // public for testing
        fun promoteExactShortcut(candidates: MutableList<SuggestedWordInfo>) {
            val index = candidates.indexOfFirst { isExactShortcut(it) }
            if (index > 0) candidates.add(0, candidates.removeAt(index))
        }

        // public for testing
        fun removeTitleCaseVariants(typedWordInfo: SuggestedWordInfo?, candidates: MutableList<SuggestedWordInfo>, currentLocale: Locale) {
            if (candidates.none { it.mWord.isNotEmpty() && it.mWord[0].isUpperCase() }) return
            val lowercaseEntries = candidates.filterTo(ArrayList(candidates.size + 1)) {
                it.mWord.none { c -> c.isUpperCase() }
            }
            if (typedWordInfo != null) lowercaseEntries.add(typedWordInfo)
            if (lowercaseEntries.isEmpty()) return
            candidates.removeAll { info ->
                val word = info.mWord
                if (word.isEmpty() || !word[0].isUpperCase()) return@removeAll false
                // a correction the dictionary asks for, like "i" to "I" (#961)
                if (info.isKindOf(SuggestedWordInfo.KIND_WHITELIST)) return@removeAll false
                val hasMoreCapitals = hasCapitalAfterFirst(word)
                // all caps ("NOW") is only dropped below when its lowercase form is at least as likely, so "OK" stays
                val isAllCaps = hasMoreCapitals && word.none { it.isLowerCase() }
                if (hasMoreCapitals && !isAllCaps) return@removeAll false
                val locale = info.mSourceDict.mLocale
                // lowercase with ROOT too, as e.g. Turkish lowercases "I" to dotless "ı"
                val root = word.lowercase(Locale.ROOT)
                val local = if (locale == null || locale == Locale.ROOT) root else word.lowercase(locale)
                lowercaseEntries.any { (it.mWord == root || it.mWord == local)
                        && (it.mSourceDict.mLocale == locale || locale != currentLocale)
                        && (!isAllCaps || it.mScore >= info.mScore) }
            }
        }

        /**
         * Moves the contraction for a typed word that misses the apostrophe ("didnt" -> "didn't") to the first
         * position, as auto-correct commits the first suggestion. Nothing is moved if the typed word is valid.
         */
        // public for testing
        fun promoteMissingApostropheContraction(consideredWord: String, typedWordInfo: SuggestedWordInfo?,
                                                candidates: MutableList<SuggestedWordInfo>) {
            if (typedWordInfo != null) return
            val contraction = COMMON_CONTRACTIONS[consideredWord.lowercase(Locale.ROOT)] ?: return
            val index = candidates.indexOfFirst { it.mWord.equals(contraction, ignoreCase = true) }
            if (index > 0) candidates.add(0, candidates.removeAt(index))
        }

        /** Moves a swapped-letter candidate of an unknown short word to the front, see [ShortWordGuard.swapToPromote] */
        private fun promoteSwappedLetters(typed: String, typedWordInfo: SuggestedWordInfo?,
                                          candidates: MutableList<SuggestedWordInfo>) {
            val first = candidates.firstOrNull() ?: return
            if (typedWordInfo != null || first.isKindOf(SuggestedWordInfo.KIND_WHITELIST)
                    || first.isKindOf(SuggestedWordInfo.KIND_SHORTCUT) || first.mWord.contains('\'')) return
            // the user's own words stay first
            val dictType = first.mSourceDict.mDictType
            if (dictType == Dictionary.TYPE_USER || dictType == Dictionary.TYPE_USER_HISTORY) return
            val index = ShortWordGuard.swapToPromote(typed, candidates.map { it.mWord }) {
                BinaryDictionaryUtils.calcNormalizedScore(typed, candidates[it].mWord, candidates[it].mScore)
            }
            if (index > 0) candidates.add(0, candidates.removeAt(index))
        }

        /**
         * Moves a candidate that explains an unknown typed word much better than the first one to the front,
         * see [LikelySlip]. Only the next two candidates are considered. Dictionary replacements, shortcuts, contractions
         * and the user's own words stay first.
         */
        // public for testing
        fun promoteLikelySlip(typed: String, typedWordInfo: SuggestedWordInfo?, candidates: MutableList<SuggestedWordInfo>) {
            val first = candidates.firstOrNull() ?: return
            if (typedWordInfo != null || first.isKindOf(SuggestedWordInfo.KIND_WHITELIST)
                    || first.isKindOf(SuggestedWordInfo.KIND_SHORTCUT) || first.mWord.contains('\'')) return
            // the user's own words stay first
            val dictType = first.mSourceDict.mDictType
            if (dictType == Dictionary.TYPE_USER || dictType == Dictionary.TYPE_USER_HISTORY) return
            val index = (1..minOf(2, candidates.lastIndex)).firstOrNull {
                val other = candidates[it]
                LikelySlip.isBetterExplanation(typed, first.mWord, first.mScore, other.mWord, other.mScore)
            } ?: return
            candidates.add(0, candidates.removeAt(index))
        }

        /** Whether [word] is [typed] written in all caps. A single capital letter like "I" does not count. */
        private fun isAllCapsVariant(typed: String, word: String): Boolean =
            word != typed && word.equals(typed, ignoreCase = true)
                && word.count { it.isUpperCase() } > 1 && word.none { it.isLowerCase() }

        /** Whether the all caps form was asked for: a dictionary replacement, or added to the personal dictionary */
        private fun isWantedAllCaps(info: SuggestedWordInfo): Boolean =
            info.isKindOf(SuggestedWordInfo.KIND_WHITELIST) || info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)
                || info.mSourceDict.mDictType == Dictionary.TYPE_USER

        /**
         * If the first candidate is all caps ("TV"), puts the same word without all caps ("tv", or "Tv" with
         * [capitalizeFirst]) in front of it. The all caps word stays available as the next suggestion.
         */
        // public for testing
        fun putNonAllCapsFirst(candidates: MutableList<SuggestedWordInfo>, capitalizeFirst: Boolean, currentLocale: Locale) {
            val first = candidates.firstOrNull() ?: return
            val locale = first.mSourceDict.mLocale ?: currentLocale
            val lowercase = first.mWord.lowercase(locale)
            val word = if (capitalizeFirst) lowercase.replaceFirstChar { it.titlecase(locale) } else lowercase
            if (!isAllCapsVariant(word, first.mWord) || isWantedAllCaps(first)) return
            candidates.removeAll { it.mWord == word }
            candidates.add(0, SuggestedWordInfo(word, first.mPrevWordsContext, first.mScore, first.mKindAndFlags,
                first.mSourceDict, first.mIndexOfTouchPointOfSecondWord, first.mAutoCommitFirstWordConfidence))
        }

        /**
         * If the first candidate of a swipe is capitalized ("Unternehmen") and also a word in lowercase, puts the
         * lowercase word second. The swipe engine only knows the more frequent form of such words (#1243).
         */
        // public for testing
        fun addLowercaseForm(candidates: MutableList<SuggestedWordInfo>, currentLocale: Locale, isLowercaseFormValid: (String) -> Boolean) {
            val first = candidates.firstOrNull() ?: return
            val word = first.mWord
            if (word.length < 2 || !word[0].isUpperCase() || word.drop(1).any { it.isUpperCase() }) return
            if (!isLowercaseFormValid(word)) return
            val lowercase = word.lowercase(first.mSourceDict.mLocale ?: currentLocale)
            candidates.removeAll { it.mWord == lowercase }
            candidates.add(1, SuggestedWordInfo(lowercase, first.mPrevWordsContext, (first.mScore - 1).coerceAtLeast(1), first.mKindAndFlags,
                first.mSourceDict, first.mIndexOfTouchPointOfSecondWord, first.mAutoCommitFirstWordConfidence))
        }

        private fun hasCapitalAfterFirst(word: String) = (1 until word.length).any { word[it].isUpperCase() }

        /** Words such as "chanGs", "ChanGs" and "THe" have exactly one capital after the first letter. */
        private fun isCapitalSlip(word: String) = word.length >= 3 && word.all { it.isLetter() || it == '\'' }
                && (1 until word.length).count { word[it].isUpperCase() } == 1

        /** No capitals besides a first one the typed word has too, so no name like "iPhone" or "McDonald" */
        private fun isOrdinaryWordFor(typed: String, word: String) =
            word.isNotEmpty() && !hasCapitalAfterFirst(word) && (typed[0].isUpperCase() || !word[0].isUpperCase())

        /** Suggestions for "THe" or "ChanGs" come in lowercase, keep the first capital the user typed */
        private fun applyCapitalSlipCasing(typed: String, typedWordInfo: SuggestedWordInfo?,
                                           candidates: MutableList<SuggestedWordInfo>) {
            if (typedWordInfo != null || !isCapitalSlip(typed) || !typed[0].isUpperCase()) return
            val first = candidates.firstOrNull() ?: return
            if (!isOrdinaryWordFor(typed, first.mWord)) return
            candidates[0] = SuggestedWordInfo(first.mWord.replaceFirstChar { it.titlecase() }, first.mPrevWordsContext,
                first.mScore, first.mKindAndFlags, first.mSourceDict, first.mIndexOfTouchPointOfSecondWord,
                first.mAutoCommitFirstWordConfidence)
        }

        /**
         * [typed] with its one digit replaced by a letter below that number key, if exactly one of those is a word.
         * Words shorter than 4 or starting with a digit are left alone ("mp3", "3rd").
         */
        // public for testing
        fun numberSlipWord(typed: String, lettersBelow: (Char) -> List<Char>, isWord: (String) -> Boolean): String? {
            val index = typed.indexOfFirst { it.isDigit() }
            if (typed.length < 4 || index < 1 || typed.withIndex().any { it.index != index && !it.value.isLetter() }) return null
            val allCaps = typed.all { !it.isLetter() || it.isUpperCase() }
            return lettersBelow(typed[index])
                .map { typed.substring(0, index) + (if (allCaps) it.uppercaseChar() else it.lowercaseChar()) + typed.substring(index + 1) }
                .singleOrNull(isWord)
        }

        private val ORDINAL = Regex("\\d+(st|nd|rd|th)", RegexOption.IGNORE_CASE)

        private fun isDeveloperTokenOrSpecialSyntax(word: String): Boolean {
            if (word.isEmpty()) return false
            // numbers and ordinals are meant as typed, also with auto-correction of numbers
            if (word.all { it.isDigit() } || ORDINAL.matches(word)) return true
            if (word.startsWith('#') || word.startsWith('@') || word.startsWith('/') || word.startsWith('.')) return true
            if (word.contains('/') || word.contains('\\') || word.contains('.') || word.contains('_') || word.contains('-')) return true
            var hasLower = false
            for (i in 0 until word.length) {
                val c = word[i]
                if (c.isLowerCase()) {
                    hasLower = true
                } else if (hasLower && c.isUpperCase()) {
                    return true
                }
            }
            return false
        }

        private fun stripAccents(s: String): String {
            var hasAccents = false
            for (i in s.indices) {
                if (s[i].code > 127) {
                    hasAccents = true
                    break
                }
            }
            if (!hasAccents) return s

            val norm = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            val clean = java.lang.StringBuilder(norm.length)
            for (i in norm.indices) {
                val c = norm[i]
                if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) {
                    clean.append(c)
                }
            }
            return clean.toString()
        }

        private fun isSameIgnoringAccents(a: String, b: String): Boolean {
            if (a.equals(b, ignoreCase = true)) return true
            return stripAccents(a).equals(stripAccents(b), ignoreCase = true)
        }

        private fun getTransformedSuggestedWordInfoList(
            wordComposer: WordComposer, results: SuggestionResults,
            trailingSingleQuotesCount: Int, defaultLocale: Locale, keyboard: Keyboard
        ): ArrayList<SuggestedWordInfo> {
            val keyboardShiftMode = keyboard.mId.keyboardCapsMode
            val shouldMakeSuggestionsAllUpperCase = wordComposer.isAllUpperCase() && !wordComposer.isResumed()
                || keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFT_LOCKED
            val shouldMakeSuggestionsOnlyFirstCharCapitalized = wordComposer.isOrWillBeOnlyFirstCharCapitalized()
                || keyboardShiftMode == WordComposer.CAPS_MODE_MANUAL_SHIFTED
            // Leave room for the typed word and the copy shown alongside a correction.
            val suggestionsContainer = ArrayList<SuggestedWordInfo>(results.size + 2)
            val transform = shouldMakeSuggestionsOnlyFirstCharCapitalized || shouldMakeSuggestionsAllUpperCase ||
                trailingSingleQuotesCount != 0
            for (info in results) {
                suggestionsContainer.add(if (transform) getTransformedSuggestedWordInfo(
                    info, info.mSourceDict.mLocale ?: defaultLocale,
                    shouldMakeSuggestionsAllUpperCase, shouldMakeSuggestionsOnlyFirstCharCapitalized,
                    trailingSingleQuotesCount
                ) else info)
            }
            return suggestionsContainer
        }

        private fun getSuggestionsInfoListWithDebugInfo(
            typedWord: String, suggestions: ArrayList<SuggestedWordInfo>
        ): ArrayList<SuggestedWordInfo> {
            val suggestionsSize = suggestions.size
            val suggestionsList = ArrayList<SuggestedWordInfo>(suggestionsSize)
            for (cur in suggestions) {
                addDebugInfo(cur, typedWord)
                suggestionsList.add(cur)
            }
            return suggestionsList
        }

        fun addDebugInfo(wordInfo: SuggestedWordInfo?, typedWord: String) {
            if (!SuggestionStripView.DEBUG_SUGGESTIONS || wordInfo == null)
                return
            val normalizedScore = BinaryDictionaryUtils.calcNormalizedScore(typedWord, wordInfo.toString(), wordInfo.mScore)
            val scoreInfoString: String
            val dict = wordInfo.mSourceDict.mDictType + ":" + wordInfo.mSourceDict.mLocale
            scoreInfoString = if (normalizedScore > 0) {
                String.format(Locale.ROOT, "%d (%4.2f), %s", wordInfo.mScore, normalizedScore, dict)
            } else {
                String.format(Locale.ROOT, "%d, %s", wordInfo.mScore, dict)
            }
            wordInfo.debugString = scoreInfoString
        }

        /**
         * Computes whether this suggestion should be blocked or not in this language
         *
         * This function implements a filter that avoids auto-correcting to suggestions that contain
         * spaces that are above a certain language-dependent character limit. In languages like German
         * where it's possible to concatenate many words, it often happens our dictionary does not
         * have the longer words. In this case, we offer a lot of unhelpful suggestions that contain
         * one or several spaces. Ideally we should understand what the user wants and display useful
         * suggestions by improving the dictionary and possibly having some specific logic. Until
         * that's possible we should avoid displaying unhelpful suggestions. But it's hard to tell
         * whether a suggestion is useful or not. So at least for the time being we block
         * auto-correction when the suggestion is long and contains a space, which should avoid the
         * worst damage.
         * This function is implementing that filter. If the language enforces no such limit, then it
         * always returns true. If the suggestion contains no space, it also returns true. Otherwise,
         * it checks the length against the language-specific limit.
         *
         * @param info the suggestion info
         * @return whether it's fine to auto-correct to this.
         */
        private fun isAllowedByAutoCorrectionWithSpaceFilter(info: SuggestedWordInfo): Boolean {
            val locale = info.mSourceDict.mLocale ?: return true
            val maximumLengthForThisLanguage = sLanguageToMaximumAutoCorrectionWithSpaceLength[locale.language]
                ?: return true // This language does not enforce a maximum length to auto-correction
            return (info.mWord.length <= maximumLengthForThisLanguage
                    || -1 == info.mWord.indexOf(Constants.CODE_SPACE.toChar()))
        }

        // public for testing
        fun getTransformedSuggestedWordInfo(
            wordInfo: SuggestedWordInfo, locale: Locale, isAllUpperCase: Boolean,
            isOnlyFirstCharCapitalized: Boolean, trailingSingleQuotesCount: Int
        ): SuggestedWordInfo {
            var capitalizedWord = capitalize(wordInfo.mWord, isAllUpperCase, isOnlyFirstCharCapitalized, locale)
            // Appending quotes is here to help people quote words. However, it's not helpful
            // when they type words with quotes toward the end like "it's" or "didn't", where
            // it's more likely the user missed the last character (or didn't type it yet).
            val quotesToAppend = (trailingSingleQuotesCount
                    - if (-1 == wordInfo.mWord.indexOf(Constants.CODE_SINGLE_QUOTE.toChar())) 0 else 1)
            for (i in quotesToAppend - 1 downTo 0) {
                capitalizedWord = "$capitalizedWord'"
            }
            return SuggestedWordInfo(
                capitalizedWord, wordInfo.mPrevWordsContext,
                wordInfo.mScore, wordInfo.mKindAndFlags,
                wordInfo.mSourceDict, wordInfo.mIndexOfTouchPointOfSecondWord,
                wordInfo.mAutoCommitFirstWordConfidence
            )
        }

        private fun capitalize(word: String, isAllUpperCase: Boolean, isOnlyFirstCharCapitalized: Boolean, locale: Locale) =
            if (isAllUpperCase) {
                word.uppercase(locale)
            } else if (isOnlyFirstCharCapitalized) {
                StringUtils.capitalizeFirstCodePoint(word, locale)
            } else {
                word
            }

        // public for testing
        fun makeFirstTwoSuggestionsNonEmoji(words: MutableList<SuggestedWordInfo>) {
            for (i in 0..1) {
                if (words.size > 2 && words[i].isEmoji) {
                    // the next non-emoji after i, so the order of words stays the same
                    val relativeIndex = words.subList(i + 1, words.size).indexOfFirst { !it.isEmoji }
                    if (relativeIndex < 0) break
                    words.add(i, words.removeAt(relativeIndex + i + 1))
                }
            }
        }

        /** reduces score of the first suggestion if next one is close and has more than a single letter  */
        private fun replaceSingleLetterFirstSuggestion(suggestionResults: SuggestionResults) {
            if (suggestionResults.size < 2 || suggestionResults.first().mWord.length != 1) return
            // suppress single letter suggestions if next suggestion is close and has more than one letter
            val iterator: Iterator<SuggestedWordInfo> = suggestionResults.iterator()
            val first = iterator.next()
            val second = iterator.next()
            if (second.mWord.length > 1 && second.mScore > 0.94 * first.mScore) {
                suggestionResults.remove(first) // remove and re-add with lower score
                suggestionResults.add(
                    SuggestedWordInfo(
                        first.mWord, first.mPrevWordsContext, (first.mScore * 0.93).toInt(),
                        first.mKindAndFlags, first.mSourceDict, first.mIndexOfTouchPointOfSecondWord, first.mAutoCommitFirstWordConfidence
                    )
                )
                if (DebugFlags.DEBUG_ENABLED)
                    Log.d(TAG, "reduced score of ${first.mWord} from ${first.mScore}, new first: ${suggestionResults.first().mWord} (${suggestionResults.first().mScore})")
            }
        }

        /** returns new pseudoTypedWordInfo, puts it in suggestionsContainer, modifies nextWordSuggestions */
        private fun preferNextWordSuggestion(
            pseudoTypedWordInfo: SuggestedWordInfo?,
            suggestionsContainer: ArrayList<SuggestedWordInfo>,
            nextWordSuggestions: SuggestionResults, rejected: SuggestedWordInfo?
        ): SuggestedWordInfo? {
            if (pseudoTypedWordInfo == null || !Settings.getValues().mUsePersonalizedDicts || suggestionsContainer.size < 2) {
                return pseudoTypedWordInfo
            }
            val dictType = pseudoTypedWordInfo.mSourceDict.mDictType
            if (dictType != Dictionary.TYPE_MAIN && dictType != Dictionary.TYPE_USER_HISTORY && dictType != Dictionary.TYPE_USER) {
                return pseudoTypedWordInfo
            }
            nextWordSuggestions.removeAll { info: SuggestedWordInfo -> info.mScore < 160 } // we only want reasonably often typed words
            if (nextWordSuggestions.isEmpty()) return pseudoTypedWordInfo

            // for each suggestion, check whether the word was already typed in this ngram context (i.e. is nextWordSuggestion)
            for (suggestion in suggestionsContainer) {
                if (suggestion.mScore < pseudoTypedWordInfo.mScore * 0.90) continue // we only want reasonably good suggestions
                if (suggestion === rejected) continue  // ignore rejected suggestions
                for (nextWordSuggestion in nextWordSuggestions) {
                    if (!nextWordSuggestion.mWord.equals(suggestion.mWord, ignoreCase = true)) continue
                    // if we have a high scoring suggestion in next word suggestions, take it (because it's expected that user might want to type it again)
                    suggestionsContainer.remove(suggestion)
                    suggestionsContainer.add(0, suggestion)
                    if (DebugFlags.DEBUG_ENABLED)
                        Log.d(TAG, "replaced batch word $pseudoTypedWordInfo with $suggestion")
                    return suggestion
                }
            }
            return pseudoTypedWordInfo
        }
    }
}
