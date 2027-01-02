/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.settings

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import androidx.core.util.TypedValueCompat
import helium314.keyboard.compat.AppQuirksManager
import kotlin.math.roundToInt
import helium314.keyboard.compat.locale
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyLabelWeights
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.keyboard_parser.POPUP_KEYS_NORMAL
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.getHasLocalizedNumberRow
import helium314.keyboard.latin.utils.getHasLocalizedNumbersInPopups
import helium314.keyboard.latin.utils.getMoreKeys
import helium314.keyboard.latin.utils.getPopupKeyLabelSources
import helium314.keyboard.latin.utils.getPopupKeyTypes
import helium314.keyboard.latin.utils.getSecondaryLocales
import java.util.Locale

/**
 * When you call the constructor of this class, you may want to change the current system locale by
 * using [helium314.keyboard.latin.utils.RunInLocaleKt].
 */
// Non-final for testing via mock library.
open class SettingsValues(
    context: Context,
    prefs: SharedPreferences,
    res: Resources,
    val mInputAttributes: InputAttributes,
    currentKeyboardScript: String
) {
    // From resources:
    val mSpacingAndPunctuations: SpacingAndPunctuations
    val mDoubleSpacePeriodTimeout: Long
    // From configuration:
    val mLocale: Locale
    val mCurrentKeyboardScript: String
    val mHasHardwareKeyboard: Boolean
    val mShowToolbarOnly: Boolean
    val mPhysicalKeyboardSuggestionShortcuts: String
    val mPhysicalKeyLongPressPopup: Boolean
    val mPhysicalKeyboardLayout: String
    val mDisplayOrientation: Int
    val mScreenProfile: helium314.keyboard.latin.utils.ScreenProfile
    // From preferences
    val mAutoCap: Boolean
    val mVibrateOn: Boolean
    val mVibrateInDndMode: Boolean
    val mSoundOn: Boolean
    val mSuggestEmojis: Boolean
    val mInlineEmojiSearch: Boolean
    val mShowEmojiDescriptions: Boolean
    val mKeyPreviewPopupOn: Boolean
    val mKeyPreviewWidthScale: Float
    val mKeyPreviewHeightScale: Float
    val mKeyPreviewRadius: Float
    val mShowsVoiceInputKey: Boolean
    val mLanguageSwitchKeyToOtherImes: Boolean
    val mLanguageSwitchKeyToOtherSubtypes: Boolean
    private val mShowsLanguageSwitchKey: Boolean
    val mShowsNumberRow: Boolean
    val mShowsNumberRowInSymbols: Boolean
    val mCompactNumberRowInSymbols: Boolean
    val mLocalizedNumberRow: Boolean
    val mLocalizedNumbersInPopups: Boolean
    val mShowNumberRowHints: Boolean
    val mShowsHints: Boolean
    val mShowsPopupHints: Boolean
    val mShowTldPopupKeys: Boolean
    val mPopupKeysVerticalOffsetPercent: Float
    val mPopupKeysVerticalOffsetFraction: Float
    @Deprecated("Use mPopupKeysVerticalOffsetPercent or mPopupKeysVerticalOffsetFraction")
    val mPopupKeysVerticalOffset: Float get() = mPopupKeysVerticalOffsetPercent
    val mAnimationSpeedScale: Float
    /** see [Settings.readSpaceLongPress] */
    val mSpaceLongPress: String
    val mShowsEmojiKey: Boolean
    val mVarToolbarDirection: Boolean
    val mUsePersonalizedDicts: Boolean
    val mUseDoubleSpacePeriod: Boolean
    val mSuggestionsCountInStrip: Int
    val mAutoSuggestionCount: Boolean
    val mBlockPotentiallyOffensive: Boolean
    val mSpaceSwipeHorizontal: Int
    val mSpaceSwipeVertical: Int
    val mSpaceSwipeVerticalDown: Int
    val mVerticalSwipeThreshold: Int
    /** whether a flick on a letter types its symbol or capital, instead of gesture typing */
    val mFlickTyping: Boolean
    /** finger travel for a flick, in percent of the key height */
    val mFlickDistance: Int
    /** whether a flick down types the symbol and up the capital, instead of the other way round */
    val mFlickDownSymbols: Boolean
    /** finger travel in dp for one character when moving the cursor or deleting by swipe */
    val mCursorSwipeStep: Int
    val mLanguageSwipeDistance: Int
    val mTouchpadSensitivity: Int
    val mTouchpadFullscreen: Boolean
    val mForceAutoCaps: Boolean
    val mShiftRecapitalizesWord: Boolean
    val mClipboardSkipSensitive: Boolean
    val mDeleteSwipeEnabled: Boolean
    val mDeleteSwipeWordByWord: Boolean
    val mAutoPairSymbols: Boolean
    val mAutospaceAfterPunctuation: Boolean
    val mAutospaceAfterEmoji: Boolean
    val mAutospaceAfterSuggestion: Boolean
    val mImmediateAutoSpace: Boolean
    val mAutospaceAfterGestureTyping: Boolean
    val mAutospaceBeforeGestureTyping: Boolean
    val mShiftRemovesAutospace: Boolean
    val mPreserveSpaceBeforePunctuation: Boolean
    val mClipboardHistoryEnabled: Boolean
    val mClipboardHistoryRetentionTime: Long
    val mClipboardHistoryMaxEntries: Int
    val mClipboardHistoryPinnedFirst: Boolean
    val mClipboardFoldPinned: Boolean
    val mOneHandedModeEnabled: Boolean
    val mOneHandedModeGravity: Int
    val mOneHandedModeScale: Float
    val mNarrowKeyGaps: Boolean
    val mNarrowKeyGapsLevel: Int
    val mThemeKeyBorders: Boolean
    val mKeyBorderRadius: Float
    val mKeyBorderRadiusFunctional: Float
    val mKeyBorderRadiusAction: Float
    val mShowMorePopupKeys: String
    val mPopupKeyTypes: List<String>
    val mPopupKeyLabelSources: List<String>
    val mSecondaryLocales: List<Locale>
    val mBigramPredictionEnabled: Boolean
    val mSuggestPunctuation: Boolean
    val mCenterSuggestionTextToEnter: Boolean
    val mCenterTypedWord: Boolean
    val mGestureMethod: String
    val mFullKeyboardSwipe: Int
    val mGestureInputEnabled: Boolean
    val mGestureTrailEnabled: Boolean
    val mGestureFloatingPreviewTextEnabled: Boolean
    val mGestureFloatingPreviewDynamicEnabled: Boolean
    val mGestureFastTypingCooldown: Int
    val mGestureTrailFadeoutDuration: Int
    val mSlidingKeyInputPreviewEnabled: Boolean
    val mKeyLongpressTimeout: Int
    val mEnableEmojiAltPhysicalKey: Boolean
    val mIsSplitKeyboardEnabled: Boolean
    val mSplitKeyboardSpacerRelativeWidth: Float
    val mQuickPinToolbarKeys: Boolean
    val mScreenMetrics: Int
    val mAddToPersonalDictionary: Boolean
    val mAddToPersonalDictThreshold: Int
    val mUseAppsDictionary: Boolean
    val mEnableSpellCheckerService: Boolean
    val mEnableClipboardListener: Boolean
    val mEnableAppSyncListener: Boolean
    val mCustomNavBarColor: Boolean
    val mKeyboardHeightScale: Float
    val mUrlDetectionEnabled: Boolean
    val mBottomPaddingScale: Float
    val mSidePaddingScale: Float
    val mToolbarMode: ToolbarMode
    val mToolbarHidingGlobal: Boolean
    val mSplitToolbar: Boolean
    val mAutoSpanToolbarKeys: Boolean
    val mToolbarKeysAlignment: String
    val mClipboardKeysAlignment: String
    val mShowDownloadButtonInToolbar: Boolean
    val mAutoShowToolbar: Boolean
    val mAutoShowToolbarOnSelect: Boolean
    val mAutoHideToolbar: Boolean
    val mAutoShowToolbarNoSuggestions: Boolean
    val mToolbarSwipeUp: Int
    val mToolbarSwipeDown: Int
    val mToolbarSwipeDownDismiss: Boolean
    val mAutoHidePinnedKeys: Boolean
    val mRememberToolbarState: Boolean
    val mFadeUnavailableToolbarKeys: Boolean
    val mAlphaAfterEmojiInEmojiView: Boolean
    val mAlphaAfterClipHistoryEntry: Boolean
    val mAlphaAfterSymbolAndSpace: Boolean
    val mAlphaAfterNumpadAndSpace: Boolean
    val mAbcOnReopen: Boolean
    val mRemoveRedundantPopups: Boolean
    val mSpaceBarText: String
    internal val mKeyLabelWeights: KeyLabelWeights?
    val mFontSizeMultiplier: Float
    val mSecondaryFontScale: Float
    internal var mFlickLabelWeights: KeyLabelWeights? = null
        private set
        get() = field ?: mKeyLabelWeights
    val mFontSizeMultiplierEmoji: Float
    val mClipboardFontScale: Float
    val mEmojiKeyFit: Boolean

    // Deduced settings
    val mSuggestionStripHiddenPerUserSettings: Boolean
    val mSecondaryStripVisible: Boolean
    val mKeypressVibrationDuration: Int
    val mKeypressVibrationAmplitude: Int
    val mHapticEngine: String
    val mKeypressSoundVolume: Float
    val mKeypressSoundStyle: String
    val mSoundPitchScale: Float
    val mSoundRandomPitch: Boolean
    val mSoundStereoPan: Boolean
    val mSoundDynamicVelocity: Boolean
    val mSoundMuteInSilent: Boolean
    val mSoundMuteInDnd: Boolean
    val mSoundPlayOverBluetooth: Boolean
    val mSoundVolSpace: Float
    val mSoundVolDelete: Float
    val mSoundVolEnter: Float
    val mSoundVolModifiers: Float
    val mAutoCorrectionEnabledPerUserSettings: Boolean
    val mAutoCorrectTrigger: String
    val mAutoCorrectEnabled: Boolean
    val mAutoCorrectionThreshold: Float
    val mAutoCorrectShortcuts: Boolean
    val mAutoCorrectWordsWithNumbers: Boolean
    val mRememberFloatingKeyboard: Boolean
    val mFloatingKeyboardLandscape: Boolean
    val mPersistTextEditMode: Boolean
    val mBackspaceRevertsAutocorrect: Boolean
    val mAutoCorrectIndicatorUnderline: Boolean
    val mBackspaceRepeatDeletesWords: Boolean
    val mDisableMultiWordSuggestions: Boolean
    val mPrioritizePersonalSuggestions: Boolean
    val mSuggestionBalance: Int
    val mNextWordBoostLevel: Int
    val mNextWordStrictNgram: Boolean
    val mScoreLimitForAutocorrect: Int
    private val mSuggestionsEnabledPerUserSettings: Boolean
    private val mOverrideShowingSuggestions: Boolean
    val mSuggestClipboardContent: Boolean
    val mSuggestScreenshots: Boolean
    val mInlineMathCalculation: Boolean
    val mCompressScreenshots: Boolean
    val mSettingsValuesForSuggestion: SettingsValuesForSuggestion
    val mIncognitoModeEnabled: Boolean
    val mLongPressSymbolsForNumpad: Boolean
    val mFoldableMode: Boolean
    val mColors: Colors
    val mGifProvider: String
    val isSymbolComposingApp: Boolean = AppQuirksManager.isSymbolComposingApp(mInputAttributes.mTargetApplicationPackageName)

    init {
        mLocale = res.configuration.locale()
        mCurrentKeyboardScript = currentKeyboardScript
        mDisplayOrientation = res.configuration.orientation
        mFoldableMode = prefs.getBoolean(Settings.PREF_FOLDABLE_MODE, false)
        mGifProvider = prefs.getString(Settings.PREF_GIF_PROVIDER, "") ?: ""
        mScreenProfile = helium314.keyboard.latin.utils.ScreenProfileProvider.getScreenProfile(context, res.configuration, this)
        val selectedSubtype = SubtypeSettings.getSelectedSubtype(prefs)

        val globalToolbarMode = Settings.readToolbarMode(prefs)
        val appQuirk = AppQuirksManager.getEffectiveQuirk(mInputAttributes.mTargetApplicationPackageName)
        val hideSuggestionStrip = appQuirk?.hideSuggestionStrip == true
        val hideToolbar = appQuirk?.hideToolbar == true

        mToolbarMode = when {
            hideSuggestionStrip && hideToolbar -> ToolbarMode.HIDDEN
            hideSuggestionStrip -> {
                if (globalToolbarMode == ToolbarMode.SUGGESTION_STRIP || globalToolbarMode == ToolbarMode.HIDDEN) {
                    ToolbarMode.HIDDEN
                } else {
                    ToolbarMode.TOOLBAR_KEYS
                }
            }
            hideToolbar -> {
                if (globalToolbarMode == ToolbarMode.TOOLBAR_KEYS || globalToolbarMode == ToolbarMode.HIDDEN) {
                    ToolbarMode.HIDDEN
                } else {
                    ToolbarMode.SUGGESTION_STRIP
                }
            }
            else -> globalToolbarMode
        }
        mPhysicalKeyboardSuggestionShortcuts = prefs.getString(Settings.PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS, Defaults.PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS) ?: Defaults.PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS
        mPhysicalKeyLongPressPopup = prefs.getBoolean(Settings.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP, Defaults.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP)
        mPhysicalKeyboardLayout = prefs.getString(Settings.PREF_PHYSICAL_KEYBOARD_LAYOUT, Defaults.PREF_PHYSICAL_KEYBOARD_LAYOUT) ?: Defaults.PREF_PHYSICAL_KEYBOARD_LAYOUT
        mToolbarHidingGlobal = prefs.getBoolean(Settings.PREF_TOOLBAR_HIDING_GLOBAL, Defaults.PREF_TOOLBAR_HIDING_GLOBAL)
        mSplitToolbar = prefs.getBoolean(Settings.PREF_SPLIT_TOOLBAR, Defaults.PREF_SPLIT_TOOLBAR)
        mAutoSpanToolbarKeys = prefs.getBoolean(Settings.PREF_AUTO_SPAN_TOOLBAR_KEYS, Defaults.PREF_AUTO_SPAN_TOOLBAR_KEYS)
        val defaultAlign = Defaults.PREF_TOOLBAR_KEYS_ALIGNMENT
        val fallbackAlign = prefs.getString(Settings.PREF_CLIPBOARD_KEYS_ALIGNMENT, defaultAlign) ?: defaultAlign
        mToolbarKeysAlignment = prefs.getString(Settings.PREF_TOOLBAR_KEYS_ALIGNMENT, fallbackAlign) ?: fallbackAlign
        mClipboardKeysAlignment = mToolbarKeysAlignment
        mShowDownloadButtonInToolbar = prefs.getBoolean(Settings.PREF_SHOW_DOWNLOAD_BUTTON_IN_TOOLBAR, Defaults.PREF_SHOW_DOWNLOAD_BUTTON_IN_TOOLBAR)
        mAutoCap = prefs.getBoolean(Settings.PREF_AUTO_CAP, Defaults.PREF_AUTO_CAP) && ScriptUtils.scriptSupportsUppercase(mLocale)
        mVibrateOn = Settings.readVibrationEnabled(prefs)
        mVibrateInDndMode = prefs.getBoolean(Settings.PREF_VIBRATE_IN_DND_MODE, Defaults.PREF_VIBRATE_IN_DND_MODE)
        mSoundOn = prefs.getBoolean(Settings.PREF_SOUND_ON, Defaults.PREF_SOUND_ON)
        mSuggestEmojis = prefs.getBoolean(Settings.PREF_SUGGEST_EMOJIS, Defaults.PREF_SUGGEST_EMOJIS)
        mInlineEmojiSearch = prefs.getBoolean(Settings.PREF_INLINE_EMOJI_SEARCH, Defaults.PREF_INLINE_EMOJI_SEARCH)
        mShowEmojiDescriptions = prefs.getBoolean(Settings.PREF_SHOW_EMOJI_DESCRIPTIONS, Defaults.PREF_SHOW_EMOJI_DESCRIPTIONS)
        mKeyPreviewPopupOn = prefs.getBoolean(Settings.PREF_POPUP_ON, Defaults.PREF_POPUP_ON)
        mKeyPreviewWidthScale = prefs.getFloat(Settings.PREF_KEY_PREVIEW_WIDTH_SCALE, Defaults.PREF_KEY_PREVIEW_WIDTH_SCALE)
        mKeyPreviewHeightScale = prefs.getFloat(Settings.PREF_KEY_PREVIEW_HEIGHT_SCALE, Defaults.PREF_KEY_PREVIEW_HEIGHT_SCALE)
        mKeyPreviewRadius = prefs.getFloat(Settings.PREF_KEY_PREVIEW_RADIUS, Defaults.PREF_KEY_PREVIEW_RADIUS)
        mSlidingKeyInputPreviewEnabled = prefs.getBoolean(DebugSettings.PREF_SLIDING_KEY_INPUT_PREVIEW, Defaults.PREF_SLIDING_KEY_INPUT_PREVIEW)
        mShowsVoiceInputKey = mInputAttributes.mShouldShowVoiceInputKey

        val languagePref = prefs.getString(Settings.PREF_LANGUAGE_SWITCH_KEY, Defaults.PREF_LANGUAGE_SWITCH_KEY) ?: Defaults.PREF_LANGUAGE_SWITCH_KEY
        mLanguageSwitchKeyToOtherImes = languagePref == "input_method" || languagePref == "both"
        mLanguageSwitchKeyToOtherSubtypes = languagePref == "internal" || languagePref == "both"
        mShowsLanguageSwitchKey = prefs.getBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, Defaults.PREF_SHOW_LANGUAGE_SWITCH_KEY)

        mShowsNumberRow = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW, Defaults.PREF_SHOW_NUMBER_ROW)
        mShowsNumberRowInSymbols = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS, Defaults.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS)
        mCompactNumberRowInSymbols = prefs.getBoolean(Settings.PREF_COMPACT_NUMBER_ROW_IN_SYMBOLS, Defaults.PREF_COMPACT_NUMBER_ROW_IN_SYMBOLS)
        mLocalizedNumberRow = getHasLocalizedNumberRow(selectedSubtype, prefs)
        mLocalizedNumbersInPopups = getHasLocalizedNumbersInPopups(selectedSubtype, prefs)
        mShowNumberRowHints = prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW_HINTS, Defaults.PREF_SHOW_NUMBER_ROW_HINTS)
        mShowsHints = prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)
        mShowsPopupHints = prefs.getBoolean(Settings.PREF_SHOW_POPUP_HINTS, Defaults.PREF_SHOW_POPUP_HINTS)
        mShowTldPopupKeys = prefs.getBoolean(Settings.PREF_SHOW_TLD_POPUP_KEYS, Defaults.PREF_SHOW_TLD_POPUP_KEYS)
        mPopupKeysVerticalOffsetPercent = if (prefs.contains(Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT)) {
            prefs.getFloat(Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT, Defaults.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT)
        } else if (prefs.contains(Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET)) {
            val oldDp = prefs.getFloat(Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET, Defaults.PREF_POPUP_KEYS_VERTICAL_OFFSET)
            val migrated = (oldDp / 230f * 100f).roundToInt().toFloat().coerceIn(0f, 8f)
            prefs.edit {
                putFloat(Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT, migrated)
                remove(Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET)
            }
            migrated
        } else {
            Defaults.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT
        }
        mPopupKeysVerticalOffsetFraction = mPopupKeysVerticalOffsetPercent / 100f
        mAnimationSpeedScale = prefs.getFloat(Settings.PREF_ANIMATION_SPEED_SCALE, Defaults.PREF_ANIMATION_SPEED_SCALE)
        mSpaceLongPress = Settings.readSpaceLongPress(prefs)
        mShowsEmojiKey = prefs.getBoolean(Settings.PREF_SHOW_EMOJI_KEY, Defaults.PREF_SHOW_EMOJI_KEY)
        mVarToolbarDirection = mToolbarMode != ToolbarMode.HIDDEN && prefs.getBoolean(Settings.PREF_VARIABLE_TOOLBAR_DIRECTION, Defaults.PREF_VARIABLE_TOOLBAR_DIRECTION)
        mUsePersonalizedDicts = prefs.getBoolean(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, Defaults.PREF_KEY_USE_PERSONALIZED_DICTS)
        mEnableSpellCheckerService = prefs.getBoolean(Settings.PREF_ENABLE_SPELL_CHECKER_SERVICE, Defaults.PREF_ENABLE_SPELL_CHECKER_SERVICE)
        mEnableClipboardListener = prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_LISTENER, Defaults.PREF_ENABLE_CLIPBOARD_LISTENER)
        mEnableAppSyncListener = prefs.getBoolean(Settings.PREF_ENABLE_APP_SYNC_LISTENER, Defaults.PREF_ENABLE_APP_SYNC_LISTENER)
        mUseDoubleSpacePeriod = prefs.getBoolean(Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD, Defaults.PREF_KEY_USE_DOUBLE_SPACE_PERIOD) && mInputAttributes.mIsGeneralTextInput
        mBlockPotentiallyOffensive = prefs.getBoolean(Settings.PREF_BLOCK_POTENTIALLY_OFFENSIVE, Defaults.PREF_BLOCK_POTENTIALLY_OFFENSIVE)
        mUrlDetectionEnabled = prefs.getBoolean(Settings.PREF_URL_DETECTION, Defaults.PREF_URL_DETECTION)
        val globalAutoCorrect = prefs.getBoolean(Settings.PREF_AUTO_CORRECTION, Defaults.PREF_AUTO_CORRECTION)
        val appAutoCorrection = AppQuirksManager.getAutoCorrectionOverride(mInputAttributes.mTargetApplicationPackageName)
        mAutoCorrectionEnabledPerUserSettings = when (appAutoCorrection) {
            AppQuirksManager.AUTOCORRECT_FORCE_ENABLE -> true
            AppQuirksManager.AUTOCORRECT_FORCE_DISABLE -> false
            else -> globalAutoCorrect
        }
        mAutoCorrectTrigger = prefs.getString(Settings.PREF_AUTO_CORRECT_TRIGGER, Defaults.PREF_AUTO_CORRECT_TRIGGER) ?: Defaults.PREF_AUTO_CORRECT_TRIGGER
        val isForceEnabled = appAutoCorrection == AppQuirksManager.AUTOCORRECT_FORCE_ENABLE
        val shouldAutoCorrectForField = (mUrlDetectionEnabled || !InputTypeUtils.isUriOrEmailType(mInputAttributes.mInputType)) &&
                (isForceEnabled || mInputAttributes.mInputTypeShouldAutoCorrect || prefs.getBoolean(Settings.PREF_MORE_AUTO_CORRECTION, Defaults.PREF_MORE_AUTO_CORRECTION))
        mAutoCorrectEnabled = mAutoCorrectionEnabledPerUserSettings && shouldAutoCorrectForField
        mCenterSuggestionTextToEnter = prefs.getBoolean(Settings.PREF_CENTER_SUGGESTION_TEXT_TO_ENTER, Defaults.PREF_CENTER_SUGGESTION_TEXT_TO_ENTER)
        mCenterTypedWord = prefs.getBoolean(Settings.PREF_CENTER_TYPED_WORD, Defaults.PREF_CENTER_TYPED_WORD)
        mAutoCorrectionThreshold = if (mAutoCorrectEnabled) prefs.getFloat(Settings.PREF_AUTO_CORRECT_THRESHOLD, Defaults.PREF_AUTO_CORRECT_THRESHOLD) else Float.MAX_VALUE
        mScoreLimitForAutocorrect = if (mAutoCorrectionThreshold < 0) 600000 else (if (mAutoCorrectionThreshold < 0.07f) 800000 else 950000)
        mAutoCorrectShortcuts = prefs.getBoolean(Settings.PREF_AUTOCORRECT_SHORTCUTS, Defaults.PREF_AUTOCORRECT_SHORTCUTS)
        mAutoCorrectWordsWithNumbers = prefs.getBoolean(Settings.PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS,
            Defaults.PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS)
        mRememberFloatingKeyboard = prefs.getBoolean(Settings.PREF_REMEMBER_FLOATING_KEYBOARD, Defaults.PREF_REMEMBER_FLOATING_KEYBOARD)
        mFloatingKeyboardLandscape = prefs.getBoolean(Settings.PREF_FLOATING_KEYBOARD_LANDSCAPE, Defaults.PREF_FLOATING_KEYBOARD_LANDSCAPE)
        mPersistTextEditMode = prefs.getBoolean(Settings.PREF_PERSIST_TEXT_EDIT_MODE, Defaults.PREF_PERSIST_TEXT_EDIT_MODE)
        mBackspaceRevertsAutocorrect = prefs.getBoolean(Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT, Defaults.PREF_BACKSPACE_REVERTS_AUTOCORRECT)
        mAutoCorrectIndicatorUnderline = prefs.getBoolean(Settings.PREF_AUTO_CORRECT_INDICATOR_UNDERLINE, Defaults.PREF_AUTO_CORRECT_INDICATOR_UNDERLINE)
        mBackspaceRepeatDeletesWords = prefs.getBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, Defaults.PREF_BACKSPACE_REPEAT_DELETES_WORDS)
        mDisableMultiWordSuggestions = prefs.getBoolean(Settings.PREF_DISABLE_MULTI_WORD_SUGGESTIONS, Defaults.PREF_DISABLE_MULTI_WORD_SUGGESTIONS)
        mBigramPredictionEnabled = prefs.getBoolean(Settings.PREF_BIGRAM_PREDICTIONS, Defaults.PREF_BIGRAM_PREDICTIONS)
        mPrioritizePersonalSuggestions = prefs.getBoolean(Settings.PREF_PRIORITIZE_PERSONAL_SUGGESTIONS, Defaults.PREF_PRIORITIZE_PERSONAL_SUGGESTIONS)
        mSuggestionBalance = prefs.getInt(Settings.PREF_SUGGESTION_BALANCE, Defaults.PREF_SUGGESTION_BALANCE)

        var boostLevel = 500
        try {
            boostLevel = (prefs.getString(Settings.PREF_NEXT_WORD_BOOST_LEVEL, Defaults.PREF_NEXT_WORD_BOOST_LEVEL) ?: Defaults.PREF_NEXT_WORD_BOOST_LEVEL).toInt()
        } catch (e: Exception) {
            boostLevel = 500
        }
        mNextWordBoostLevel = boostLevel
        mNextWordStrictNgram = prefs.getBoolean(Settings.PREF_NEXT_WORD_STRICT_NGRAM, Defaults.PREF_NEXT_WORD_STRICT_NGRAM)
        mSuggestPunctuation = prefs.getBoolean(Settings.PREF_SUGGEST_PUNCTUATION, Defaults.PREF_SUGGEST_PUNCTUATION)
        mSuggestClipboardContent = prefs.getBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, Defaults.PREF_SUGGEST_CLIPBOARD_CONTENT)
        mSuggestScreenshots = prefs.getBoolean(Settings.PREF_SUGGEST_SCREENSHOTS, Defaults.PREF_SUGGEST_SCREENSHOTS)
        mInlineMathCalculation = prefs.getBoolean(Settings.PREF_INLINE_MATH_CALCULATION, Defaults.PREF_INLINE_MATH_CALCULATION)
        mCompressScreenshots = prefs.getBoolean(Settings.PREF_COMPRESS_SCREENSHOTS, Defaults.PREF_COMPRESS_SCREENSHOTS)
        mDoubleSpacePeriodTimeout = 1100L
        mHasHardwareKeyboard = Settings.readHasHardwareKeyboard(res.configuration)
        mShowToolbarOnly = mHasHardwareKeyboard && prefs.getBoolean(Settings.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, Defaults.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD)

        val isLandscape = mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE
        val displayWidthDp = TypedValueCompat.pxToDp(res.displayMetrics.widthPixels.toFloat(), res.displayMetrics)
        mIsSplitKeyboardEnabled = Settings.readSplitKeyboardEnabled(prefs, isLandscape, mScreenProfile)
        mSplitKeyboardSpacerRelativeWidth = if (mIsSplitKeyboardEnabled)
            minOf(maxOf((displayWidthDp - 600f) / 600f + 0.15f, 0.15f), 0.35f) * Settings.readSplitSpacerScale(prefs, isLandscape, mScreenProfile)
        else 0f

        mQuickPinToolbarKeys = mToolbarMode == ToolbarMode.EXPANDABLE && !mSplitToolbar && prefs.getBoolean(Settings.PREF_QUICK_PIN_TOOLBAR_KEYS, Defaults.PREF_QUICK_PIN_TOOLBAR_KEYS)
        mScreenMetrics = Settings.readScreenMetrics(res)
        mKeyLongpressTimeout = prefs.getInt(Settings.PREF_KEY_LONGPRESS_TIMEOUT, Defaults.PREF_KEY_LONGPRESS_TIMEOUT)
        mKeypressVibrationDuration = prefs.getInt(Settings.PREF_VIBRATION_DURATION_SETTINGS, Defaults.PREF_VIBRATION_DURATION_SETTINGS)
        mKeypressVibrationAmplitude = prefs.getInt(Settings.PREF_VIBRATION_AMPLITUDE_SETTINGS, Defaults.PREF_VIBRATION_AMPLITUDE_SETTINGS)
        mHapticEngine = prefs.getString(Settings.PREF_HAPTIC_ENGINE, Defaults.PREF_HAPTIC_ENGINE) ?: Defaults.PREF_HAPTIC_ENGINE
        mKeypressSoundVolume = prefs.getFloat(Settings.PREF_KEYPRESS_SOUND_VOLUME, Defaults.PREF_KEYPRESS_SOUND_VOLUME)
        mKeypressSoundStyle = prefs.getString(Settings.PREF_KEYPRESS_SOUND_STYLE, Defaults.PREF_KEYPRESS_SOUND_STYLE) ?: Defaults.PREF_KEYPRESS_SOUND_STYLE
        mSoundPitchScale = prefs.getFloat(Settings.PREF_SOUND_PITCH_SCALE, Defaults.PREF_SOUND_PITCH_SCALE)
        mSoundRandomPitch = prefs.getBoolean(Settings.PREF_SOUND_RANDOM_PITCH, Defaults.PREF_SOUND_RANDOM_PITCH)
        mSoundStereoPan = prefs.getBoolean(Settings.PREF_SOUND_STEREO_PAN, Defaults.PREF_SOUND_STEREO_PAN)
        mSoundDynamicVelocity = prefs.getBoolean(Settings.PREF_SOUND_DYNAMIC_VELOCITY, Defaults.PREF_SOUND_DYNAMIC_VELOCITY)
        mSoundMuteInSilent = prefs.getBoolean(Settings.PREF_SOUND_MUTE_IN_SILENT, Defaults.PREF_SOUND_MUTE_IN_SILENT)
        mSoundMuteInDnd = prefs.getBoolean(Settings.PREF_SOUND_MUTE_IN_DND, Defaults.PREF_SOUND_MUTE_IN_DND)
        mSoundPlayOverBluetooth = prefs.getBoolean(Settings.PREF_SOUND_PLAY_OVER_BLUETOOTH, Defaults.PREF_SOUND_PLAY_OVER_BLUETOOTH)
        mSoundVolSpace = prefs.getFloat(Settings.PREF_SOUND_VOL_SPACE, Defaults.PREF_SOUND_VOL_SPACE)
        mSoundVolDelete = prefs.getFloat(Settings.PREF_SOUND_VOL_DELETE, Defaults.PREF_SOUND_VOL_DELETE)
        mSoundVolEnter = prefs.getFloat(Settings.PREF_SOUND_VOL_ENTER, Defaults.PREF_SOUND_VOL_ENTER)
        mSoundVolModifiers = prefs.getFloat(Settings.PREF_SOUND_VOL_MODIFIERS, Defaults.PREF_SOUND_VOL_MODIFIERS)
        mEnableEmojiAltPhysicalKey = prefs.getBoolean(Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, Defaults.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY)
        mGestureMethod = prefs.getString(Settings.PREF_GESTURE_METHOD, "fallback") ?: "fallback"
        mFullKeyboardSwipe = Settings.readFullKeyboardSwipe(prefs)
        mFlickTyping = mFullKeyboardSwipe == KeyboardActionListener.SWIPE_NO_ACTION && prefs.getBoolean(Settings.PREF_FLICK_TYPING, Defaults.PREF_FLICK_TYPING)
        mGestureInputEnabled = JniUtils.sHaveGestureLib && mFullKeyboardSwipe == KeyboardActionListener.SWIPE_NO_ACTION && !mFlickTyping &&
            prefs.getBoolean(Settings.PREF_GESTURE_INPUT, Defaults.PREF_GESTURE_INPUT)
        mGestureTrailEnabled = prefs.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, Defaults.PREF_GESTURE_PREVIEW_TRAIL)
        mGestureFloatingPreviewTextEnabled = !mInputAttributes.mDisableGestureFloatingPreviewText && prefs.getBoolean(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
        mGestureFloatingPreviewDynamicEnabled = Settings.readGestureDynamicPreviewEnabled(prefs)
        mGestureFastTypingCooldown = prefs.getInt(Settings.PREF_GESTURE_FAST_TYPING_COOLDOWN, Defaults.PREF_GESTURE_FAST_TYPING_COOLDOWN)
        mGestureTrailFadeoutDuration = prefs.getInt(Settings.PREF_GESTURE_TRAIL_FADEOUT_DURATION, Defaults.PREF_GESTURE_TRAIL_FADEOUT_DURATION)
        mSuggestionStripHiddenPerUserSettings = mToolbarMode == ToolbarMode.HIDDEN || mToolbarMode == ToolbarMode.TOOLBAR_KEYS

        val moreAutoCorrection = prefs.getBoolean(Settings.PREF_MORE_AUTO_CORRECTION, Defaults.PREF_MORE_AUTO_CORRECTION)
        val isUriOrEmail = InputTypeUtils.isUriOrEmailType(mInputAttributes.mInputType)
        val appQuirkAlwaysShowSuggestions = AppQuirksManager.isAlwaysShowSuggestions(mInputAttributes.mTargetApplicationPackageName)
        val alwaysShow = appQuirkAlwaysShowSuggestions || prefs.getBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, Defaults.PREF_ALWAYS_SHOW_SUGGESTIONS)
        mOverrideShowingSuggestions = mInputAttributes.mMayOverrideShowingSuggestions && (alwaysShow || (moreAutoCorrection && !isUriOrEmail)) && ((mInputAttributes.mInputType and InputType.TYPE_MASK_VARIATION) != InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT || (!prefs.getBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT, Defaults.PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT) || appQuirkAlwaysShowSuggestions))

        val suggestionsEnabled = prefs.getBoolean(Settings.PREF_SHOW_SUGGESTIONS, Defaults.PREF_SHOW_SUGGESTIONS)
        mSuggestionsEnabledPerUserSettings = suggestionsEnabled && (mInputAttributes.mShouldShowSuggestions || mOverrideShowingSuggestions) && !mSuggestionStripHiddenPerUserSettings
        val suggestionsCount = prefs.getInt(Settings.PREF_SUGGESTIONS_COUNT_IN_STRIP, Defaults.PREF_SUGGESTIONS_COUNT_IN_STRIP)
        mAutoSuggestionCount = suggestionsCount == Defaults.SUGGESTIONS_COUNT_AUTO
        // what everything but the strip layout uses in auto mode
        mSuggestionsCountInStrip = if (mAutoSuggestionCount) 5 else suggestionsCount
        mSecondaryStripVisible = mToolbarMode != ToolbarMode.HIDDEN || !mToolbarHidingGlobal
        mIncognitoModeEnabled = if (AppQuirksManager.isNonIncognitoApp(mInputAttributes.mTargetApplicationPackageName)) {
            mInputAttributes.mIsPasswordField
        } else {
            prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, Defaults.PREF_ALWAYS_INCOGNITO_MODE) || mInputAttributes.mNoLearning || mInputAttributes.mIsPasswordField
        }
        mKeyboardHeightScale = Settings.readHeightScale(prefs, isLandscape, mScreenProfile)
        mSpaceSwipeHorizontal = Settings.readHorizontalSpaceSwipe(prefs)
        mSpaceSwipeVertical = Settings.readVerticalSpaceSwipe(prefs)
        mSpaceSwipeVerticalDown = Settings.readVerticalDownSpaceSwipe(prefs)
        mVerticalSwipeThreshold = prefs.getInt(Settings.PREF_VERTICAL_SWIPE_THRESHOLD, Defaults.PREF_VERTICAL_SWIPE_THRESHOLD)
        mFlickDistance = prefs.getInt(Settings.PREF_FLICK_DISTANCE, Defaults.PREF_FLICK_DISTANCE)
        mFlickDownSymbols = prefs.getBoolean(Settings.PREF_FLICK_DOWN_SYMBOLS, Defaults.PREF_FLICK_DOWN_SYMBOLS)
        mCursorSwipeStep = prefs.getInt(Settings.PREF_CURSOR_SWIPE_STEP, Defaults.PREF_CURSOR_SWIPE_STEP)
        mLanguageSwipeDistance = prefs.getInt(Settings.PREF_LANGUAGE_SWIPE_DISTANCE, Defaults.PREF_LANGUAGE_SWIPE_DISTANCE)
        mTouchpadSensitivity = prefs.getInt(Settings.PREF_TOUCHPAD_SENSITIVITY, Defaults.PREF_TOUCHPAD_SENSITIVITY)
        mTouchpadFullscreen = prefs.getBoolean(Settings.PREF_TOUCHPAD_FULLSCREEN, Defaults.PREF_TOUCHPAD_FULLSCREEN)
        mForceAutoCaps = prefs.getBoolean(Settings.PREF_FORCE_AUTO_CAPS, Defaults.PREF_FORCE_AUTO_CAPS)
        mShiftRecapitalizesWord = prefs.getBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, Defaults.PREF_SHIFT_RECAPITALIZES_WORD)
        mClipboardSkipSensitive = prefs.getBoolean(Settings.PREF_CLIPBOARD_SKIP_SENSITIVE, Defaults.PREF_CLIPBOARD_SKIP_SENSITIVE)
        mDeleteSwipeEnabled = prefs.getBoolean(Settings.PREF_DELETE_SWIPE, Defaults.PREF_DELETE_SWIPE)
        mDeleteSwipeWordByWord = prefs.getBoolean(Settings.PREF_DELETE_SWIPE_WORD_BY_WORD, Defaults.PREF_DELETE_SWIPE_WORD_BY_WORD)
        mAutoPairSymbols = prefs.getBoolean(Settings.PREF_AUTO_PAIR_SYMBOLS, Defaults.PREF_AUTO_PAIR_SYMBOLS)
        mAutospaceAfterPunctuation = prefs.getBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, Defaults.PREF_AUTOSPACE_AFTER_PUNCTUATION)
        mAutospaceAfterEmoji = prefs.getBoolean(Settings.PREF_AUTOSPACE_AFTER_EMOJI, Defaults.PREF_AUTOSPACE_AFTER_EMOJI)
        mAutospaceAfterSuggestion = prefs.getBoolean(Settings.PREF_AUTOSPACE_AFTER_SUGGESTION, Defaults.PREF_AUTOSPACE_AFTER_SUGGESTION)
        mImmediateAutoSpace = prefs.getBoolean(Settings.PREF_IMMEDIATE_AUTO_SPACE, Defaults.PREF_IMMEDIATE_AUTO_SPACE)
        mAutospaceAfterGestureTyping = prefs.getBoolean(Settings.PREF_AUTOSPACE_AFTER_GESTURE_TYPING, Defaults.PREF_AUTOSPACE_AFTER_GESTURE_TYPING)
        mAutospaceBeforeGestureTyping = prefs.getBoolean(Settings.PREF_AUTOSPACE_BEFORE_GESTURE_TYPING, Defaults.PREF_AUTOSPACE_BEFORE_GESTURE_TYPING)
        mShiftRemovesAutospace = prefs.getBoolean(Settings.PREF_SHIFT_REMOVES_AUTOSPACE, Defaults.PREF_SHIFT_REMOVES_AUTOSPACE)
        mPreserveSpaceBeforePunctuation = prefs.getBoolean(Settings.PREF_PRESERVE_SPACE_BEFORE_PUNCTUATION, Defaults.PREF_PRESERVE_SPACE_BEFORE_PUNCTUATION)
        mClipboardHistoryEnabled = prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, Defaults.PREF_ENABLE_CLIPBOARD_HISTORY)
        mClipboardHistoryRetentionTime = prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME).toLong()
        mClipboardHistoryMaxEntries = prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, Defaults.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES)
        mClipboardHistoryPinnedFirst = prefs.getBoolean(Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST, Defaults.PREF_CLIPBOARD_HISTORY_PINNED_FIRST)
        mClipboardFoldPinned = prefs.getBoolean(Settings.PREF_CLIPBOARD_FOLD_PINNED, Defaults.PREF_CLIPBOARD_FOLD_PINNED)
        mOneHandedModeEnabled = Settings.readOneHandedModeEnabled(prefs, isLandscape, mIsSplitKeyboardEnabled)
        mOneHandedModeGravity = Settings.readOneHandedModeGravity(prefs, isLandscape, mIsSplitKeyboardEnabled)
        mOneHandedModeScale = if (mOneHandedModeEnabled) {
            val baseScale = res.getFraction(R.fraction.config_one_handed_mode_width, 1, 1)
            val extraScale = Settings.readOneHandedModeScale(prefs, isLandscape, mIsSplitKeyboardEnabled)
            1f - (1f - baseScale) * extraScale
        } else 1f
        mSecondaryLocales = getSecondaryLocales(selectedSubtype.extraValue)
        mShowMorePopupKeys = if (selectedSubtype.isAsciiCapable) getMoreKeys(selectedSubtype, prefs) else POPUP_KEYS_NORMAL
        mColors = KeyboardTheme.getColorsForCurrentTheme(context)
        mPopupKeyTypes = getPopupKeyTypes(selectedSubtype, prefs)
        mPopupKeyLabelSources = getPopupKeyLabelSources(selectedSubtype, prefs)
        mAddToPersonalDictionary = prefs.getBoolean(Settings.PREF_ADD_TO_PERSONAL_DICTIONARY, Defaults.PREF_ADD_TO_PERSONAL_DICTIONARY)
        val rawThreshold = prefs.getInt(Settings.PREF_ADD_TO_PERSONAL_DICT_THRESHOLD, Defaults.PREF_ADD_TO_PERSONAL_DICT_THRESHOLD)
        mAddToPersonalDictThreshold = if (rawThreshold in 3..10) rawThreshold else Defaults.PREF_ADD_TO_PERSONAL_DICT_THRESHOLD
        mUseAppsDictionary = prefs.getBoolean(Settings.PREF_USE_APPS, Defaults.PREF_USE_APPS)
        mCustomNavBarColor = prefs.getBoolean(Settings.PREF_NAVBAR_COLOR, Defaults.PREF_NAVBAR_COLOR)
        mNarrowKeyGaps = prefs.getBoolean(Settings.PREF_NARROW_KEY_GAPS, Defaults.PREF_NARROW_KEY_GAPS)
        mNarrowKeyGapsLevel = prefs.getInt(Settings.PREF_NARROW_KEY_GAPS_LEVEL, Defaults.PREF_NARROW_KEY_GAPS_LEVEL)
        mThemeKeyBorders = prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
        mKeyBorderRadius = prefs.getFloat(Settings.PREF_KEY_BORDER_RADIUS, Defaults.PREF_KEY_BORDER_RADIUS)
        mKeyBorderRadiusFunctional = prefs.getFloat(Settings.PREF_KEY_BORDER_RADIUS_FUNCTIONAL, Defaults.PREF_KEY_BORDER_RADIUS_FUNCTIONAL)
        mKeyBorderRadiusAction = prefs.getFloat(Settings.PREF_KEY_BORDER_RADIUS_ACTION, Defaults.PREF_KEY_BORDER_RADIUS_ACTION)
        mSettingsValuesForSuggestion = SettingsValuesForSuggestion(mBlockPotentiallyOffensive, prefs.getBoolean(Settings.PREF_GESTURE_SPACE_AWARE, Defaults.PREF_GESTURE_SPACE_AWARE), mGestureMethod)
        mSpacingAndPunctuations = SpacingAndPunctuations(res, mUrlDetectionEnabled, isSymbolComposingApp)
        mBottomPaddingScale = Settings.readBottomPaddingScale(prefs, isLandscape, mScreenProfile)
        mSidePaddingScale = Settings.readSidePaddingScale(prefs, isLandscape, mIsSplitKeyboardEnabled, mScreenProfile)
        mLongPressSymbolsForNumpad = prefs.getBoolean(Settings.PREFS_LONG_PRESS_SYMBOLS_FOR_NUMPAD, Defaults.PREFS_LONG_PRESS_SYMBOLS_FOR_NUMPAD)
        mAutoShowToolbarOnSelect = mToolbarMode == ToolbarMode.EXPANDABLE && !mSplitToolbar && prefs.getBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR_ON_SELECT, Defaults.PREF_AUTO_SHOW_TOOLBAR_ON_SELECT)
        mAutoShowToolbar = mToolbarMode == ToolbarMode.EXPANDABLE && !mSplitToolbar && !mAutoShowToolbarOnSelect && prefs.getBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR, Defaults.PREF_AUTO_SHOW_TOOLBAR)
        mAutoHideToolbar = mSuggestionsEnabledPerUserSettings && !mSplitToolbar && prefs.getBoolean(Settings.PREF_AUTO_HIDE_TOOLBAR, Defaults.PREF_AUTO_HIDE_TOOLBAR)
        mAutoShowToolbarNoSuggestions = mToolbarMode == ToolbarMode.EXPANDABLE && !mSplitToolbar && prefs.getBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR_NO_SUGGESTIONS, Defaults.PREF_AUTO_SHOW_TOOLBAR_NO_SUGGESTIONS)
        mToolbarSwipeUp = Settings.readToolbarSwipeUp(prefs)
        mToolbarSwipeDown = Settings.readToolbarSwipeDown(prefs)
        mToolbarSwipeDownDismiss = mToolbarSwipeDown == KeyboardActionListener.SWIPE_HIDE_KEYBOARD
        mAutoHidePinnedKeys = mToolbarMode == ToolbarMode.EXPANDABLE && !mSplitToolbar && prefs.getBoolean(Settings.PREF_AUTO_HIDE_PINNED_KEYS, Defaults.PREF_AUTO_HIDE_PINNED_KEYS)
        mRememberToolbarState = prefs.getBoolean(Settings.PREF_REMEMBER_TOOLBAR_STATE, Defaults.PREF_REMEMBER_TOOLBAR_STATE)
        mFadeUnavailableToolbarKeys = prefs.getBoolean(Settings.PREF_FADE_UNAVAILABLE_TOOLBAR_KEYS, Defaults.PREF_FADE_UNAVAILABLE_TOOLBAR_KEYS)

        if (!prefs.contains(Settings.PREF_AUTO_HIDE_PINNED_KEYS)) {
            prefs.edit().putBoolean(Settings.PREF_AUTO_HIDE_PINNED_KEYS, Defaults.PREF_AUTO_HIDE_PINNED_KEYS).apply()
        }

        mAlphaAfterEmojiInEmojiView = prefs.getBoolean(Settings.PREF_ABC_AFTER_EMOJI, Defaults.PREF_ABC_AFTER_EMOJI)
        mAlphaAfterClipHistoryEntry = prefs.getBoolean(Settings.PREF_ABC_AFTER_CLIP, Defaults.PREF_ABC_AFTER_CLIP)
        mAlphaAfterSymbolAndSpace = prefs.getBoolean(Settings.PREF_ABC_AFTER_SYMBOL_SPACE, Defaults.PREF_ABC_AFTER_SYMBOL_SPACE)
        mAlphaAfterNumpadAndSpace = prefs.getBoolean(Settings.PREF_ABC_AFTER_NUMPAD_SPACE, Defaults.PREF_ABC_AFTER_NUMPAD_SPACE)
        mAbcOnReopen = prefs.getBoolean(Settings.PREF_ABC_ON_REOPEN, Defaults.PREF_ABC_ON_REOPEN)
        mRemoveRedundantPopups = prefs.getBoolean(Settings.PREF_REMOVE_REDUNDANT_POPUPS, Defaults.PREF_REMOVE_REDUNDANT_POPUPS)
        mSpaceBarText = prefs.getString(Settings.PREF_SPACE_BAR_TEXT, Defaults.PREF_SPACE_BAR_TEXT) ?: Defaults.PREF_SPACE_BAR_TEXT
        val letters = prefs.getInt(Settings.PREF_LETTER_FONT_WEIGHT, Defaults.PREF_KEY_FONT_WEIGHT)
        val symbols = prefs.getInt(Settings.PREF_SYMBOL_FONT_WEIGHT, Defaults.PREF_KEY_FONT_WEIGHT)
        mKeyLabelWeights = if (letters == 0 && symbols == 0) null else KeyLabelWeights(letters, symbols)
        mFontSizeMultiplier = prefs.getFloat(Settings.PREF_FONT_SCALE, Defaults.PREF_FONT_SCALE)
        mSecondaryFontScale = prefs.getFloat(Settings.PREF_SECONDARY_FONT_SCALE, Defaults.PREF_SECONDARY_FONT_SCALE)
        val weight = prefs.getInt(Settings.PREF_FLICK_FONT_WEIGHT, Defaults.PREF_KEY_FONT_WEIGHT)
        if (weight in 100..900) mFlickLabelWeights = KeyLabelWeights(weight, weight)
        mFontSizeMultiplierEmoji = prefs.getFloat(Settings.PREF_EMOJI_FONT_SCALE, Defaults.PREF_EMOJI_FONT_SCALE)
        mClipboardFontScale = prefs.getFloat(Settings.PREF_CLIPBOARD_FONT_SCALE, Defaults.PREF_CLIPBOARD_FONT_SCALE)
        mEmojiKeyFit = prefs.getBoolean(Settings.PREF_EMOJI_KEY_FIT, Defaults.PREF_EMOJI_KEY_FIT)
    }

    fun isApplicationSpecifiedCompletionsOn(): Boolean {
        return mInputAttributes.mApplicationSpecifiedCompletionOn
    }

    fun needsToLookupSuggestions(): Boolean {
        return (mInputAttributes.mShouldShowSuggestions || mOverrideShowingSuggestions || isSymbolComposingApp) && (mAutoCorrectEnabled || mSuggestionsEnabledPerUserSettings || isSymbolComposingApp)
    }

    fun isSuggestionsEnabledPerUserSettings(): Boolean {
        return mSuggestionsEnabledPerUserSettings
    }

    fun isWordSeparator(code: Int): Boolean {
        return mSpacingAndPunctuations.isWordSeparator(code)
    }

    fun isWordConnector(code: Int): Boolean {
        return mSpacingAndPunctuations.isWordConnector(code)
    }

    fun isWordCodePoint(code: Int): Boolean {
        return mSpacingAndPunctuations.isWordCodePoint(code)
    }

    fun isUsuallyPrecededBySpace(code: Int): Boolean {
        return mSpacingAndPunctuations.isUsuallyPrecededBySpace(code)
    }

    fun isUsuallyFollowedBySpace(code: Int): Boolean {
        return mSpacingAndPunctuations.isUsuallyFollowedBySpace(code)
    }

    val isDirectCommitApp: Boolean = AppQuirksManager.isDirectCommitApp(mInputAttributes.mTargetApplicationPackageName)
    val isAutoSpaceDisabled: Boolean = AppQuirksManager.isAutoSpaceDisabled(mInputAttributes.mTargetApplicationPackageName)

    fun shouldInsertSpacesAutomatically(): Boolean {
        return mInputAttributes.mShouldInsertSpacesAutomatically && !isAutoSpaceDisabled
    }

    fun isLanguageSwitchKeyEnabled(): Boolean {
        if (!mShowsLanguageSwitchKey) {
            return false
        }
        val imm = RichInputMethodManager.getInstance()
        if (!mLanguageSwitchKeyToOtherSubtypes) {
            return imm.hasMultipleEnabledIMEsOrSubtypes(false)
        }
        if (!mLanguageSwitchKeyToOtherImes) {
            return imm.hasMultipleEnabledSubtypesInThisIme(false)
        }
        return imm.hasMultipleEnabledSubtypesInThisIme(false) || imm.hasMultipleEnabledIMEsOrSubtypes(false)
    }

    fun isSameInputType(editorInfo: EditorInfo): Boolean {
        return mInputAttributes.isSameInputType(editorInfo)
    }

    fun hasSameOrientation(configuration: Configuration): Boolean {
        return mDisplayOrientation == configuration.orientation
    }

    fun dump(): String = """
Current settings :
   mSpacingAndPunctuations = ${mSpacingAndPunctuations.dump()}
   mAutoCap = $mAutoCap
   mVibrateOn = $mVibrateOn
   mSoundOn = $mSoundOn
   mKeyPreviewPopupOn = $mKeyPreviewPopupOn
   mShowsVoiceInputKey = $mShowsVoiceInputKey
   mLanguageSwitchKeyToOtherImes = $mLanguageSwitchKeyToOtherImes
   mLanguageSwitchKeyToOtherSubtypes = $mLanguageSwitchKeyToOtherSubtypes
   mUsePersonalizedDicts = $mUsePersonalizedDicts
   mUseDoubleSpacePeriod = $mUseDoubleSpacePeriod
   mBlockPotentiallyOffensive = $mBlockPotentiallyOffensive
   mBigramPredictionEnabled = $mBigramPredictionEnabled
   mFullKeyboardSwipe = $mFullKeyboardSwipe
   mGestureInputEnabled = $mGestureInputEnabled
   mGestureTrailEnabled = $mGestureTrailEnabled
   mGestureFloatingPreviewTextEnabled = $mGestureFloatingPreviewTextEnabled
   mSlidingKeyInputPreviewEnabled = $mSlidingKeyInputPreviewEnabled
   mKeyLongpressTimeout = $mKeyLongpressTimeout
   mLocale = $mLocale
   mCurrentKeyboardScript = $mCurrentKeyboardScript
   mInputAttributes = $mInputAttributes
   mKeypressVibrationDuration = $mKeypressVibrationDuration
   mKeypressVibrationAmplitude = $mKeypressVibrationAmplitude
   mHapticEngine = $mHapticEngine
   mKeypressSoundVolume = $mKeypressSoundVolume
   mAutoCorrectEnabled = $mAutoCorrectEnabled
   mAutoCorrectIndicatorUnderline = $mAutoCorrectIndicatorUnderline
   mAbcOnReopen = $mAbcOnReopen
   mAutoCorrectionThreshold = $mAutoCorrectionThreshold
   mAutoCorrectionEnabledPerUserSettings = $mAutoCorrectionEnabledPerUserSettings
   mSuggestionsEnabledPerUserSettings = $mSuggestionsEnabledPerUserSettings
   mDisplayOrientation = $mDisplayOrientation
    """.trimIndent()
}
