/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.provider.UserDictionary
import android.util.LruCache
import com.android.inputmethod.keyboard.ProximityInfo
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.DictionaryFacilitator.DictionaryInitializationListener
import helium314.keyboard.latin.NgramContext.WordInfo
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.common.decapitalize
import helium314.keyboard.latin.common.mightBeEmoji
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.dictionary.AppsBinaryDictionary
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.dictionary.DictionaryStats
import helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary
import helium314.keyboard.latin.dictionary.UserBinaryDictionary
import helium314.keyboard.latin.dictionary.WordConsumer
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.latin.permissions.PermissionsUtil
import helium314.keyboard.latin.personalization.GestureWordBias
import helium314.keyboard.latin.personalization.SessionWordBoost
import helium314.keyboard.latin.personalization.PersonalizationHelper
import helium314.keyboard.latin.personalization.UserHistoryDictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SuggestionResults
import helium314.keyboard.latin.utils.getSecondaryLocales
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.invalidateMissingDictCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Facilitates interaction with different kinds of dictionaries. Provides APIs
 * to instantiate and select the correct dictionaries (based on language and settings),
 * update entries and fetch suggestions.
 *
 *
 * Currently AndroidSpellCheckerService and LatinIME both use DictionaryFacilitator as
 * a client for interacting with dictionaries.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DictionaryFacilitatorImpl : DictionaryFacilitator {
    private var mPrefs: SharedPreferences? = null
    private var mContext: Context? = null
    private var mEnabledDictionariesState: Map<String, Boolean> = emptyMap()
    private var mLoadedDownloadPrefs: Map<String, Any?> = emptyMap()
    @Volatile private var dictionaryGroups = listOf(DictionaryGroup())

    private val initializedMainDictionary = java.util.concurrent.atomic.AtomicBoolean(false)
    private val pendingMainDictionaryLoad = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    private var mLatchForWaitingLoadingMainDictionaries = CountDownLatch(0)

    private fun refreshMainDictionaryReadinessState() {
        val ready = dictionaryGroups.any { group ->
            group.getDict(Dictionary.TYPE_MAIN)?.isInitialized == true
        }
        initializedMainDictionary.set(ready)
    }

    // The library does not deal well with ngram history for auto-capitalized words, so we adjust
    // the ngram context to store next word suggestions for such cases.
    // todo: this is awful, find a better solution / workaround
    //  or remove completely? not sure if it's actually an improvement
    //  should be fixed in the library, but that's not feasible with current user-provides-library approach
    //  added in 12cbd43bda7d0f0cd73925e9cf836de751c32ed0 / https://github.com/Helium314/HeliBoard/issues/135
    private var tryChangingWords = false
    private var changeFrom = ""
    private var changeTo = ""

    private var mLoadedSuggestEmojis: Boolean = false
    private var mLoadedEmojiDictExists: Boolean = false

    private val SPELLING_DICTIONARY_TYPES = arrayOf(
        Dictionary.TYPE_MAIN,
        Dictionary.TYPE_APPS,
        Dictionary.TYPE_USER,
        Dictionary.TYPE_USER_HISTORY
    )

    // Caches for spell checking word validity
    private var mValidSpellingWordReadCache: LruCache<String, Boolean>? = LruCache(500)
    private var mValidSpellingWordWriteCache: LruCache<String, Boolean>? = LruCache(500)

    // Limit parallelism to prevent excessive CPU usage during dictionary operations
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(2))

    override fun setValidSpellingWordReadCache(cache: LruCache<String, Boolean>) {
        mValidSpellingWordReadCache = cache
    }

    override fun setValidSpellingWordWriteCache(cache: LruCache<String, Boolean>) {
        mValidSpellingWordWriteCache = cache
    }

    // judging by usage before adding multilingual typing, this should check primary group locale only
    override fun isForLocale(locale: Locale?): Boolean {
        return locale != null && locale == dictionaryGroups[0].locale
    }

    // Two fields in the same app may share the very same SettingsValues.
    @Volatile private var inputSession = 0

    override fun onStartInput() {
        inputSession++
    }

    override fun onFinishInput() {
        inputSession++
        for (dictGroup in dictionaryGroups) {
            DictionaryFacilitator.ALL_DICTIONARY_TYPES.forEach { dictGroup.getDict(it)?.onFinishInput() }
        }
        // Persist session word boost data on input finish
        sessionWordBoost?.flushIfDirty()
        gestureWordBias?.flushIfDirty()
    }

    private var sessionWordBoost: SessionWordBoost? = null
    private var gestureWordBias: GestureWordBias? = null

    /** Lazily initialize SessionWordBoost when context is available */
    private fun getSessionWordBoost(context: Context): SessionWordBoost {
        return sessionWordBoost ?: SessionWordBoost.getInstance(context).also { sessionWordBoost = it }
    }

    override fun isActive(): Boolean {
        return dictionaryGroups[0].locale.language.isNotEmpty()
    }

    override val mainLocale: Locale
        get() = dictionaryGroups[0].locale

    override val currentLocale: Locale
        get() = currentlyPreferredDictionaryGroup.locale

    override fun usesSameSettings(locales: List<Locale>, apps: Boolean, personalization: Boolean): Boolean {
        val prefs = mPrefs
        if (prefs != null) {
            val currentPrefs = prefs.all.filterKeys { it.startsWith("pref_dict_enabled_") }
                .mapValues { it.value as? Boolean ?: true }
            val currentDownloadPrefs = prefs.all.filterKeys { it.startsWith("pref_dict_download_link_") }
            if (currentPrefs != mEnabledDictionariesState || currentDownloadPrefs != mLoadedDownloadPrefs) {
                return false
            }
        }
        val ctx = mContext ?: return false
        val currentSuggestEmojis = Settings.getValues().mSuggestEmojis
        val currentEmojiDictExists = locales.any { helium314.keyboard.latin.utils.DictionaryInfoUtils.getCachedDictForLocaleAndType(it, Dictionary.TYPE_EMOJI, ctx) != null }
        if (currentSuggestEmojis != mLoadedSuggestEmojis || currentEmojiDictExists != mLoadedEmojiDictExists) {
            return false
        }
        val dictGroup = dictionaryGroups[0] // settings are the same for all groups
        return apps == dictGroup.hasDict(Dictionary.TYPE_APPS)
                && personalization == dictGroup.hasDict(Dictionary.TYPE_USER_HISTORY)
                && locales.size == dictionaryGroups.size
                && locales.none { findDictionaryGroupWithLocale(dictionaryGroups, it) == null }
    }

    // -------------- managing (loading & closing) dictionaries ------------

    override fun resetDictionaries(
        context: Context,
        newLocale: Locale,
        useAppsDict: Boolean,
        usePersonalizedDicts: Boolean,
        forceReloadMainDictionary: Boolean,
        dictNamePrefix: String,
        listener: DictionaryInitializationListener?
    ) {
        invalidateMissingDictCache()
        Log.i(TAG, "resetDictionaries, force reloading main dictionary: $forceReloadMainDictionary")
        mContext = context.applicationContext
        val prefs = context.prefs()
        mPrefs = prefs
        mEnabledDictionariesState = prefs.all.filterKeys { it.startsWith("pref_dict_enabled_") }
            .mapValues { it.value as? Boolean ?: true }
        mLoadedDownloadPrefs = prefs.all.filterKeys { it.startsWith("pref_dict_download_link_") }

        // Initialize session word boost with context if not yet done
        if (sessionWordBoost == null) {
            sessionWordBoost = SessionWordBoost.getInstance(context)
        }
        if (gestureWordBias == null) {
            gestureWordBias = GestureWordBias.getInstance(context)
        }

        val locales = getUsedLocales(newLocale, context)

        val subDictTypesToUse = listOfNotNull(
            Dictionary.TYPE_USER,
            if (useAppsDict) Dictionary.TYPE_APPS else null,
            if (usePersonalizedDicts) Dictionary.TYPE_USER_HISTORY else null
        )

        val (newDictionaryGroups, existingDictsToCleanup) =
            getNewDictGroupsAndDictsToCleanup(locales, subDictTypesToUse, forceReloadMainDictionary, dictNamePrefix, context)

        mLoadedSuggestEmojis = Settings.getValues().mSuggestEmojis
        mLoadedEmojiDictExists = locales.any { helium314.keyboard.latin.utils.DictionaryInfoUtils.getCachedDictForLocaleAndType(it, Dictionary.TYPE_EMOJI, context) != null }

        // Replace Dictionaries.
        val oldDictionaryGroups: List<DictionaryGroup>
        synchronized(this) {
            oldDictionaryGroups = dictionaryGroups
            dictionaryGroups = newDictionaryGroups
            refreshMainDictionaryReadinessState()
            if (hasAtLeastOneUninitializedMainDictionary()) {
                asyncReloadUninitializedMainDictionaries(context, locales, listener)
            }
        }

        listener?.onUpdateMainDictionaryAvailability(hasAtLeastOneInitializedMainDictionary())

        // Clean up old dictionaries in the background to avoid blocking the main thread.
        scope.launch {
            existingDictsToCleanup.forEach { (locale, dictTypes) ->
                val dictGroupToCleanup = findDictionaryGroupWithLocale(oldDictionaryGroups, locale) ?: return@forEach
                for (dictType in dictTypes) {
                    dictGroupToCleanup.closeDict(dictType)
                }
            }
            for (oldGroup in oldDictionaryGroups) {
                oldGroup.cancelScope()
            }
        }

        clearSpellingCaches()
    }

    /** To be called when words were removed. The history removes them in the background, a word checked before that stays valid. */
    private fun clearSpellingCaches() {
        mValidSpellingWordWriteCache?.evictAll()
        mValidSpellingWordReadCache?.evictAll()
    }

    /** creates dictionaryGroups for [newLocales] with given [newSubDictTypes], trying to re-use existing dictionaries.
     * returns the new dictionaryGroups and unused dictionary types by locale */
    private fun getNewDictGroupsAndDictsToCleanup(
        newLocales: Collection<Locale>,
        newSubDictTypes: Collection<String>,
        forceReload: Boolean,
        dictNamePrefix: String,
        context: Context
    ): Pair<List<DictionaryGroup>, Map<Locale, List<String>>> {
        // Gather all dictionaries by locale. We may remove some from the list later.
        val existingDictsToCleanup = HashMap<Locale, MutableList<String>>()
        for (dictGroup in dictionaryGroups) {
            existingDictsToCleanup[dictGroup.locale] = DictionaryFacilitator.ALL_DICTIONARY_TYPES
                .filterTo(mutableListOf()) { dictGroup.hasDict(it) }
        }

        // create new dictionary groups and remove dictionaries to re-use from existingDictsToCleanup
        val newDictionaryGroups = mutableListOf<DictionaryGroup>()
        for (locale in newLocales) {
            // get existing dictionary group for new locale
            val oldDictGroupForLocale = findDictionaryGroupWithLocale(dictionaryGroups, locale)
            val dictTypesToCleanupForLocale = existingDictsToCleanup[locale]

            // create new or re-use already loaded main dict
            val mainDict: Dictionary?
            val currentSuggestEmojis = Settings.getValues().mSuggestEmojis
            val currentEmojiDictExists = helium314.keyboard.latin.utils.DictionaryInfoUtils.getCachedDictForLocaleAndType(locale, Dictionary.TYPE_EMOJI, context) != null
            val forceReloadMain = forceReload || (currentSuggestEmojis != mLoadedSuggestEmojis) || (currentEmojiDictExists != mLoadedEmojiDictExists)

            if (forceReloadMain || oldDictGroupForLocale == null
                || !oldDictGroupForLocale.hasDict(Dictionary.TYPE_MAIN)
            ) {
                mainDict = null // null main dicts will be loaded later in asyncReloadUninitializedMainDictionaries
            } else {
                mainDict = oldDictGroupForLocale.getDict(Dictionary.TYPE_MAIN)
                dictTypesToCleanupForLocale?.remove(Dictionary.TYPE_MAIN)
            }

            // create new or re-use already loaded sub-dicts
            val subDicts: MutableMap<String, ExpandableBinaryDictionary> = HashMap()
            for (subDictType in newSubDictTypes) {
                val subDict: ExpandableBinaryDictionary
                if (forceReload || oldDictGroupForLocale == null
                    || !oldDictGroupForLocale.hasDict(subDictType)
                ) {
                    // Create a new dictionary.
                    subDict = createSubDict(subDictType, context, locale, null, dictNamePrefix) ?: continue
                } else {
                    // Reuse the existing dictionary.
                    subDict = oldDictGroupForLocale.getSubDict(subDictType) ?: continue
                    dictTypesToCleanupForLocale?.remove(subDictType)
                }
                subDicts[subDictType] = subDict
            }
            val newDictGroup = DictionaryGroup(locale, mainDict, subDicts, context)
            newDictionaryGroups.add(newDictGroup)
        }
        return newDictionaryGroups to existingDictsToCleanup
    }

    private fun asyncReloadUninitializedMainDictionaries(
        context: Context, locales: Collection<Locale>, listener: DictionaryInitializationListener?
    ) {
        val latchForWaitingLoadingMainDictionary = CountDownLatch(1)
        mLatchForWaitingLoadingMainDictionaries = latchForWaitingLoadingMainDictionary
        pendingMainDictionaryLoad.set(true)
        scope.launch {
            try {
                val useEmojiDict = Settings.getValues().mSuggestEmojis
                mLoadedSuggestEmojis = useEmojiDict
                mLoadedEmojiDictExists = locales.any { helium314.keyboard.latin.utils.DictionaryInfoUtils.getCachedDictForLocaleAndType(it, Dictionary.TYPE_EMOJI, context) != null }
                val dictGroupsWithNewMainDict = locales.mapNotNull {
                    val dictionaryGroup = findDictionaryGroupWithLocale(dictionaryGroups, it)
                    if (dictionaryGroup == null) {
                        Log.w(TAG, "Expected a dictionary group for $it but none found")
                        return@mapNotNull null // This should never happen
                    }
                    if (dictionaryGroup.getDict(Dictionary.TYPE_MAIN)?.isInitialized == true) null
                    else dictionaryGroup to DictionaryFactory.createMainDictionaryCollection(context, it, useEmojiDict)
                }
                synchronized(this@DictionaryFacilitatorImpl) {
                    dictGroupsWithNewMainDict.forEach { (dictGroup, mainDict) ->
                        // the languages may have changed during the load, then nothing would ever close it
                        if (dictGroup in dictionaryGroups) dictGroup.setMainDict(mainDict) else mainDict.close()
                    }
                    refreshMainDictionaryReadinessState()
                }

                listener?.onUpdateMainDictionaryAvailability(hasAtLeastOneInitializedMainDictionary())
            } catch (e: Throwable) {
                Log.e(TAG, "could not initialize main dictionaries for $locales", e)
            } finally {
                synchronized(this@DictionaryFacilitatorImpl) {
                    // a newer load may still be running
                    if (mLatchForWaitingLoadingMainDictionaries === latchForWaitingLoadingMainDictionary)
                        pendingMainDictionaryLoad.set(false)
                    refreshMainDictionaryReadinessState()
                }
                latchForWaitingLoadingMainDictionary.countDown()
            }
        }
    }

    override fun closeDictionaries() {
        onFinishInput() // the dictionaries will save updates to file
        val dictionaryGroupsToClose: List<DictionaryGroup>
        synchronized(this) {
            dictionaryGroupsToClose = dictionaryGroups
            dictionaryGroups = listOf(DictionaryGroup())
            pendingMainDictionaryLoad.set(false)
            mLatchForWaitingLoadingMainDictionaries.countDown()
            refreshMainDictionaryReadinessState()
        }
        for (dictionaryGroup in dictionaryGroupsToClose) {
            dictionaryGroup.close()
        }
    }

    override fun hasAtLeastOneInitializedMainDictionary(): Boolean =
        initializedMainDictionary.get()

    override fun isMainDictionaryLoadPending(): Boolean =
        pendingMainDictionaryLoad.get()

    override fun hasAtLeastOneUninitializedMainDictionary(): Boolean =
        dictionaryGroups.any { it.getDict(Dictionary.TYPE_MAIN)?.isInitialized != true }

    @Throws(InterruptedException::class)
    override fun waitForLoadingMainDictionaries(timeout: Long, unit: TimeUnit) {
        mLatchForWaitingLoadingMainDictionaries.await(timeout, unit)
    }

    // -------------- actual dictionary stuff like getting suggestions ------------

    /** The "Personalized suggestions" setting: not whether history is loaded, the spell checker never loads it */
    private val usesPersonalizedDicts get() = Settings.getValues().mUsePersonalizedDicts

    override fun addToUserHistory(
        suggestion: String, wasAutoCapitalized: Boolean, ngramContext: NgramContext,
        timeStampInSeconds: Long, blockPotentiallyOffensive: Boolean
    ) {
        val settings = Settings.getValues()
        val field = settings.mInputAttributes
        // Forcing suggestions on does not grant permission to retain the text.
        if (settings.mIncognitoModeEnabled || !field.mShouldShowSuggestions ||
            InputTypeUtils.isUriOrEmailType(field.mInputType) || isBlacklisted(suggestion)) return
        val words = suggestion.splitOnWhitespace().dropLastWhile { it.isEmpty() }
        if (words.any { isMalformedWord(it) }) return

        // Automatic personal entries have their own opt-in, separate from personalized suggestions.
        val autoAdd = settings.mAddToPersonalDictionary && words.size == 1 && field.mIsGeneralTextInput
        val preferredGroup = currentlyPreferredDictionaryGroup
        val lowerCasedSuggestion = suggestion.lowercase(preferredGroup.locale)
        val isMainDictWord = preferredGroup.getDict(Dictionary.TYPE_MAIN)?.isValidWord(lowerCasedSuggestion) == true
        val recordAsAutoCap = wasAutoCapitalized || (suggestion != lowerCasedSuggestion && isMainDictWord)

        // Record in session boost for personalized ranking across restarts
        // the auto-add to the personal dictionary counts words here too, and is a separate opt-in
        if (settings.mUsePersonalizedDicts || autoAdd)
            sessionWordBoost?.recordWord(suggestion, recordAsAutoCap)

        // increase / decrease confidence
        if (words.size == 1) // ignore if more than a single word, which only happens with (badly working) spaceAwareGesture
            adjustConfidences(suggestion, wasAutoCapitalized)

        // A word no dictionary knows is learned the second time, so one typo is not remembered (#1061).
        // The count above is stored, so the second time may be after a restart.
        val isNewUnknownWord = words.size == 1 && suggestion.count { it.isLetter() } > 1 // not emoji or symbols
            && (sessionWordBoost?.getCount(suggestion) ?: 2) < 2
            && dictionaryGroups.none { group -> listOf(suggestion, lowerCasedSuggestion)
                .any { isValidWord(it, DictionaryFacilitator.ALL_DICTIONARY_TYPES, group) } }
        // Update the spelling cache before learning. Words that are not yet added to user history
        // and appear in no other language model are not considered valid.
        if (!isNewUnknownWord) putWordIntoValidSpellingWordCache("addToUserHistory", suggestion)

        var ngramContextForCurrentWord = ngramContext
        for (i in words.indices) {
            if (isNewUnknownWord || !settings.mUsePersonalizedDicts) break
            val currentWord = words[i]
            val wasCurrentWordAutoCapitalized = (i == 0) && wasAutoCapitalized
            val targetGroup = groupForLearning(currentWord)
            // add to history for preferred dictionary group, to avoid mixing languages in history
            addWordToUserHistory(
                targetGroup, ngramContextForCurrentWord, currentWord,
                wasCurrentWordAutoCapitalized, timeStampInSeconds.toInt(), blockPotentiallyOffensive
            )
            ngramContextForCurrentWord = ngramContextForCurrentWord.getNextNgramContext(WordInfo(currentWord))
        }

        // Add word to user dictionary if it is in no other dictionary except user history dictionary (i.e. typed again).
        if (autoAdd && dictionaryGroups[0].hasDict(Dictionary.TYPE_USER)) {
            addToPersonalDictionaryIfInvalidButInHistory(suggestion, wasAutoCapitalized)
        }
    }

    private fun addWordToUserHistory(
        dictionaryGroup: DictionaryGroup, ngramContext: NgramContext, word: String, wasAutoCapitalized: Boolean,
        timeStampInSeconds: Int, blockPotentiallyOffensive: Boolean
    ) {
        if (dictionaryGroup.isBlacklisted(word)) return
        val userHistoryDictionary = dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY) ?: return

        val mainDict = dictionaryGroup.getDict(Dictionary.TYPE_MAIN)
        val mainFreq = mainDict?.getFrequency(word) ?: Dictionary.NOT_A_PROBABILITY
        if (mainFreq == 0 && blockPotentiallyOffensive)
            return
        if (tryChangingWords)
            tryChangingWords = ngramContext.changeWordIfAfterBeginningOfSentence(changeFrom, changeTo)

        val wordToUse: String
        var freqToUse = mainFreq // of wordToUse
        // Check for isBeginningOfSentenceContext too, because not all text fields auto-capitalize in this case.
        // Even if the user capitalizes manually, they most likely don't want the capitalized form suggested.
        if (wasAutoCapitalized || ngramContext.isBeginningOfSentenceContext) {
            val decapitalizedWord = word.decapitalize(dictionaryGroup.locale) // try undoing auto-capitalization
            if (isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroup)
                && !isValidWord(decapitalizedWord, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroup)
            ) {
                // If the word was auto-capitalized and exists only as a capitalized word in the
                // dictionary, then we must not downcase it before registering it. For example,
                // the name of the contacts in start-of-sentence position would come here with the
                // wasAutoCapitalized flag: if we downcase it, we'd register a lower-case version
                // of that contact's name which would end up popping in suggestions.
                wordToUse = word
            } else {
                // If however the word is not in the dictionary, or exists as a de-capitalized word
                // only, then we consider that was a lower-case word that had been auto-capitalized.
                wordToUse = decapitalizedWord
                freqToUse = mainDict?.getFrequency(decapitalizedWord) ?: Dictionary.NOT_A_PROBABILITY
                if (freqToUse == 0 && blockPotentiallyOffensive)
                    return
                tryChangingWords = true
                changeFrom = word
                changeTo = wordToUse
            }
        } else {
            // HACK: We'd like to avoid adding the capitalized form of common words to the User
            // History dictionary in order to avoid suggesting them until the dictionary
            // consolidation is done.
            // TODO: Remove this hack when ready.
            val lowerCasedWord = word.lowercase(dictionaryGroup.locale)
            val lowerCaseFreqInMainDict = mainDict?.getFrequency(lowerCasedWord) ?: Dictionary.NOT_A_PROBABILITY
            wordToUse = if (mainFreq < lowerCaseFreqInMainDict
                && lowerCaseFreqInMainDict >= CAPITALIZED_FORM_MAX_PROBABILITY_FOR_INSERT
            ) {
                // Use lower cased word as the word can be a distracter of the popular word.
                freqToUse = lowerCaseFreqInMainDict
                lowerCasedWord
            } else {
                word
            }
        }
        // We demote unrecognized words (frequency <= 0) by specifying them as "invalid".
        // We don't add words with 0-frequency (assuming they would be profanity etc.).
        val isValid = freqToUse > 0
        UserHistoryDictionary.addToDictionary(userHistoryDictionary, ngramContext, wordToUse, isValid, timeStampInSeconds)
    }

    private val DICTIONARY_TYPES_EXCLUDING_HISTORY = arrayOf(
        Dictionary.TYPE_MAIN,
        Dictionary.TYPE_APPS,
        Dictionary.TYPE_USER
    )

    private fun addToPersonalDictionaryIfInvalidButInHistory(word: String, wasAutoCapitalized: Boolean) {
        if (word.length <= 1 || isMalformedWord(word)) return
        val dictionaryGroup = currentlyPreferredDictionaryGroup
        val userDict = dictionaryGroup.getSubDict(Dictionary.TYPE_USER) ?: return

        val wordToUse = unknownWordToLearn(word, wasAutoCapitalized, dictionaryGroup.locale) {
            isValidWord(it, DICTIONARY_TYPES_EXCLUDING_HISTORY, dictionaryGroup)
        } ?: return // valid word, no reason to auto-add it to personal dict
        if (userDict.isInDictionary(wordToUse))
            return // already in personal dict

        val settings = Settings.getValues()
        val threshold = settings.mAddToPersonalDictThreshold
        val count = sessionWordBoost?.getCount(wordToUse) ?: 1
        val canAdd = count >= threshold

        if (canAdd) {
            val session = inputSession
            val groups = dictionaryGroups
            scope.launch {
                runCatching {
                    if (session != inputSession || groups !== dictionaryGroups ||
                        settings !== Settings.getValues() || isBlacklisted(wordToUse)) return@launch
                    val localeToUse = if (dictionaryGroup.locale.language.isNullOrEmpty()) null else dictionaryGroup.locale
                    UserDictionary.Words.addWord(userDict.mContext, wordToUse, 250, null, localeToUse)
                    userDict.addUnigramEntry(wordToUse, 250, null, 0, false, false, (System.currentTimeMillis() / 1000).toInt())
                    Log.i(TAG, "Added a word to the personal dictionary for locale $localeToUse (typed $count times, threshold $threshold)")
                }.onFailure {
                    Log.w(TAG, "Failed to add a word to the personal dictionary")
                }
            }
        }
    }

    private fun putWordIntoValidSpellingWordCache(caller: String, originalWord: String) {
        if (mValidSpellingWordWriteCache == null)
            return

        val lowerCaseWord = originalWord.lowercase(currentLocale)
        val lowerCaseValid = isValidSpellingWord(lowerCaseWord)
        mValidSpellingWordWriteCache?.put(lowerCaseWord, lowerCaseValid)

        val capitalWord = StringUtils.capitalizeFirstAndDowncaseRest(originalWord, currentLocale)
        val capitalValid = if (lowerCaseValid) {
            true // The lower case form of the word is valid, so the upper case must be valid.
        } else {
            isValidSpellingWord(capitalWord)
        }
        mValidSpellingWordWriteCache?.put(capitalWord, capitalValid)
    }

    override fun adjustConfidences(word: String, wasAutoCapitalized: Boolean) {
        if (dictionaryGroups.size == 1 || word.contains(Constants.WORD_SEPARATOR))
            return

        // if suggestion was auto-capitalized, check against both the suggestion and the de-capitalized suggestion
        val decapitalizedSuggestion = if (wasAutoCapitalized) word.decapitalize(currentLocale) else word
        dictionaryGroups.forEach {
            if (isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, it)) {
                it.increaseConfidence()
                return@forEach
            }
            // also increase confidence if suggestion was auto-capitalized and the lowercase variant it valid
            if (wasAutoCapitalized && isValidWord(decapitalizedSuggestion, DictionaryFacilitator.ALL_DICTIONARY_TYPES, it))
                it.increaseConfidence()
            else it.decreaseConfidence()
        }
    }

    /** the dictionaryGroup with most confidence, first group when tied  */
    private val currentlyPreferredDictionaryGroup: DictionaryGroup get() = dictionaryGroups.maxBy { it.confidence }

    /** the only dictionary group, or the dictionaryGroup confidence >= DictionaryGroup.MAX_CONFIDENCE if all others have 0 */
    private val clearlyPreferredDictionaryGroup: DictionaryGroup? get() {
        if (dictionaryGroups.size == 1) return dictionaryGroups.first() // confidence not used if we only have a single group

        val preferred = currentlyPreferredDictionaryGroup
        if (preferred.confidence < DictionaryGroup.MAX_CONFIDENCE) return null
        if (dictionaryGroups.any { it.confidence > 0 && it !== preferred })
            return null
        return preferred
    }

    private fun groupForLearning(word: String): DictionaryGroup {
        val preferred = currentlyPreferredDictionaryGroup
        if (dictionaryGroups.size <= 1) return preferred
        fun belongsTo(group: DictionaryGroup): Boolean =
            isValidWord(word, DICTIONARY_TYPES_EXCLUDING_HISTORY, group)
                || isValidWord(word.lowercase(group.locale), DICTIONARY_TYPES_EXCLUDING_HISTORY, group)
        if (belongsTo(preferred)) return preferred
        return dictionaryGroups.filter { it !== preferred && belongsTo(it) }
            .maxByOrNull { it.confidence } ?: preferred
    }

    override fun unlearnFromUserHistory(word: String, ngramContext: NgramContext, timeStampInSeconds: Long, eventType: Int) {
        // TODO: Decide whether or not to remove the word on EVENT_BACKSPACE.
        if (eventType != Constants.EVENT_BACKSPACE) {
            for (group in dictionaryGroups) {
                group.getSubDict(Dictionary.TYPE_USER_HISTORY)?.removeUnigramEntryDynamically(word)
            }
            clearSpellingCaches()
        }
        sessionWordBoost?.removeWord(word)
    }

    override fun getAllMainDictionaryWordsWithFrequency(): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        val dictGroup = dictionaryGroups.firstOrNull() ?: return emptyMap()
        val mainDict = dictGroup.getDict(Dictionary.TYPE_MAIN)
        if (mainDict != null) {
            result.putAll(mainDict.getAllWordsWithFrequency())
        }
        val userHistoryDict = dictGroup.getSubDict(Dictionary.TYPE_USER_HISTORY)
        if (userHistoryDict != null) {
            result.putAll(userHistoryDict.getAllWordsWithFrequency())
        }
        val userDict = dictGroup.getSubDict(Dictionary.TYPE_USER)
        if (userDict != null) {
            result.putAll(userDict.getAllWordsWithFrequency())
        }
        return result;
    }

    override fun forEachWord(dictType: String, consumer: WordConsumer) {
        dictionaryGroups.forEach { group ->
            group.getSubDict(dictType)?.let {
                it.awaitChanges()
                it.forEachWord(consumer)
            }
        }
    }

    private enum class Weights(val main: Float, val history: Float, val user: Float, val predictionBoost: Int) {
        DICTIONARY(1.10f, 0.75f, 1f, 0),
        CONSERVATIVE(1.05f, 0.85f, 1f, 16),
        BALANCED(1f, 1f, 1f, 32),
        PERSONALIZED(0.95f, 1.15f, 1.20f, 48),
        HIGHLY_PERSONALIZED(0.90f, 1.30f, 1.40f, 64);

        companion object {
            fun forBalance(balance: Int) = when (balance) {
                Settings.SUGGESTION_BALANCE_DICTIONARY_FOCUSED -> Weights.DICTIONARY
                Settings.SUGGESTION_BALANCE_CONSERVATIVE -> Weights.CONSERVATIVE
                Settings.SUGGESTION_BALANCE_PERSONALIZED -> Weights.PERSONALIZED
                Settings.SUGGESTION_BALANCE_HIGHLY_PERSONALIZED -> Weights.HIGHLY_PERSONALIZED
                else -> Weights.BALANCED
            }
        }
    }

    override fun getSuggestionResults(
        composedData: ComposedData, ngramContext: NgramContext, keyboard: Keyboard,
        settingsValuesForSuggestion: SettingsValuesForSuggestion, sessionId: Int, inputStyle: Int
    ): SuggestionResults {
        val proximityInfo = keyboard.proximityInfo
        val weightOfLangModelVsSpatialModel = floatArrayOf(Dictionary.NOT_A_WEIGHT_OF_LANG_MODEL_VS_SPATIAL_MODEL)

        val dictGroups = dictionaryGroups
        if (dictGroups.isEmpty()) {
            return SuggestionResults(SuggestedWords.MAX_SUGGESTIONS, ngramContext.isBeginningOfSentenceContext, false)
        }
        val waitForOtherDicts = if (dictGroups.size <= 1) null else CountDownLatch(dictGroups.size - 1)
        val suggestionsArray = Array<List<SuggestedWordInfo>?>(dictGroups.size) { null }
        for (i in 1..dictGroups.lastIndex) {
            scope.launch {
                try {
                    suggestionsArray[i] = getSuggestions(composedData, ngramContext, settingsValuesForSuggestion, sessionId,
                        proximityInfo, weightOfLangModelVsSpatialModel, dictGroups[i])
                } catch (e: Exception) {
                    Log.e(TAG, "Error querying secondary dictionary for locale ${dictGroups[i].locale}", e)
                } finally {
                    waitForOtherDicts?.countDown()
                }
            }
        }
        try {
            suggestionsArray[0] = getSuggestions(composedData, ngramContext, settingsValuesForSuggestion, sessionId,
                proximityInfo, weightOfLangModelVsSpatialModel, dictGroups[0])
        } catch (e: Exception) {
            Log.e(TAG, "Error querying primary dictionary for locale ${dictGroups[0].locale}", e)
        }
        val suggestionResults = SuggestionResults(
            SuggestedWords.MAX_SUGGESTIONS, ngramContext.isBeginningOfSentenceContext, false
        )
        suggestionResults.mainDictionaryWeight = Weights.forBalance(Settings.getValues().mSuggestionBalance).main
        waitForOtherDicts?.await(120, TimeUnit.MILLISECONDS)

        suggestionsArray.forEach {
            if (it == null) return@forEach
            suggestionResults.addAll(it)
            suggestionResults.mRawSuggestions?.addAll(it)
        }

        if (composedData.mIsBatchMode) {
            personalizeGestureResults(suggestionResults, ngramContext.isBeginningOfSentenceContext)
        } else if (composedData.mTypedWord.isNotEmpty()) {
            sessionWordBoost?.takeIf { usesPersonalizedDicts }?.let { applySessionBoost(suggestionResults, it, ngramContext.isBeginningOfSentenceContext) }
        }

        includeAtLeastTwoWordSuggestions(suggestionResults, suggestionsArray, composedData.mTypedWord)

        if (composedData.mTypedWord.isEmpty() && !composedData.mIsBatchMode) {
            pruneNextWordCandidates(suggestionResults)
        }

        if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT && composedData.mTypedWord.isEmpty()) {
            val topScores = suggestionResults.take(3).map { "${it.mSourceDict?.mDictType ?: "unknown"}:${it.mScore}" }
            Log.i("ScoreAudit", "next-word results: count=${suggestionResults.size} isBOS=${ngramContext.isBeginningOfSentenceContext} top3=$topScores")
        }

        return suggestionResults
    }

    private fun pruneNextWordCandidates(results: SuggestionResults) {
        if (results.size <= 3) return
        val bestScore = results.first().mScore
        val beamThreshold = bestScore - BEAM_DELTA
        val toRemove = mutableListOf<SuggestedWordInfo>()
        results.forEachIndexed { index, info ->
            if (index >= 3 && info.mScore < beamThreshold) {
                toRemove.add(info)
            }
        }
        for (item in toRemove) {
            results.remove(item)
        }
    }

    private fun getSuggestions(
        composedData: ComposedData, ngramContext: NgramContext,
        settingsValuesForSuggestion: SettingsValuesForSuggestion, sessionId: Int,
        proximityInfo: ProximityInfo, weightOfLangModelVsSpatialModel: FloatArray, dictGroup: DictionaryGroup
    ): List<SuggestedWordInfo> {
        val suggestions = ArrayList<SuggestedWordInfo>()
        if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT && composedData.mTypedWord.isEmpty()) {
            val prevWords = (0 until ngramContext.prevWordCount).map { i ->
                val w = ngramContext.getNthPrevWord(i + 1)
                val bos = ngramContext.isNthPrevWordBeginningOfSentence(i + 1)
                if (bos) "<BOS>" else (w?.toString() ?: "<null>")
            }
            Log.i("ScoreAudit", "NgramContext words: $prevWords")
        }
        val weightForLocale = dictGroup.getWeightForLocale(dictionaryGroups, composedData.mIsBatchMode)
        for (dictType in DictionaryFacilitator.ALL_DICTIONARY_TYPES) {
            val dictionary = dictGroup.getDict(dictType) ?: continue
            var dictionarySuggestions = dictionary.getSuggestions(composedData, ngramContext, proximityInfo,
                settingsValuesForSuggestion, sessionId, weightForLocale, weightOfLangModelVsSpatialModel
            )
            // If next-word suggestions with multi-word ngram context yielded no results (e.g. main/history dict has no 3-gram/4-gram match),
            // back off to single preceding word (bigram) context.
            if (composedData.mTypedWord.isEmpty() && (dictionarySuggestions == null || dictionarySuggestions.isEmpty()) && ngramContext.prevWordCount > 1) {
                val backoffContext = ngramContext.singlePrevWordContext
                val backoffSuggestions = dictionary.getSuggestions(composedData, backoffContext, proximityInfo,
                    settingsValuesForSuggestion, sessionId, weightForLocale, weightOfLangModelVsSpatialModel
                )
                if (!backoffSuggestions.isNullOrEmpty()) {
                    dictionarySuggestions = backoffSuggestions
                }
            }
            if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT && composedData.mTypedWord.isEmpty()) {
                Log.i("ScoreAudit", "source=$dictType count=${dictionarySuggestions?.size ?: 0} isBOS=${ngramContext.isBeginningOfSentenceContext}")
            }
            if (dictionarySuggestions == null) continue

            // For some reason "garbage" words are produced when glide typing. For user history
            // and main dictionaries we can filter them out by checking whether the dictionary
            // actually contains the word. But personal and addon dictionaries may contain shortcuts,
            // which do not pass an isInDictionary check (e.g. emojis).
            // (if the main dict contains shortcuts to non-words, this will break!)
            val checkForGarbage = composedData.mIsBatchMode && (dictType == Dictionary.TYPE_USER_HISTORY || dictType == Dictionary.TYPE_MAIN)

            for (info in dictionarySuggestions) {
                val word = info.word
                if ((composedData.mIsBatchMode || !Settings.getValues().mSuggestEmojis) && (info.isEmoji || info.mSourceDict?.mDictType == Dictionary.TYPE_EMOJI))
                    continue
                // don't add blacklisted words and unsupported emojis. A blocked main dictionary word is only hidden
                // from next-word predictions: while typing or gesturing it is still suggested and an auto-correct
                // target, so removing a common word by accident does not break e.g. "im" -> "I'm" (#861)
                val isPrediction = composedData.mTypedWord.isEmpty() && !composedData.mIsBatchMode
                if ((isBlacklisted(word) && (isPrediction || !isMainDictWord(word)))
                    || SupportedEmojis.isUnsupported(word))
                    continue
                if (checkForGarbage
                    // consider the user might use custom main dictionary containing shortcuts
                    //  assume this is unlikely to happen, and take care about common shortcuts that are not actual words (emoji, symbols)
                    && word.length > 2 // should exclude most symbol shortcuts
                    && info.mSourceDict.mDictType == dictType // dictType is always main, but info.mSourceDict.mDictType contains the actual dict (main dict is a dictionary group)
                    && !mightBeEmoji(word) // simplified check for performance reasons
                    && !dictionary.isInDictionary(word)
                )
                    continue

                if (word.length == 1 && info.mSourceDict.mDictType == Dictionary.TYPE_EMOJI && !StringUtils.mightBeEmoji(word[0].code))
                    continue

                val settingsValues = Settings.getValues()
                val balance = settingsValues.mSuggestionBalance
                val (mainWeight, historyWeight, userWeight) = when (balance) {
                    Settings.SUGGESTION_BALANCE_DICTIONARY_FOCUSED -> Triple(1.10f, 0.75f, 1.00f)
                    Settings.SUGGESTION_BALANCE_CONSERVATIVE -> Triple(1.05f, 0.85f, 1.00f)
                    Settings.SUGGESTION_BALANCE_PERSONALIZED -> Triple(0.95f, 1.15f, 1.20f)
                    Settings.SUGGESTION_BALANCE_HIGHLY_PERSONALIZED -> Triple(0.90f, 1.30f, 1.40f)
                    else -> Triple(1.00f, 1.00f, 1.00f)
                }

                // ==========================================
                // Contextual Gating (MainDict vs UserHistory)
                // Dampen history unigrams for next-word predictions if MainDict has a strong contextual bigram.
                // ==========================================
                var effectiveHistoryWeight = historyWeight
                if (dictType == Dictionary.TYPE_USER_HISTORY && ngramContext.isValid && composedData.mTypedWord.isEmpty()) {
                    val maxMainScore = suggestions
                        .filter { it.mSourceDict?.mDictType == Dictionary.TYPE_MAIN }
                        .maxOfOrNull { it.mScore } ?: 0
                    if (maxMainScore > 180) {
                        effectiveHistoryWeight *= 0.70f
                    }
                }

                val dictWeight = when (dictType) {
                    Dictionary.TYPE_MAIN -> mainWeight
                    Dictionary.TYPE_USER_HISTORY -> effectiveHistoryWeight
                    Dictionary.TYPE_USER -> userWeight
                    else -> 1.00f
                }

                if (composedData.mTypedWord.isEmpty() && (dictType == Dictionary.TYPE_USER_HISTORY || dictType == Dictionary.TYPE_USER)) {
                    val baseBoost = when (balance) {
                        Settings.SUGGESTION_BALANCE_DICTIONARY_FOCUSED -> 0
                        Settings.SUGGESTION_BALANCE_CONSERVATIVE -> 16
                        Settings.SUGGESTION_BALANCE_PERSONALIZED -> 48
                        Settings.SUGGESTION_BALANCE_HIGHLY_PERSONALIZED -> 64
                        else -> 32
                    }
                    val boost = if (settingsValues.mPrioritizePersonalSuggestions) {
                        maxOf(baseBoost, minOf(MAX_PERSONALIZATION_BOOST, settingsValues.mNextWordBoostLevel))
                    } else {
                        baseBoost
                    }
                    val rawScore = (info.mScore * dictWeight).toInt()
                    val boostedScore = rawScore + boost
                    if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT) {
                        Log.i("ScoreAudit", "source=$dictType raw=${info.mScore} weighted=$rawScore boost=$boost boosted=$boostedScore isBOS=${ngramContext.isBeginningOfSentenceContext}")
                    }
                    val boostedInfo = SuggestedWordInfo(
                        info.mWord, info.mPrevWordsContext, boostedScore, info.mKindAndFlags,
                        info.mSourceDict, info.mIndexOfTouchPointOfSecondWord, info.mAutoCommitFirstWordConfidence
                    )
                    suggestions.add(boostedInfo)
                } else {
                    val weightedScore = (info.mScore * dictWeight).toInt()
                    if (BuildConfig.DEBUG && DebugFlags.SCORE_AUDIT && composedData.mTypedWord.isEmpty()) {
                        Log.i("ScoreAudit", "source=$dictType raw=${info.mScore} weighted=$weightedScore isBOS=${ngramContext.isBeginningOfSentenceContext}")
                    }
                    if (dictWeight == 1.00f) {
                        suggestions.add(info)
                    } else {
                        suggestions.add(
                            SuggestedWordInfo(
                                info.mWord, info.mPrevWordsContext, weightedScore, info.mKindAndFlags,
                                info.mSourceDict, info.mIndexOfTouchPointOfSecondWord, info.mAutoCommitFirstWordConfidence
                            )
                        )
                    }
                }
            }
        }
        if (composedData.mTypedWord.isEmpty() && suggestions.isEmpty() && !ngramContext.isBeginningOfSentenceContext) {
            // Level 1: Primary grammatical language continuation connectors
            val fallbackUnigrams = getLanguageFallbackUnigrams(dictGroup.locale)
            val mainDict = dictGroup.getDict(Dictionary.TYPE_MAIN)
            if (mainDict != null) {
                var fallbackScore = 95
                for (word in fallbackUnigrams) {
                    if (suggestions.size >= 4) break
                    if (isBlacklisted(word)) continue
                    suggestions.add(
                        SuggestedWordInfo(
                            word,
                            "",
                            fallbackScore,
                            SuggestedWordInfo.KIND_PREDICTION,
                            mainDict,
                            SuggestedWordInfo.NOT_AN_INDEX,
                            SuggestedWordInfo.NOT_A_CONFIDENCE
                        )
                    )
                    fallbackScore -= 2
                }
            }

            // Level 2: Fill remaining slots with user history/personal frequent words
            val neededHistorySlots = 5 - suggestions.size
            if (neededHistorySlots > 0) {
                val historyDict = dictGroup.getSubDict(Dictionary.TYPE_USER_HISTORY)
                if (historyDict != null) {
                    val existingWords = suggestions.map { it.mWord }.toSet()
                    val topHistoryWords = try {
                        mostFrequentWords(historyDict, neededHistorySlots) { it !in existingWords && !isBlacklisted(it) }
                    } catch (e: Exception) {
                        emptyList()
                    }
                    var historyFallbackScore = 85
                    topHistoryWords.forEach { word ->
                        suggestions.add(
                            SuggestedWordInfo(
                                word,
                                "",
                                historyFallbackScore,
                                SuggestedWordInfo.KIND_PREDICTION,
                                historyDict,
                                SuggestedWordInfo.NOT_AN_INDEX,
                                SuggestedWordInfo.NOT_A_CONFIDENCE
                            )
                        )
                        historyFallbackScore -= 2
                    }
                }
            }
        }
        return suggestions
    }

    private fun getLanguageFallbackUnigrams(locale: Locale): List<String> {
        val lang = locale.language.lowercase()
        return when (lang) {
            "en" -> listOf("is", "are", "the", "to", "you", "and", "can", "will", "in", "it", "that", "have")
            "es" -> listOf("de", "la", "que", "el", "en", "y", "a", "los", "es", "un", "por", "con")
            "de" -> listOf("ist", "die", "der", "das", "und", "in", "nicht", "zu", "den", "ich", "ein", "mit")
            "fr" -> listOf("est", "de", "la", "le", "et", "en", "que", "un", "pour", "dans", "une", "qui")
            "it" -> listOf("è", "di", "la", "il", "che", "in", "e", "un", "per", "non", "una", "sono")
            "pt" -> listOf("de", "a", "o", "que", "e", "do", "da", "em", "um", "para", "com", "não")
            "ru" -> listOf("и", "в", "не", "на", "я", "что", "быть", "с", "он", "как", "это", "по")
            // no curated list for this language: never fall back to English words
            else -> emptyList()
        }
    }

    override fun personalizeGestureResults(results: SuggestionResults, isBeginningOfSentence: Boolean) {
        if (!usesPersonalizedDicts) return // "Personalized suggestions" is off: rank without learned preferences
        sessionWordBoost?.let { applySessionBoost(results, it, isBeginningOfSentence) }
        // Learn from corrections after swipes: close calls go to the word the user picked before, see GestureWordBias
        gestureWordBias?.takeIf { !it.isEmpty }?.let { applyGestureBias(results, it) }
    }

    private fun applyGestureBias(results: SuggestionResults, bias: GestureWordBias) {
        val changed = results.mapNotNull { info ->
            val adjustment = bias.getAdjustment(info.mWord)
            if (adjustment == 0f) null
            else info to SuggestedWordInfo(
                info.mWord, info.mPrevWordsContext, GestureWordBias.adjustScore(info.mScore, adjustment),
                info.mKindAndFlags, info.mSourceDict, info.mIndexOfTouchPointOfSecondWord, info.mAutoCommitFirstWordConfidence
            )
        }
        for ((old, new) in changed) {
            results.remove(old)
            results.add(new)
        }
    }

    override fun recordGestureCorrection(picked: String, replaced: String) {
        gestureWordBias?.let {
            it.recordCorrection(picked, replaced)
            it.flushIfDirty() // corrections are rare and the file is small, so do not wait for onFinishInput
        }
    }

    override fun recordGestureAccepted(word: String) {
        gestureWordBias?.recordAccepted(word)
    }

    /**
     * Apply session word boost to suggestion results.
     * Creates new SuggestedWordInfo objects with boosted scores for words
     * that the user has typed recently. Since mScore is final, we must
     * remove and re-add entries with adjusted scores.
     */
    private fun applySessionBoost(results: SuggestionResults, boost: SessionWordBoost, isBeginningOfSentence: Boolean) {
        val sessionMultiplier = when (Settings.getValues().mSuggestionBalance) {
            Settings.SUGGESTION_BALANCE_DICTIONARY_FOCUSED -> 0.25f
            Settings.SUGGESTION_BALANCE_CONSERVATIVE -> 0.50f
            Settings.SUGGESTION_BALANCE_PERSONALIZED -> 1.50f
            Settings.SUGGESTION_BALANCE_HIGHLY_PERSONALIZED -> 2.00f
            else -> 1.00f
        }
        val boosted = mutableListOf<SuggestedWordInfo>()
        val toRemove = mutableListOf<SuggestedWordInfo>()
        for (info in results) {
            val word = info.mWord
            if (!isBeginningOfSentence && word.isNotEmpty() && Character.isUpperCase(word[0])) {
                // lowercase with ROOT too, as e.g. Turkish lowercases "I" to dotless "ı"
                val lowerForms = setOf(word.lowercase(currentlyPreferredDictionaryGroup.locale), word.lowercase(Locale.ROOT))
                if (lowerForms.any { lower -> lower != word && (results.any { it.mWord == lower } || isValidSpellingWord(lower)) }) {
                    continue
                }
            }
            val rawBoost = boost.getBoost(word) * sessionMultiplier * BOOST_SCORE_MULTIPLIER
            val boostAmount = rawBoost.coerceAtMost(MAX_PERSONALIZATION_BOOST.toFloat())
            if (boostAmount > 0f) {
                toRemove.add(info)
                boosted.add(SuggestedWordInfo(
                    info.mWord, info.mPrevWordsContext,
                    info.mScore + boostAmount.toInt(),
                    info.mKindAndFlags, info.mSourceDict,
                    info.mIndexOfTouchPointOfSecondWord,
                    info.mAutoCommitFirstWordConfidence
                ))
            }
        }
        for (item in toRemove) {
            results.remove(item)
        }
        for (item in boosted) {
            results.add(item)
        }
    }

    // Spell checker is using this, and has its own instance of DictionaryFacilitatorImpl,
    // meaning that it always has default mConfidence. So we cannot choose to only check preferred
    // locale, and instead simply return true if word is in any of the available dictionaries
    override fun isValidSpellingWord(word: String): Boolean {
        mValidSpellingWordReadCache?.get(word)?.let { return it }
        mValidSpellingWordWriteCache?.get(word)?.let { return it }
        val result = dictionaryGroups.any { isValidWord(word, SPELLING_DICTIONARY_TYPES, it) }
        mValidSpellingWordReadCache?.put(word, result)
        return result
    }

    override fun isLowercaseFormMainDictWord(word: String): Boolean = dictionaryGroups.any { it.isLowercaseFormMainDictWord(word) }

    // Query the dictionaries directly. Spelling caches can also contain learned entries.
    override fun isValidSuggestionWord(word: String): Boolean {
        return isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroups[0])
    }

    // todo: move into dictionaryGroup?
    private fun isValidWord(word: String, dictionariesToCheck: Array<String>, dictionaryGroup: DictionaryGroup): Boolean {
        if (word.isEmpty()) return false
        // a blocked main dictionary word is only hidden from suggestions, it stays valid when typed
        if (dictionaryGroup.isBlacklisted(word) && !dictionaryGroup.isMainDictWord(word)) return false
        return dictionariesToCheck.any { dictionaryGroup.getDict(it)?.isValidWord(word) == true }
    }

    override fun isBlacklisted(word: String): Boolean =
        if (word.isBlank()) false else dictionaryGroups.any { it.isBlacklisted(word) }

    private fun isMainDictWord(word: String) = dictionaryGroups.any { it.isMainDictWord(word) }

    override fun removeWord(word: String) {
        sessionWordBoost?.removeWord(word)
        gestureWordBias?.removeWord(word)
        // Decide once for all groups: blacklist matching ignores case and checks every group,
        // so a word of one language must not get blacklisted through another language's group.
        // Blocking ignores case, so a capitalized variant of a valid lowercase word ("Of" for "of") is only
        // removed from history, blocking it would hide "of" too.
        val block = dictionaryGroups.none { it.isLowercaseFormMainDictWord(word) }
        for (dictionaryGroup in dictionaryGroups) {
            dictionaryGroup.removeWord(word, block)
        }
        SwipeDecoder.personalWordsChanged()
        clearSpellingCaches()
    }

    override fun reloadBlacklist() {
        for (dictionaryGroup in dictionaryGroups) {
            dictionaryGroup.reloadBlacklist()
        }
        clearSpellingCaches()
    }

    // also with personalized suggestions off, when the history is kept but not loaded for typing
    private fun learnedHistory(group: DictionaryGroup): ExpandableBinaryDictionary? =
        group.getSubDict(Dictionary.TYPE_USER_HISTORY)
            ?: App.getApp()?.let { PersonalizationHelper.getUserHistoryDictionary(it, group.locale) }

    override fun getLearnedWords(): List<LearnedWord> = dictionaryGroups.flatMap { group ->
        val dict = learnedHistory(group) ?: return@flatMap emptyList()
        dict.getWordPropertiesForSyncing(LEARNED_WORDS_TIMEOUT_MS)
            .filter { !it.mIsNotAWord && !it.mIsBeginningOfSentence && it.mWord.isNotEmpty() }
            .map { LearnedWord(it.mWord, group.locale, it.mProbabilityInfo.mCount, it.mProbabilityInfo.mTimestamp) }
    }

    override fun removeLearnedWord(word: String, locale: Locale) {
        for (group in dictionaryGroups) {
            if (group.locale != locale) continue
            val dict = learnedHistory(group) ?: continue
            dict.removeUnigramEntryDynamically(word)
            dict.onFinishInput() // write it now, a history that is not used for typing is not flushed otherwise
        }
        SwipeDecoder.personalWordsChanged()
        sessionWordBoost?.removeWord(word)
        clearSpellingCaches()
    }

    override fun clearUserHistoryDictionary(context: Context) {
        sessionWordBoost?.clear()
        gestureWordBias?.clear()
        for (dictionaryGroup in dictionaryGroups) {
            dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY)?.clear()
        }
        SwipeDecoder.personalWordsChanged()
        clearSpellingCaches()
    }

    override fun localesAndConfidences(): String? {
        if (dictionaryGroups.size < 2) return null
        return dictionaryGroups.joinToString(", ") { "${it.locale} ${it.confidence}" }
    }

    override fun dumpDictionaryForDebug(dictName: String) {
        val dictToDump = dictionaryGroups[0].getSubDict(dictName)
        if (dictToDump == null) {
            Log.e(TAG, ("Cannot dump $dictName. The dictionary is not being used for suggestion or cannot be dumped."))
            return
        }
        dictToDump.dumpAllWordsForDebug()
    }

    override fun getDictionaryStats(context: Context): List<DictionaryStats> =
        DictionaryFacilitator.DYNAMIC_DICTIONARY_TYPES.flatMap { dictType ->
            dictionaryGroups.mapNotNull { it.getSubDict(dictType)?.dictionaryStats }
        }

    override fun dump(context: Context) = getDictionaryStats(context).joinToString("\n")

    companion object {
        private val TAG = DictionaryFacilitatorImpl::class.java.simpleName

        // HACK: This threshold is being used when adding a capitalized entry in the User History dictionary.
        private const val CAPITALIZED_FORM_MAX_PROBABILITY_FOR_INSERT = 140
        // reading a large learning history word by word takes longer than the usual 100 ms
        private const val LEARNED_WORDS_TIMEOUT_MS = 3000L

        // Multiplier to convert session boost values into native score-space (native scores are ~0-255)
        private const val BOOST_SCORE_MULTIPLIER = 1.0f

        // Native binary dictionary scores cap around 255. A boost of 500 destroys native bigram confidence.
        // We cap personalization boost to ~20% of the native ceiling so it supports, rather than overrides,
        // high-confidence dictionary bigrams.
        private const val MAX_PERSONALIZATION_BOOST = 32

        // Threshold delta for beam pruning next-word candidates below top candidate score.
        private const val BEAM_DELTA = 60

        private val REPETITIVE_CONSONANT_REGEX = Regex("""([^aeiouyAEIOUY\d\s_]{2,})\1+""", RegexOption.IGNORE_CASE)
        private val EXCESSIVE_REPEAT_REGEX = Regex("""(.)\1{4,}|(.{2,8}?)\2{3,}""", RegexOption.IGNORE_CASE)

        fun isMalformedWord(word: String): Boolean {
            if (word.length <= 1) return true
            if (word.length > 48) return true

            // Reject single char repeated 5+ times or chunk of 2-8 chars repeated 4+ times
            if (EXCESSIVE_REPEAT_REGEX.containsMatchIn(word)) return true

            // Reject repeating 2+ consecutive consonants (e.g., "ChCh...", "ThTh...", "StSt...") typical of IME duplication bugs
            if (REPETITIVE_CONSONANT_REGEX.containsMatchIn(word)) return true

            if (word.length >= 6) {
                // Reject progressive prefix repetition where a chunk of length >= 4 repeats (e.g. "ChChChec" in "ChChChecChChChecCheck")
                for (chunkLen in 4..(word.length / 2)) {
                    val chunk = word.substring(0, chunkLen)
                    val secondIndex = word.indexOf(chunk, chunkLen, ignoreCase = true)
                    if (secondIndex != -1 && (chunkLen * 2 + (if (word.endsWith(chunk.take(3), ignoreCase = true)) 3 else 0)) >= word.length * 0.7) {
                        if (REPETITIVE_CONSONANT_REGEX.containsMatchIn(chunk)) {
                            return true
                        }
                    }
                }
            }
            return false
        }

        private fun createSubDict(
            dictType: String, context: Context, locale: Locale, dictFile: File?, dictNamePrefix: String
        ): ExpandableBinaryDictionary? {
            try {
                return when (dictType) {
                    Dictionary.TYPE_USER_HISTORY -> UserHistoryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    Dictionary.TYPE_USER -> UserBinaryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    Dictionary.TYPE_APPS -> AppsBinaryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    else -> throw IllegalArgumentException("unknown dictionary type $dictType")
                }
            } catch (e: SecurityException) {
                Log.e(TAG, "Cannot create dictionary: $dictType", e)
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "Cannot create dictionary: $dictType", e)
            }
            return null
        }

        private fun findDictionaryGroupWithLocale(dictGroups: List<DictionaryGroup>?, locale: Locale): DictionaryGroup? {
            return dictGroups?.firstOrNull { it.locale == locale }
        }

        private fun getUsedLocales(mainLocale: Locale, context: Context): Collection<Locale> {
            val locales = linkedSetOf(mainLocale)
            // adding secondary locales is a bit tricky since they depend on the subtype
            // but usually this is called with the selected subtype locale
            val selectedSubtype = SubtypeSettings.getSelectedSubtype(context.prefs())
            if (selectedSubtype.locale() == mainLocale) {
                locales.addAll(getSecondaryLocales(selectedSubtype.extraValue))
            } else {
                // probably we're called from the spell checker when using a different app as keyboard
                // so best bet is adding all secondary locales for matching main locale
                SubtypeSettings.getEnabledSubtypes(false).forEach {
                    if (it.locale() == mainLocale)
                        locales.addAll(getSecondaryLocales(it.extraValue))
                }
            }
            return locales
        }

        /** Include at least two non-emoji, non-typed word results if possible, so that the first two shown suggestions can be non-emoji */
        private fun includeAtLeastTwoWordSuggestions(
            suggestionResults: SuggestionResults,
            suggestionsArray: Array<List<SuggestedWordInfo>?>,
            typedWord: String
        ) {
            if (suggestionResults.size <= 2) return
            var nonEmojiNonTypedWordCount = 0
            suggestionResults.forEach {
                if (isEmojiOrTypedWord(it, typedWord)) return@forEach
                ++nonEmojiNonTypedWordCount
                if (nonEmojiNonTypedWordCount >= 2) return
            }
            val allResults = SuggestionResults(Int.MAX_VALUE, false, false)
            suggestionsArray.forEach {
                if (it == null) return@forEach
                allResults.addAll(it)
            }
            var addedWord: String? = null
            for (i in 0 until 2 - nonEmojiNonTypedWordCount) {
                val firstNonEmojiNonTypedWord = allResults.firstOrNull {
                    !suggestionResults.contains(it) && !isEmojiOrTypedWord(it, typedWord)
                        && addedWord?.compareTo(it.word, true) != 0
                } ?: continue
                // The conditions above guarantee that there are at least two EmojiOrTypedWord items
                val lastEmojiOrTypedWord = suggestionResults.last { isEmojiOrTypedWord(it, typedWord) }
                suggestionResults.remove(lastEmojiOrTypedWord)
                suggestionResults.add(firstNonEmojiNonTypedWord)
                addedWord = firstNonEmojiNonTypedWord.word
            }
        }

        private fun isEmojiOrTypedWord(info: SuggestedWordInfo, typedWord: String): Boolean =
            info.isEmoji || info.word.compareTo(typedWord, true) == 0
    }
}

/** A group of dictionaries that work together for a single language. */
private class DictionaryGroup(
    val locale: Locale = Locale(""),
    @Volatile private var mainDict: Dictionary? = null,
    subDicts: Map<String, ExpandableBinaryDictionary> = emptyMap(),
    private val context: Context? = null
) {
    private val subDicts: ConcurrentHashMap<String, ExpandableBinaryDictionary> = ConcurrentHashMap(subDicts)

    // Monitor for the blacklist set + file I/O. The previous code used
    // `synchronized(this)` inside an `apply { }` and `scope.launch { }` block, which
    // re-bound `this` to the inner receiver (the HashSet / CoroutineScope). Two
    // concurrent blacklist operations could then run without mutual exclusion.

    /**
     * Whether any case variant of [word] is in the main dictionary. Blacklist matching ignores case,
     * so "i'm" must count as a main dictionary word when the dictionary only has "I'm".
     */
    fun isMainDictWord(word: String): Boolean {
        val mainDict = getDict(Dictionary.TYPE_MAIN) ?: return false
        val lowercase = word.lowercase(locale)
        return setOf(word, lowercase, StringUtils.capitalizeFirstCodePoint(lowercase, locale), word.uppercase(locale))
            .any { mainDict.isValidWord(it) }
    }

    /** Whether [word] has upper case letters and its lowercase form is in the main dictionary ("Of" for "of"). */
    fun isLowercaseFormMainDictWord(word: String): Boolean {
        val lowercase = word.lowercase(locale)
        return lowercase != word && getDict(Dictionary.TYPE_MAIN)?.isValidWord(lowercase) == true
    }

    /**
     * Removes a word from all dictionaries in this group and, if [block], adds it to the blacklist. A blocked main
     * dictionary word is only hidden from next-word predictions, it stays valid and suggested while typing
     * (see getSuggestions and isValidWord). Blocked words can be unblocked in the blocked words settings.
     */
    fun removeWord(word: String, block: Boolean = !isLowercaseFormMainDictWord(word)) {
        val lowercase = word.lowercase(locale)

        // Remove from user history
        getSubDict(Dictionary.TYPE_USER_HISTORY)?.removeUnigramEntryDynamically(word)
        if (word != lowercase) {
            getSubDict(Dictionary.TYPE_USER_HISTORY)?.removeUnigramEntryDynamically(lowercase)
        }

        // Remove from personal dictionary
        getSubDict(Dictionary.TYPE_USER)?.removeUnigramEntryDynamically(word)
        if (word != lowercase) {
            getSubDict(Dictionary.TYPE_USER)?.removeUnigramEntryDynamically(lowercase)
        }

        context?.let { ctx ->
            scope.launch {
                runCatching {
                    val resolver = ctx.contentResolver
                    val localeStr = locale.toString()
                    resolver.delete(
                        UserDictionary.Words.CONTENT_URI,
                        "(${UserDictionary.Words.WORD}=? OR ${UserDictionary.Words.WORD}=?) AND (${UserDictionary.Words.LOCALE}=? OR ${UserDictionary.Words.LOCALE} IS NULL)",
                        arrayOf(word, lowercase, localeStr)
                    )
                }
            }
        }

        val appsDict = getSubDict(Dictionary.TYPE_APPS)
        if (appsDict != null && appsDict.isInDictionary(word)) {
            appsDict.removeUnigramEntryDynamically(word)
        }

        // Main dictionary words are blocked too, otherwise they come right back as predictions. This is safe for
        // core words like "in" or "I'm" (#861): blocking them only affects predictions, not typing.
        if (block) addToBlacklist(literalPattern(lowercase))
    }

    // --------------- Confidence for multilingual typing -------------------

    // Confidence that the most probable language is actually the language the user is
    // typing in. For now, this is simply the number of times a word from this language
    // has been committed in a row, with an exception when typing a single word not contained
    // in this language.
    var confidence = 1

    // allow to go above max confidence, for better determination of currently preferred language
    // when decreasing confidence or getting weight factor, limit to maximum
    fun increaseConfidence() {
        confidence += 1
    }

    // If confidence is above max, drop to max confidence. This does not change weights and
    // allows conveniently typing single words from the other language without affecting suggestions
    fun decreaseConfidence() {
        if (confidence > MAX_CONFIDENCE) confidence = MAX_CONFIDENCE
        else if (confidence > 0) {
            confidence -= 1
        }
    }

    fun getWeightForLocale(groups: List<DictionaryGroup>, isGesturing: Boolean) =
        getWeightForLocale(groups, if (isGesturing) 0.05f else 0.15f)

    // might need some more tuning
    fun getWeightForLocale(groups: List<DictionaryGroup>, step: Float): Float {
        // The most likely language (the first one when tied) must keep the full weight: below 0.99 the native
        // decoder doesn't correct a missing space or a letter typed instead of space, and searches less.
        // Only one: a second dictionary searched fully has so many candidates that it wins over the right ones.
        if (groups.maxBy { it.confidence } === this) return 1f
        if (confidence < MAX_CONFIDENCE) return 1f - step * (MAX_CONFIDENCE - confidence)
        return 1f - step / 2f
    }

    // --------------- Blacklist -------------------

    // Limit parallelism to prevent excessive I/O operations
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))

    // words cannot be (permanently) removed from some dictionaries, so we use a blacklist for "removing" words
    private val blacklistFile = if (context == null) null
    else {
        val file = File(DeviceProtectedUtils.getFilesDir(context).absolutePath + File.separator + "blacklists" + File.separator + locale.toLanguageTag() + ".txt")
        if (file.isDirectory) file.delete() // this apparently was an issue in some versions
        if (file.parentFile?.exists() == true || file.parentFile?.mkdirs() == true) file
        else null
    }

    @Volatile
    private var compiledExactBlacklist: Set<String> = emptySet()

    @Volatile
    private var compiledBlacklistPatterns: List<Regex> = emptyList()

    private fun isRegexPattern(pattern: String): Boolean {
        if (pattern.isEmpty()) return false
        val len = pattern.length

        // ⚡ Bolt: Optimize regex pattern detection
        // Replaced chained String.contains() and startsWith() calls with a single
        // manual character iteration loop to reduce method overhead and execution time.
        if (pattern[0] == '^' || pattern[len - 1] == '$') return true
        for (i in 0 until len) {
            val c = pattern[i]
            if (c == '[' || c == '(' || c == '\\' || c == '|' || c == '{') return true
            if (c == '.' && i + 1 < len) {
                val next = pattern[i + 1]
                if (next == '*' || next == '+') return true
            }
        }
        return false
    }

    /** The blacklist entry that blocks only [word]: `us$` read as a regex would block "us". */
    private fun literalPattern(word: String): String =
        if (isRegexPattern(word)) word.replace(REGEX_SPECIAL_CHARS) { "\\" + it.value } else word

    private fun rebuildCompiledPatterns() {
        rebuildCompiledPatterns(blacklist)
    }

    private fun rebuildCompiledPatterns(patterns: Collection<String>) {
        val cleanPatterns = patterns.map { it.trim().lowercase(locale) }.filter { it.isNotEmpty() }
        val exactSet = HashSet<String>(cleanPatterns.size)
        val regexList = ArrayList<Regex>()

        for (pattern in cleanPatterns) {
            exactSet.add(pattern)
            if (isRegexPattern(pattern)) {
                try {
                    regexList.add(Regex(pattern))
                } catch (e: Exception) {
                    // Not a valid regex; exactSet already matches it literally.
                }
            }
        }

        compiledExactBlacklist = exactSet
        compiledBlacklistPatterns = regexList
    }

    private val blacklist = hashSetOf<String>().apply {
        val file = blacklistFile
        if (file == null) return@apply
        synchronized(blacklistLock) {
            try {
                val loadedWords = mutableSetOf<String>()
                if (file.isFile) {
                    loadedWords.addAll(
                        file.readLines()
                            .map { it.trim().lowercase(locale) }
                            .filter { it.isNotEmpty() }
                    )
                }
                val langTag = locale.toLanguageTag()
                if (locale.language.isNotEmpty() && locale.language != langTag) {
                    val baseFile = File(file.parentFile, "${locale.language}.txt")
                    if (baseFile.isFile) {
                        loadedWords.addAll(
                            baseFile.readLines()
                                .map { it.trim().lowercase(locale) }
                                .filter { it.isNotEmpty() }
                        )
                    }
                }
                addAll(loadedWords)
                rebuildCompiledPatterns(this@apply)
            } catch (e: Exception) {
                Log.e(TAG, "Exception while trying to read blacklist from ${file.name}", e)
            }
        }
    }

    fun isBlacklisted(word: String): Boolean {
        if (word.isBlank()) return false
        val lowercased = word.lowercase(locale)
        val exactWords = compiledExactBlacklist
        val isExactMatch = exactWords.contains(lowercased) || exactWords.contains(word)
        val patterns = compiledBlacklistPatterns
        if (!isExactMatch && (patterns.isEmpty() || lowercased.length > 64)) {
            return false
        }
        // a word the user added to the personal dictionary is never blocked, e.g. when added after being removed
        val userDict = getSubDict(Dictionary.TYPE_USER)
        if (userDict != null && (userDict.isInDictionary(word) || userDict.isInDictionary(lowercased))) {
            return false
        }
        if (isExactMatch) return true
        return patterns.any { pattern ->
            try {
                pattern.matches(lowercased)
            } catch (e: Exception) {
                false
            }
        }
    }

    fun addToBlacklist(word: String) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val lowercase = trimmed.lowercase(locale)
        synchronized(blacklistLock) {
            if (!blacklist.add(lowercase)) return
            rebuildCompiledPatterns()
        }
        val file = blacklistFile ?: return
        blacklistWriter.launch {
            synchronized(blacklistLock) {
                try {
                    if (file.isDirectory) file.delete()
                    file.appendText("$lowercase\n")
                    val langTag = locale.toLanguageTag()
                    if (locale.language.isNotEmpty() && locale.language != langTag) {
                        val baseFile = File(file.parentFile, "${locale.language}.txt")
                        if (baseFile.isDirectory) baseFile.delete()
                        baseFile.appendText("$lowercase\n")
                    }
                } catch (e: IOException) {
                    Log.e(TAG, "Exception while trying to add word \"$lowercase\" to blacklist ${file.name}", e)
                }
            }
        }
    }

    fun removeFromBlacklist(word: String) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val lowercase = trimmed.lowercase(locale)
        val entries = setOf(lowercase, literalPattern(lowercase))
        synchronized(blacklistLock) {
            if (!blacklist.removeAll(entries)) return
            rebuildCompiledPatterns()
        }
        val file = blacklistFile ?: return
        blacklistWriter.launch {
            synchronized(blacklistLock) {
                try {
                    val files = mutableListOf(file)
                    val langTag = locale.toLanguageTag()
                    if (locale.language.isNotEmpty() && locale.language != langTag) {
                        files.add(File(file.parentFile, "${locale.language}.txt"))
                    }
                    for (f in files) {
                        if (f.isFile) {
                            val lines = f.readLines()
                            val newLines = lines
                                .map { it.trim() }
                                .filter { it.isNotEmpty() && it.lowercase(locale) !in entries }
                            if (newLines.size != lines.size) {
                                f.writeText(newLines.joinToString("\n") + if (newLines.isEmpty()) "" else "\n")
                            }
                        }
                    }
                } catch (e: IOException) {
                    Log.e(TAG, "Exception while trying to remove a word from blacklist ${file.name}", e)
                }
            }
        }
    }

    fun reloadBlacklist() {
        val file = blacklistFile
        synchronized(blacklistLock) {
            blacklist.clear()
            if (file != null) {
                try {
                    val loadedWords = mutableSetOf<String>()
                    if (file.isFile) {
                        loadedWords.addAll(
                            file.readLines()
                                .map { it.trim().lowercase(locale) }
                                .filter { it.isNotEmpty() }
                        )
                    }
                    val langTag = locale.toLanguageTag()
                    if (locale.language.isNotEmpty() && locale.language != langTag) {
                        val baseFile = File(file.parentFile, "${locale.language}.txt")
                        if (baseFile.isFile) {
                            loadedWords.addAll(
                                baseFile.readLines()
                                    .map { it.trim().lowercase(locale) }
                                    .filter { it.isNotEmpty() }
                            )
                        }
                    }
                    blacklist.addAll(loadedWords)
                } catch (e: Exception) {
                    Log.e(TAG, "Exception while trying to read blacklist from ${file.name}", e)
                }
            }
            rebuildCompiledPatterns()
        }
    }

    // --------------- Dictionary handling -------------------

    fun setMainDict(newMainDict: Dictionary?) {
        // Close old dictionary if exists. Main dictionary can be assigned multiple times.
        val oldDict = mainDict
        mainDict = newMainDict
        if (oldDict != null && newMainDict !== oldDict)
            oldDict.close()
    }

    fun getDict(dictType: String): Dictionary? {
        if (dictType == Dictionary.TYPE_MAIN) {
            return mainDict
        }
        return getSubDict(dictType)
    }

    fun getSubDict(dictType: String): ExpandableBinaryDictionary? {
        return subDicts[dictType]
    }

    fun hasDict(dictType: String): Boolean {
        if (dictType == Dictionary.TYPE_MAIN) {
            return mainDict != null
        }
        return subDicts.containsKey(dictType)
    }

    fun cancelScope() {
        scope.cancel()
    }

    fun close() {
        cancelScope()
        for (dictType in DictionaryFacilitator.ALL_DICTIONARY_TYPES) {
            closeDict(dictType)
        }
    }

    fun closeDict(dictType: String) {
        val dict = if (Dictionary.TYPE_MAIN == dictType) {
            mainDict
        } else {
            subDicts.remove(dictType)
        }
        dict?.close()
    }

    companion object {
        // outlives the group, so a change to the blacklist is still saved when the dictionaries are reset
        private val blacklistLock = Any() // shared, as an old group may still be writing the file
        private val blacklistWriter = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
        private val TAG = DictionaryGroup::class.java.simpleName
        const val MAX_CONFIDENCE = 2
        private val REGEX_SPECIAL_CHARS = Regex("""[\\^$.|?*+()\[\]{}]""")
    }
}

/**
 * The form of a typed [word] that may be added to the personal dictionary, or null when the word is known. That includes
 * a capitalized word whose lowercase form is known: German "Sie" must not be learned from "sie" (#1243).
 */
internal fun unknownWordToLearn(word: String, wasAutoCapitalized: Boolean, locale: Locale, isValid: (String) -> Boolean): String? {
    val decapitalized = word.decapitalize(locale)
    if (isValid(word) || isValid(decapitalized)) return null
    return if (wasAutoCapitalized) decapitalized else word
}

/**
 * The [count] most frequent words of [dictionary] that have more than one letter and are [accepted], best first.
 * Reads the dictionary once and keeps only the best words, as the typing history can have thousands of them.
 */
internal fun mostFrequentWords(dictionary: Dictionary, count: Int, accepted: (String) -> Boolean): List<String> {
    val best = ArrayList<Pair<String, Int>>(count + 1)
    dictionary.forEachWord { word, frequency ->
        if (word.length > 1 && (best.size < count || frequency > best.last().second) && accepted(word)) {
            val index = best.indexOfFirst { it.second < frequency }
            best.add(if (index < 0) best.size else index, word to frequency)
            if (best.size > count) best.removeAt(count)
        }
    }
    return best.map { it.first }
}
