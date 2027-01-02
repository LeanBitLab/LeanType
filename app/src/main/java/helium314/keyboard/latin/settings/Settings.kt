/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.settings

import android.provider.Settings.Global
import kotlinx.serialization.json.Json
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.content.edit
import android.view.ContextThemeWrapper
import android.view.inputmethod.EditorInfo
import androidx.annotation.StringRes
import helium314.keyboard.compat.locale
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.utils.BitmapUtils
import helium314.keyboard.latin.utils.CenterCropDrawable
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.FastBlurEngine
import helium314.keyboard.latin.utils.WallpaperFetcher
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.runInLocale
import helium314.keyboard.latin.utils.ScriptUtils

import helium314.keyboard.latin.utils.StatsUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.clearCustomToolbarKeyCodes
import helium314.keyboard.latin.utils.getCustomKeyCode
import helium314.keyboard.latin.utils.getCustomLongpressKeyCode
import helium314.keyboard.latin.utils.ToolbarMode
import java.io.File
import java.util.Locale
import helium314.keyboard.latin.settings.Defaults.default
import java.util.concurrent.locks.ReentrantLock

class Settings private constructor() : SharedPreferences.OnSharedPreferenceChangeListener {
    private var mContext: Context? = null
    private var mPrefs: SharedPreferences? = null
    private var mSettingsValues: SettingsValues? = null
    private val mSettingsValuesLock = ReentrantLock()

    private fun onCreate(context: Context) {
        val appContext = context.applicationContext ?: context
        mContext = appContext
        val prefs = appContext.prefs()
        mPrefs = prefs
    }

    fun onDestroy() {
        mPrefs?.unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if (dontReloadOnChanged.contains(key) || (key != null && key.startsWith(PREF_SAVED_APP_SUBTYPE_PREFIX))) return
        mSettingsValuesLock.lock()
        try {
            val context = mContext
            val currentValues = mSettingsValues
            if (context == null || currentValues == null) {
                return
            }
            clearCustomToolbarKeyCodes()
            loadSettings(context, currentValues.mLocale, currentValues.mInputAttributes, currentValues.mCurrentKeyboardScript)
            StatsUtils.onLoadSettings(currentValues)
            helium314.keyboard.latin.LatinIME.sSettingsDirty = true
        } finally {
            mSettingsValuesLock.unlock()
        }
        if (PREF_ADDITIONAL_SUBTYPES == key) {
            mContext?.let { SubtypeSettings.reloadEnabledSubtypes(it) }
        }
        if (PREF_APP_LANGUAGE == key) {
            helium314.keyboard.latin.LatinIME.getInstance()?.let { ime ->
                ime.handler.post { ime.onAppLanguageChanged() }
            }
        }
    }

    fun loadSettings(context: Context) {
        if (mSettingsValues != null) return
        val locale = context.resources.configuration.locale()
        val inputAttributes = InputAttributes(EditorInfo(), false, context.packageName)
        loadSettings(context, locale, inputAttributes, ScriptUtils.SCRIPT_UNKNOWN)
    }

    fun loadSettings(context: Context, locale: Locale?, inputAttributes: InputAttributes, currentKeyboardScript: String) {
        val appContext = context.applicationContext ?: context
        mSettingsValuesLock.lock()
        mContext = appContext
        try {
            val prefs = mPrefs ?: appContext.prefs().also { mPrefs = it }
            Log.i(TAG, "loadSettings")
            helium314.keyboard.latin.style.UnicodeStyleEngine.setCustomStyles(prefs.getString(PREF_CUSTOM_TEXT_STYLES, Defaults.PREF_CUSTOM_TEXT_STYLES) ?: "")
            val actualLocale = locale ?: context.resources.configuration.locale()
            // application context to not keep the caller alive, but with the caller's configuration:
            // the application's own one can lag behind while the screen rotates
            val configContext = appContext.createConfigurationContext(Configuration(context.resources.configuration))
            mSettingsValues = runInLocale(configContext, actualLocale) { ctx ->
                SettingsValues(ctx, prefs, ctx.resources, inputAttributes, currentKeyboardScript)
            }
        } finally {
            mSettingsValuesLock.unlock()
        }
    }

    fun stopListener() {
        mPrefs?.unregisterOnSharedPreferenceChangeListener(this)
    }

    fun startListener() {
        mPrefs?.registerOnSharedPreferenceChangeListener(this)
    }

    val current: SettingsValues
        get() = mSettingsValues ?: getValues()

    fun toggleAutoCorrect() {
        val prefs = mPrefs ?: return
        val oldValue = prefs.getBoolean(PREF_AUTO_CORRECTION, Defaults.PREF_AUTO_CORRECTION)
        prefs.edit().putBoolean(PREF_AUTO_CORRECTION, !oldValue).apply()
    }

    fun toggleAutoCapitalization() {
        val prefs = mPrefs ?: return
        val oldValue = prefs.getBoolean(PREF_AUTO_CAP, Defaults.PREF_AUTO_CAP)
        prefs.edit().putBoolean(PREF_AUTO_CAP, !oldValue).apply()
    }

    fun toggleForceAutoCapitalization() {
        val prefs = mPrefs ?: return
        val oldValue = prefs.getBoolean(PREF_FORCE_AUTO_CAPS, Defaults.PREF_FORCE_AUTO_CAPS)
        prefs.edit().putBoolean(PREF_FORCE_AUTO_CAPS, !oldValue).apply()
    }

    fun toggleAlwaysIncognitoMode() {
        val prefs = mPrefs ?: return
        val oldValue = prefs.getBoolean(PREF_ALWAYS_INCOGNITO_MODE, Defaults.PREF_ALWAYS_INCOGNITO_MODE)
        prefs.edit().putBoolean(PREF_ALWAYS_INCOGNITO_MODE, !oldValue).apply()
    }

    fun writeOneHandedModeEnabled(enabled: Boolean) {
        val settingsValues = mSettingsValues ?: return
        val prefs = mPrefs ?: return
        val landscape = settingsValues.mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE
        val index = findIndexOfDefaultSetting(landscape, settingsValues.mIsSplitKeyboardEnabled)
        val key = createPrefKeyForBooleanSettings(PREF_ONE_HANDED_MODE_PREFIX, index, 2)
        prefs.edit().putBoolean(key, enabled).apply()
    }

    fun writeOneHandedModeScale(scale: Float?) {
        if (scale == null) return
        val settingsValues = mSettingsValues ?: return
        val prefs = mPrefs ?: return
        val landscape = settingsValues.mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE
        val index = findIndexOfDefaultSetting(landscape, settingsValues.mIsSplitKeyboardEnabled)
        val key = createPrefKeyForBooleanSettings(PREF_ONE_HANDED_SCALE_PREFIX, index, 2)
        prefs.edit().putFloat(key, scale).apply()
    }

    fun writeOneHandedModeGravity(gravity: Int) {
        val settingsValues = mSettingsValues ?: return
        val prefs = mPrefs ?: return
        val landscape = settingsValues.mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE
        val index = findIndexOfDefaultSetting(landscape, settingsValues.mIsSplitKeyboardEnabled)
        val key = createPrefKeyForBooleanSettings(PREF_ONE_HANDED_GRAVITY_PREFIX, index, 2)
        prefs.edit().putInt(key, gravity).apply()
    }

    fun writeSplitKeyboardEnabled(enabled: Boolean, isLandscape: Boolean) {
        val settingsValues = mSettingsValues ?: return
        val prefs = mPrefs ?: return
        saveSplitKeyboardEnabled(prefs, enabled, isLandscape, settingsValues.mScreenProfile)
    }

    fun readShowToolbarOnly(): Boolean {
        val settingsValues = mSettingsValues ?: return false
        val prefs = mPrefs ?: return false
        return settingsValues.mHasHardwareKeyboard && prefs.getBoolean(PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD, Defaults.PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD)
    }

    fun readClipboardHistoryPinnedFirst(): Boolean {
        val prefs = mPrefs ?: mContext?.prefs() ?: return Defaults.PREF_CLIPBOARD_HISTORY_PINNED_FIRST
        return prefs.getBoolean(PREF_CLIPBOARD_HISTORY_PINNED_FIRST, Defaults.PREF_CLIPBOARD_HISTORY_PINNED_FIRST)
    }

    fun readClipboardFoldPinned(): Boolean {
        val prefs = mPrefs ?: mContext?.prefs() ?: return Defaults.PREF_CLIPBOARD_FOLD_PINNED
        return prefs.getBoolean(PREF_CLIPBOARD_FOLD_PINNED, Defaults.PREF_CLIPBOARD_FOLD_PINNED)
    }

    val isTablet: Boolean
        get() = mContext?.resources?.getInteger(R.integer.config_screen_metrics)?.let { it >= 3 } ?: false

    @SuppressLint("DiscouragedApi")
    fun getStringResIdByName(name: String): Int {
        val context = mContext ?: return 0
        return context.resources.getIdentifier(name, "string", context.packageName)
    }

    fun getInLocale(@StringRes resId: Int, locale: java.util.Locale): String {
        val context = mContext ?: return ""
        return runInLocale(context, locale) { ctx -> ctx.getString(resId) }
    }

    fun readCustomCurrencyKey(): String {
        return mPrefs?.getString(PREF_CUSTOM_CURRENCY_KEY, Defaults.PREF_CUSTOM_CURRENCY_KEY) ?: Defaults.PREF_CUSTOM_CURRENCY_KEY
    }

    fun getCustomToolbarKeyCode(key: ToolbarKey): Int? {
        val prefs = mPrefs ?: return null
        return getCustomKeyCode(key, prefs)
    }

    fun getCustomToolbarLongpressCode(key: ToolbarKey): Int? {
        val prefs = mPrefs ?: return null
        return getCustomLongpressKeyCode(key, prefs)
    }

    fun saveSubtypeForApp(subtype: RichInputMethodSubtype, packageName: String?) {
        if (isSubtypePerApp() && !packageName.isNullOrEmpty()) {
            mPrefs?.edit()?.putString(PREF_SAVED_APP_SUBTYPE_PREFIX + packageName, subtype.rawSubtype.toSettingsSubtype().toPref())?.apply()
        }
    }

    fun getSubtypeForApp(packageName: String?): RichInputMethodSubtype? {
        if (!isSubtypePerApp() || packageName.isNullOrEmpty()) return null
        val subtypePref = mPrefs?.getString(PREF_SAVED_APP_SUBTYPE_PREFIX + packageName, null) ?: return null
        val settingsSubtype = subtypePref.toSettingsSubtype()
        var subtype = settingsSubtype.toEnabledSubtype()
        if (subtype == null) {
            subtype = RichInputMethodManager.getInstance().findSubtypeForHintLocale(settingsSubtype.locale)
        }
        return subtype?.let { RichInputMethodSubtype.get(it) }
    }

    private fun isSubtypePerApp(): Boolean {
        return mPrefs?.getBoolean(PREF_SAVE_SUBTYPE_PER_APP, Defaults.PREF_SAVE_SUBTYPE_PER_APP) ?: Defaults.PREF_SAVE_SUBTYPE_PER_APP
    }

    fun useSystemEmoji(): Boolean {
        return mPrefs?.getBoolean(PREF_USE_SYSTEM_EMOJI, Defaults.PREF_USE_SYSTEM_EMOJI) ?: Defaults.PREF_USE_SYSTEM_EMOJI
    }

    @get:JvmName("customTypefaceProperty")
    val customTypeface: Typeface?
        get() = getCustomTypeface()

    fun getCustomTypeface(): Typeface? {
        if (!sCustomTypefaceLoaded) {
            val context = mContext
            if (context != null) {
                try {
                    sCachedTypeface = Typeface.createFromFile(getCustomFontFile(context))
                } catch (ignored: Exception) {
                }
            }
        }
        sCustomTypefaceLoaded = true
        return sCachedTypeface
    }

    @get:JvmName("customEmojiTypefaceProperty")
    val customEmojiTypeface: Typeface?
        get() = getCustomEmojiTypeface()

    fun getCustomEmojiTypeface(): Typeface? {
        if (useSystemEmoji()) return null
        if (!sCustomEmojiTypefaceLoaded) {
            val context = mContext
            if (context != null) {
                try {
                    sCachedEmojiTypeface = Typeface.createFromFile(getCustomEmojiFontFile(context))
                } catch (ignored: Exception) {
                }
            }
        }
        sCustomEmojiTypefaceLoaded = true
        return sCachedEmojiTypeface
    }

    companion object {
        private const val TAG = "Settings"

        const val PREF_THEME_STYLE = "theme_style"
        const val PREF_ICON_STYLE = "icon_style"
        const val PREF_THEME_COLORS = "theme_colors"
        const val PREF_THEME_COLORS_NIGHT = "theme_colors_night"
        const val PREF_THEME_KEY_BORDERS = "theme_key_borders"
        const val PREF_KEY_BORDER_RADIUS = "key_border_radius"
        const val PREF_KEY_BORDER_RADIUS_FUNCTIONAL = "key_border_radius_functional"
        const val PREF_KEY_BORDER_RADIUS_ACTION = "key_border_radius_action"
        const val PREF_THEME_DAY_NIGHT = "theme_auto_day_night"
        const val PREF_BACKGROUND_BLUR_AMOUNT = "background_blur_amount"
        const val PREF_USE_SYSTEM_WALLPAPER = "use_system_wallpaper"
        /** id of the wallpaper in [getSystemWallpaperFile] */
        const val PREF_SYSTEM_WALLPAPER_ID = "system_wallpaper_id"
        const val PREF_USER_COLORS_PREFIX = "user_colors_"
        const val PREF_USER_ALL_COLORS_PREFIX = "user_all_colors_"
        const val PREF_USER_MORE_COLORS_PREFIX = "user_more_colors_"

        const val PREF_CUSTOM_ICON_NAMES = "custom_icon_names"
        const val PREF_TOOLBAR_CUSTOM_KEY_CODES = "toolbar_custom_key_codes"
        const val PREF_LAYOUT_PREFIX = "layout_"
        const val PREF_APP_QUIRKS = "pref_app_quirks"

        const val PREF_AUTO_CAP = "auto_cap"
        const val PREF_VIBRATE_ON = "vibrate_on"
        const val PREF_VIBRATE_IN_DND_MODE = "vibrate_in_dnd_mode"
        const val PREF_SOUND_ON = "sound_on"
        const val PREF_SUGGEST_EMOJIS = "suggest_emojis"
        const val PREF_INLINE_EMOJI_SEARCH = "inline_emoji_search"
        const val PREF_SHOW_EMOJI_DESCRIPTIONS = "show_emoji_descriptions"
        const val PREF_POPUP_ON = "popup_on"
        const val PREF_KEY_PREVIEW_WIDTH_SCALE = "key_preview_width_scale"
        const val PREF_KEY_PREVIEW_HEIGHT_SCALE = "key_preview_height_scale"
        const val PREF_KEY_PREVIEW_RADIUS = "key_preview_radius"
        const val PREF_AUTO_CORRECTION = "auto_correction"
        const val PREF_AUTO_CORRECT_AGGRESSIVENESS = "auto_correct_aggressiveness"
        const val AUTO_CORRECT_LEVEL_MODEST = 1
        const val AUTO_CORRECT_LEVEL_BALANCED = 2
        const val AUTO_CORRECT_LEVEL_AGGRESSIVE = 3
        const val AUTO_CORRECT_LEVEL_VERY_AGGRESSIVE = 4
        const val PREF_AUTO_CORRECT_TRIGGER = "auto_correction_trigger"
        const val PREF_MORE_AUTO_CORRECTION = "more_auto_correction"
        const val PREF_AUTO_CORRECT_THRESHOLD = "auto_correct_threshold"
        const val PREF_AUTOCORRECT_SHORTCUTS = "autocorrect_shortcuts"
        const val PREF_BACKSPACE_REVERTS_AUTOCORRECT = "backspace_reverts_autocorrect"
        const val PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS = "auto_correct_words_with_numbers"
        const val PREF_AUTO_CORRECT_INDICATOR_UNDERLINE = "auto_correct_indicator_underline"
        const val PREF_BACKSPACE_REPEAT_DELETES_WORDS = "backspace_repeat_deletes_words"
        const val PREF_CENTER_SUGGESTION_TEXT_TO_ENTER = "center_suggestion_text_to_enter"
        const val PREF_CENTER_TYPED_WORD = "center_typed_word"
        const val PREF_SHOW_SUGGESTIONS = "show_suggestions"
        const val PREF_ALWAYS_SHOW_SUGGESTIONS = "always_show_suggestions"
        const val PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT = "always_show_suggestions_except_web_text"
        const val PREF_KEY_USE_PERSONALIZED_DICTS = "use_personalized_dicts"
        const val PREF_LEARNED_WORDS = "pref_learned_words"
        const val PREF_KEY_USE_DOUBLE_SPACE_PERIOD = "use_double_space_period"
        const val PREF_BLOCK_POTENTIALLY_OFFENSIVE = "block_potentially_offensive"
        const val PREF_SHOW_LANGUAGE_SWITCH_KEY = "show_language_switch_key"
        const val PREF_LANGUAGE_SWITCH_KEY = "language_switch_key"
        const val PREF_DIRECT_IME_SWITCH_TARGET = "direct_ime_switch_target"
        const val PREF_APP_LANGUAGE = "pref_app_language"
        const val PREF_SHOW_EMOJI_KEY = "show_emoji_key"
        const val PREF_VARIABLE_TOOLBAR_DIRECTION = "var_toolbar_direction"
        const val PREF_SHOW_ONLY_TOOLBAR_WITH_HARDWARE_KEYBOARD = "only_toolbar_with_hw_keyboard"
        const val PREF_PHYSICAL_KEYBOARD_SUGGESTION_SHORTCUTS = "pref_physical_keyboard_suggestion_shortcuts"
        const val PREF_PHYSICAL_KEYBOARD_LAYOUT = "pref_physical_keyboard_layout"
        const val PREF_PHYSICAL_KEY_LONG_PRESS_POPUP = "pref_physical_key_long_press_popup"
        const val PREF_ADDITIONAL_SUBTYPES = "additional_subtypes"

        const val PREF_ENABLE_SPELL_CHECKER_SERVICE = "enable_spell_checker_service"
        const val PREF_ENABLE_CLIPBOARD_LISTENER = "enable_clipboard_listener"
        const val PREF_ENABLE_APP_SYNC_LISTENER = "enable_app_sync_listener"
        const val PREF_GIF_PROVIDER = "pref_gif_provider"
        const val PREF_GIF_PROVIDER_ENABLED_PREFIX = "pref_gif_provider_enabled_"
        const val PREF_GIF_AUTOPLAY = "pref_gif_autoplay"

        fun isGifProviderEnabled(prefs: SharedPreferences, providerId: String): Boolean {
            return prefs.getBoolean("${PREF_GIF_PROVIDER_ENABLED_PREFIX}$providerId", true)
        }

        fun setGifProviderEnabled(prefs: SharedPreferences, providerId: String, enabled: Boolean) {
            prefs.edit().putBoolean("${PREF_GIF_PROVIDER_ENABLED_PREFIX}$providerId", enabled).apply()
        }
        const val PREF_FOLDABLE_MODE = "pref_foldable_mode"
        const val PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED = "enable_split_keyboard_large"
        const val PREF_ENABLE_SPLIT_KEYBOARD = "split_keyboard"
        const val PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE = "split_keyboard_landscape"
        const val PREF_SPLIT_SPACER_SCALE_PREFIX = "split_spacer_scale"
        const val PREF_UNFOLDED_SPLIT_SPACER_SCALE_PREFIX = "split_spacer_scale_large"
        const val PREF_KEYBOARD_HEIGHT_SCALE_PREFIX = "keyboard_height_scale"
        const val PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE_PREFIX = "keyboard_height_scale_large"
        const val PREF_BOTTOM_PADDING_SCALE_PREFIX = "bottom_padding_scale"
        const val PREF_UNFOLDED_BOTTOM_PADDING_SCALE_PREFIX = "bottom_padding_scale_large"
        const val PREF_SIDE_PADDING_SCALE_PREFIX = "side_padding_scale"
        const val PREF_UNFOLDED_SIDE_PADDING_SCALE_PREFIX = "side_padding_scale_large"
        const val PREF_FONT_SCALE = "font_scale"
        const val PREF_SECONDARY_FONT_SCALE = "secondary_font_scale"
        const val PREF_EMOJI_FONT_SCALE = "emoji_font_scale"
        const val PREF_USE_SYSTEM_EMOJI = "use_system_emoji"
        const val PREF_EMOJI_KEY_FIT = "emoji_key_fit"
        const val PREF_EMOJI_SKIN_TONE = "emoji_skin_tone"
        const val PREF_SPACE_HORIZONTAL_SWIPE = "horizontal_space_swipe"
        const val PREF_SPACE_VERTICAL_SWIPE = "vertical_space_swipe"
        const val PREF_SPACE_VERTICAL_DOWN_SWIPE = "vertical_down_space_swipe"
        const val PREF_VERTICAL_SWIPE_THRESHOLD = "vertical_swipe_threshold"
        const val PREF_CURSOR_SWIPE_STEP = "cursor_swipe_step"
        const val PREF_FLICK_TYPING = "flick_typing"
        const val PREF_FLICK_DISTANCE = "flick_distance"
        const val PREF_FLICK_DOWN_SYMBOLS = "flick_down_symbols"
        const val PREF_DELETE_SWIPE = "delete_swipe"
        const val PREF_DELETE_SWIPE_WORD_BY_WORD = "delete_swipe_word_by_word"
        const val PREF_FULL_KEYBOARD_SWIPE = "full_keyboard_swipe"
        const val PREF_FULL_SWIPE_SWITCH_LANGUAGE = "full_swipe_switch_language"
        const val PREF_AUTO_PAIR_SYMBOLS = "pref_auto_pair_symbols"
        const val PREF_AUTOSPACE_AFTER_PUNCTUATION = "autospace_after_punctuation"
        const val PREF_AUTOSPACE_AFTER_EMOJI = "autospace_after_emoji"
        const val PREF_AUTOSPACE_AFTER_SUGGESTION = "autospace_after_suggestion"
        const val PREF_AUTOSPACE_AFTER_GESTURE_TYPING = "autospace_after_gesture_typing"
        const val PREF_AUTOSPACE_BEFORE_GESTURE_TYPING = "autospace_before_gesture_typing"
        const val PREF_SHIFT_REMOVES_AUTOSPACE = "shift_removes_autospace"
        const val PREF_PRESERVE_SPACE_BEFORE_PUNCTUATION = "preserve_space_before_punctuation"
        const val PREF_ALWAYS_INCOGNITO_MODE = "always_incognito_mode"
        const val PREF_BIGRAM_PREDICTIONS = "next_word_prediction"
        const val PREF_PRIORITIZE_PERSONAL_SUGGESTIONS = "prioritize_personal_suggestions"
        const val PREF_SUGGESTION_BALANCE = "suggestion_balance"
        const val SUGGESTION_BALANCE_DICTIONARY_FOCUSED = 1
        const val SUGGESTION_BALANCE_CONSERVATIVE = 2
        const val SUGGESTION_BALANCE_BALANCED = 3
        const val SUGGESTION_BALANCE_PERSONALIZED = 4
        const val SUGGESTION_BALANCE_HIGHLY_PERSONALIZED = 5
        const val PREF_NEXT_WORD_BOOST_LEVEL = "next_word_boost_level"
        const val PREF_NEXT_WORD_STRICT_NGRAM = "next_word_strict_ngram"
        const val PREF_IMMEDIATE_AUTO_SPACE = "immediate_auto_space"
        const val PREF_SUGGEST_PUNCTUATION = "suggest_punctuation"
        const val PREF_SUGGEST_CLIPBOARD_CONTENT = "suggest_clipboard_content"
        const val PREF_SUGGESTIONS_COUNT_IN_STRIP = "suggestions_count_in_strip"
        const val PREF_GESTURE_INPUT = "gesture_input"
        const val PREF_GESTURE_METHOD = "gesture_method"
        const val PREF_VIBRATION_DURATION_SETTINGS = "vibration_duration_settings"
        const val PREF_VIBRATION_AMPLITUDE_SETTINGS = "vibration_amplitude_settings"
        const val PREF_HAPTIC_ENGINE = "haptic_engine"
        const val HAPTIC_ENGINE_SYSTEM = "system"
        const val HAPTIC_ENGINE_PRIMITIVES = "primitives"
        const val HAPTIC_ENGINE_ONESHOT = "oneshot"
        const val PREF_KEYPRESS_SOUND_VOLUME = "keypress_sound_volume"
        const val PREF_KEYPRESS_SOUND_STYLE = "keypress_sound_style"
        const val PREF_SOUND_PITCH_SCALE = "sound_pitch_scale"
        const val PREF_SOUND_RANDOM_PITCH = "sound_random_pitch"
        const val PREF_SOUND_STEREO_PAN = "sound_stereo_pan"
        const val PREF_SOUND_DYNAMIC_VELOCITY = "sound_dynamic_velocity"
        const val PREF_SOUND_MUTE_IN_SILENT = "sound_mute_in_silent"
        const val PREF_SOUND_MUTE_IN_DND = "sound_mute_in_dnd"
        const val PREF_SOUND_PLAY_OVER_BLUETOOTH = "sound_play_over_bluetooth"
        const val PREF_SOUND_VOL_SPACE = "sound_vol_space"
        const val PREF_SOUND_VOL_DELETE = "sound_vol_delete"
        const val PREF_SOUND_VOL_ENTER = "sound_vol_enter"
        const val PREF_SOUND_VOL_MODIFIERS = "sound_vol_modifiers"
        const val PREF_KEY_LONGPRESS_TIMEOUT = "key_longpress_timeout"
        const val PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY = "enable_emoji_alt_physical_key"
        const val PREF_GESTURE_PREVIEW_TRAIL = "gesture_preview_trail"
        const val PREF_GESTURE_FLOATING_PREVIEW_TEXT = "gesture_floating_preview_text"
        const val PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC = "gesture_floating_preview_dynamic"
        const val PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM = "gesture_dynamic_preview_follow_system"
        const val PREF_GESTURE_SPACE_AWARE = "gesture_space_aware"
        const val PREF_GESTURE_FAST_TYPING_COOLDOWN = "gesture_fast_typing_cooldown"
        const val PREF_GESTURE_TRAIL_FADEOUT_DURATION = "gesture_trail_fadeout_duration"
        const val PREF_USE_APPS = "use_apps"
        const val PREFS_LONG_PRESS_SYMBOLS_FOR_NUMPAD = "long_press_symbols_for_numpad"
        const val PREF_DISABLE_MULTI_WORD_SUGGESTIONS = "disable_multi_word_suggestions"

        const val PREF_ONE_HANDED_MODE_PREFIX = "one_handed_mode_enabled"
        const val PREF_ONE_HANDED_GRAVITY_PREFIX = "one_handed_mode_gravity"
        const val PREF_ONE_HANDED_SCALE_PREFIX = "one_handed_mode_scale"

        const val PREF_SHOW_NUMBER_ROW = "show_number_row"
        const val PREF_SHOW_NUMBER_ROW_IN_SYMBOLS = "show_number_row_in_symbols"
        const val PREF_COMPACT_NUMBER_ROW_IN_SYMBOLS = "compact_number_row_in_symbols"
        const val PREF_LOCALIZED_NUMBER_ROW = "localized_number_row"
        const val PREF_LOCALIZED_NUMBERS_IN_POPUPS = "localized_numbers_in_popups"
        const val PREF_SHOW_NUMBER_ROW_HINTS = "show_number_row_hints"
        const val PREF_CUSTOM_CURRENCY_KEY = "custom_currency_key"

        const val PREF_SHOW_HINTS = "show_hints"
        const val PREF_POPUP_KEYS_ORDER = "popup_keys_order"
        const val PREF_POPUP_KEYS_LABELS_ORDER = "popup_keys_labels_order"
        const val PREF_SHOW_POPUP_HINTS = "show_popup_hints"
        const val PREF_MORE_POPUP_KEYS = "more_popup_keys"
        const val PREF_SHOW_TLD_POPUP_KEYS = "show_tld_popup_keys"
        const val PREF_POPUP_KEYS_VERTICAL_OFFSET = "popup_keys_vertical_offset" // Legacy dp key
        const val PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT = "popup_keys_vertical_offset_percent"
        const val PREF_ANIMATION_SPEED_SCALE = "pref_animation_speed_scale"

        /** legacy switch, replaced by [PREF_SPACE_LONG_PRESS] and only read when that is not set, see [readSpaceLongPress] */
        const val PREF_SPACE_TO_CHANGE_LANG = "prefs_long_press_keyboard_to_change_lang"
        const val PREF_SPACE_LONG_PRESS = "space_long_press"
        const val PREF_LANGUAGE_SWIPE_DISTANCE = "language_swipe_distance"
        const val PREF_TOUCHPAD_SENSITIVITY = "touchpad_sensitivity"
        const val PREF_TOUCHPAD_FULLSCREEN = "touchpad_fullscreen"
        const val PREF_REMEMBER_FLOATING_KEYBOARD = "remember_floating_keyboard"
        const val PREF_FLOATING_KEYBOARD_LANDSCAPE = "floating_keyboard_landscape"
        const val PREF_PERSIST_TEXT_EDIT_MODE = "persist_text_edit_mode"
        const val PREF_FORCE_AUTO_CAPS = "force_auto_caps"
        const val PREF_SHIFT_RECAPITALIZES_WORD = "shift_recapitalizes_word"
        const val PREF_AUTOMATION_BROADCASTS = "automation_broadcasts"
        const val PREF_CLIPBOARD_SKIP_SENSITIVE = "clipboard_skip_sensitive"
        const val PREF_SETUP_WIZARD_DISMISSED = "setup_wizard_dismissed"
        const val PREF_OFFLINE_TEMP = "offline_temp"
        const val PREF_OFFLINE_TOP_P = "offline_top_p"
        const val PREF_OFFLINE_TOP_K = "offline_top_k"
        const val PREF_OFFLINE_MIN_P = "offline_min_p"
        const val PREF_OFFLINE_SHOW_THINKING = "offline_show_thinking"
        const val PREF_OFFLINE_SYSTEM_PROMPT = "offline_system_prompt"
        const val PREF_OFFLINE_TRANSLATE_SYSTEM_PROMPT = "offline_translate_system_prompt"
        const val PREF_OFFLINE_TRANSLATE_TARGET_LANGUAGE = "offline_translate_target_language"
        const val PREF_TRANSLATION_SOURCE_LANGUAGE = "pref_translation_source_language"
        const val PREF_OFFLINE_MAX_TOKENS = "offline_max_tokens"
        const val PREF_OFFLINE_KEEP_MODEL_LOADED = "offline_keep_model_loaded"
        const val PREF_AI_ALLOW_INSECURE_CONNECTIONS = "ai_allow_insecure_connections"
        const val PREF_OPENAI_USE_MAX_COMPLETION_TOKENS = "openai_use_max_completion_tokens"
        const val PREF_OPENAI_OMIT_TEMPERATURE = "openai_omit_temperature"
        const val PREF_CLOUD_AI_MAX_TOKENS = "cloud_ai_max_tokens"

        const val PREF_ENABLE_CLIPBOARD_HISTORY = "enable_clipboard_history"
        const val PREF_SUGGEST_SCREENSHOTS = "suggest_screenshots"
        const val PREF_COMPRESS_SCREENSHOTS = "compress_screenshots"
        const val PREF_INLINE_MATH_CALCULATION = "pref_inline_calculator_suggestions"
        const val PREF_CLIPBOARD_HISTORY_RETENTION_TIME = "clipboard_history_retention_time"
        const val PREF_CLIPBOARD_HISTORY_MAX_ENTRIES = "clipboard_history_max_entries"
        const val PREF_CLIPBOARD_HISTORY_PINNED_FIRST = "clipboard_history_pinned_first"
        const val PREF_CLIPBOARD_FOLD_PINNED = "clipboard_fold_pinned"
        const val PREF_CLIPBOARD_FONT_SCALE = "clipboard_font_scale"
        const val PREF_CLEAR_CLIPBOARD_ICON = "clear_clipboard_icon"

        const val PREF_ADD_TO_PERSONAL_DICTIONARY = "add_to_personal_dictionary"
        const val PREF_ADD_TO_PERSONAL_DICT_THRESHOLD = "add_to_personal_dict_threshold"
        const val PREF_USER_DICT_SORT_ORDER = "user_dict_sort_order"
        const val PREF_NAVBAR_COLOR = "navbar_color"
        /** set while the navigation bar color is off only because a wallpaper was set */
        const val PREF_NAVBAR_COLOR_OFF_FOR_WALLPAPER = "navbar_color_off_for_wallpaper"
        const val PREF_NARROW_KEY_GAPS = "narrow_key_gaps"
        const val PREF_NARROW_KEY_GAPS_LEVEL = "narrow_key_gaps_level"
        const val PREF_ENABLED_SUBTYPES = "enabled_subtypes"
        const val PREF_SELECTED_SUBTYPE = "selected_subtype"
        const val PREF_URL_DETECTION = "url_detection"
        const val PREF_DONT_SHOW_MISSING_DICTIONARY_DIALOG = "dont_show_missing_dict_dialog"
        const val PREF_QUICK_PIN_TOOLBAR_KEYS = "quick_pin_toolbar_keys"
        const val PREF_TOOLBAR_LONG_PRESS_HINT = "toolbar_long_press_hint"
        const val PREF_DISABLE_NETWORK = "disable_network"
        const val PREF_PINNED_TOOLBAR_KEYS = "pinned_toolbar_keys"
        const val PREF_TOOLBAR_KEYS = "toolbar_keys"
        const val PREF_AUTO_SHOW_TOOLBAR = "auto_show_toolbar"
        const val PREF_AUTO_SHOW_TOOLBAR_ON_SELECT = "auto_show_toolbar_on_select"
        const val PREF_AUTO_HIDE_TOOLBAR = "auto_hide_toolbar"
        const val PREF_AUTO_SHOW_TOOLBAR_NO_SUGGESTIONS = "auto_show_toolbar_no_suggestions"
        const val PREF_TOOLBAR_SWIPE_DOWN_DISMISS = "toolbar_swipe_down_dismiss"
        const val PREF_TOOLBAR_SWIPE_UP_GESTURE = "toolbar_swipe_up_gesture"
        const val PREF_TOOLBAR_SWIPE_DOWN_GESTURE = "toolbar_swipe_down_gesture"
        const val PREF_AUTO_HIDE_PINNED_KEYS = "auto_hide_pinned_keys"
        const val PREF_REMEMBER_TOOLBAR_STATE = "remember_toolbar_state"
        const val PREF_FADE_UNAVAILABLE_TOOLBAR_KEYS = "fade_unavailable_toolbar_keys"
        const val PREF_TOOLBAR_EXPANDED = "toolbar_expanded"
        const val PREF_CLIPBOARD_TOOLBAR_KEYS = "clipboard_toolbar_keys"
        const val PREF_ABC_AFTER_EMOJI = "abc_after_emoji"
        const val PREF_ABC_AFTER_CLIP = "abc_after_clip"
        const val PREF_ABC_AFTER_SYMBOL_SPACE = "abc_after_symbol_space"
        const val PREF_ABC_AFTER_NUMPAD_SPACE = "abc_after_numpad_space"
        const val PREF_ABC_ON_REOPEN = "abc_on_reopen"
        const val PREF_REMOVE_REDUNDANT_POPUPS = "remove_redundant_popups"
        const val PREF_SPACE_BAR_TEXT = "space_bar_text"
        const val PREF_SPACEBAR_FONT_SCALE = "spacebar_font_scale"
        const val PREF_SPACEBAR_FONT_WEIGHT = "spacebar_font_weight"
        const val PREF_TIMESTAMP_FORMAT = "timestamp_format"
        const val PREF_CUSTOM_TEXT_STYLES = "custom_text_styles"
        const val PREF_TOOLBAR_MODE = "toolbar_mode"
        const val PREF_TOOLBAR_HIDING_GLOBAL = "toolbar_hiding_global"
        const val PREF_SPLIT_TOOLBAR = "split_toolbar"
        const val PREF_AUTO_SPAN_TOOLBAR_KEYS = "auto_span_toolbar_keys"
        const val PREF_TOOLBAR_KEYS_ALIGNMENT = "toolbar_keys_alignment"
        const val PREF_CLIPBOARD_KEYS_ALIGNMENT = "clipboard_keys_alignment"
        const val PREF_SHOW_DOWNLOAD_BUTTON_IN_TOOLBAR = "show_download_button_in_toolbar"

        const val PREF_EMOJI_MAX_SDK = "emoji_max_sdk"
        const val PREF_EMOJI_RECENT_KEYS = "emoji_recent_keys"
        const val PREF_LAST_SHOWN_EMOJI_CATEGORY_ID = "last_shown_emoji_category_id"
        const val PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID = "last_shown_emoji_category_page_id"

        const val PREF_VERSION_CODE = "version_code"
        const val PREF_LIBRARY_CHECKSUM = "lib_checksum"
        const val PREF_SAVE_SUBTYPE_PER_APP = "save_subtype_per_app"
        const val PREF_SAVED_APP_SUBTYPE_PREFIX = "saved_app_subtype_"
        const val PREF_DONT_SHOW_SPONSOR_DIALOG = "dont_show_sponsor_dialog"
        const val PREF_LAST_SPONSOR_DIALOG_SHOWN = "last_sponsor_dialog_shown"
        const val PREF_LAST_WHATS_NEW_VERSION = "last_whats_new_version"

        private val sInstance = Settings()

        private val sCachedBackgroundImages = arrayOfNulls<Drawable>(4)
        private var sCachedTypeface: Typeface? = null
        private var sCustomTypefaceLoaded = false
        private var spacebarFont: Typeface? = null
        private var spacebarFontLoaded = false
        private var sCachedEmojiTypeface: Typeface? = null
        private var sCustomEmojiTypefaceLoaded = false

        private val dontReloadOnChanged = hashSetOf(
            PREF_AUTOMATION_BROADCASTS, // read when a broadcast arrives
            PREF_SYSTEM_WALLPAPER_ID, // written while the settings are loaded
            PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID,
            PREF_LAST_SHOWN_EMOJI_CATEGORY_ID,
            PREF_EMOJI_RECENT_KEYS,
            PREF_DONT_SHOW_MISSING_DICTIONARY_DIALOG,
            PREF_SELECTED_SUBTYPE,
            PREF_USER_DICT_SORT_ORDER,
            PREF_LAST_SPONSOR_DIALOG_SHOWN,
            PREF_LAST_WHATS_NEW_VERSION,
            "last_shown_emoticon_group",
            "last_shown_unicode_symbol_group",
            "last_dismissed_clipboard_text",
            "last_dismissed_screenshot_uri",
            "deleted_screenshot_uris",
            "settings_open_count"
        )

        fun getInstance(): Settings = sInstance

        fun getValues(): SettingsValues {
            if (sInstance.mSettingsValues == null) {
                sInstance.mContext?.let { sInstance.loadSettings(it) }
            }
            return requireNotNull(sInstance.mSettingsValues) { "SettingsValues must be initialized" }
        }

        fun getAnimationScale(): Float = getValues().mAnimationSpeedScale

        fun getAnimationDuration(baseMillis: Long): Long {
            val scale = getValues().mAnimationSpeedScale
            if (scale <= 0.05f) return 0L
            return (baseMillis * scale).toLong()
        }

        fun getCurrentContext(): Context = requireNotNull(sInstance.mContext) { "Context not initialized" }

        fun init(context: Context) {
            sInstance.onCreate(context)
        }

        fun readScreenMetrics(res: Resources): Int = res.getInteger(R.integer.config_screen_metrics)

        fun readVibrationEnabled(prefs: SharedPreferences): Boolean =
            prefs.getBoolean(PREF_VIBRATE_ON, Defaults.PREF_VIBRATE_ON) && AudioAndHapticFeedbackManager.getInstance().hasVibrator()

        fun readGestureDynamicPreviewEnabled(prefs: SharedPreferences): Boolean {
            val followSystem = prefs.getBoolean(PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM, Defaults.PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM)
            val defValue = Defaults.PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM
            val curValue = prefs.getBoolean(PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC, defValue)
            return if (followSystem) defValue else curValue
        }

        fun readGestureDynamicPreviewDefault(context: Context): Boolean {
            return getTransitionAnimationScale(context) != 0.0f
        }

        fun readDefaultGestureFastTypingCooldown(res: Resources): Int =
            res.getInteger(R.integer.config_gesture_static_time_threshold_after_fast_typing)

        fun readToolbarMode(prefs: SharedPreferences): ToolbarMode {
            val raw = prefs.getString(PREF_TOOLBAR_MODE, Defaults.PREF_TOOLBAR_MODE) ?: Defaults.PREF_TOOLBAR_MODE
            return runCatching { ToolbarMode.valueOf(raw) }.getOrDefault(ToolbarMode.valueOf(Defaults.PREF_TOOLBAR_MODE))
        }

        fun readHorizontalSpaceSwipe(prefs: SharedPreferences): Int {
            return when (prefs.getString(PREF_SPACE_HORIZONTAL_SWIPE, Defaults.PREF_SPACE_HORIZONTAL_SWIPE)) {
                "move_cursor" -> KeyboardActionListener.SWIPE_MOVE_CURSOR
                "switch_language" -> KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                "toggle_numpad" -> KeyboardActionListener.SWIPE_TOGGLE_NUMPAD
                else -> KeyboardActionListener.SWIPE_NO_ACTION
            }
        }

        fun readVerticalSpaceSwipe(prefs: SharedPreferences): Int {
            return when (prefs.getString(PREF_SPACE_VERTICAL_SWIPE, Defaults.PREF_SPACE_VERTICAL_SWIPE)) {
                "select_text" -> KeyboardActionListener.SWIPE_SELECT_TEXT
                "move_cursor" -> KeyboardActionListener.SWIPE_MOVE_CURSOR
                "switch_language" -> KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                "toggle_numpad" -> KeyboardActionListener.SWIPE_TOGGLE_NUMPAD
                "hide_keyboard" -> KeyboardActionListener.SWIPE_HIDE_KEYBOARD
                "touchpad_mode" -> KeyboardActionListener.SWIPE_TOUCHPAD_MODE
                else -> KeyboardActionListener.SWIPE_NO_ACTION
            }
        }

        /** what a long press on the space bar does: "input_method_picker", "switch_language" or "none" */
        fun readSpaceLongPress(prefs: SharedPreferences): String =
            prefs.getString(PREF_SPACE_LONG_PRESS, null)
                ?: if (prefs.getBoolean(PREF_SPACE_TO_CHANGE_LANG, Defaults.PREF_SPACE_TO_CHANGE_LANG)) Defaults.PREF_SPACE_LONG_PRESS
                else "none"

        fun readVerticalDownSpaceSwipe(prefs: SharedPreferences): Int {
            return when (prefs.getString(PREF_SPACE_VERTICAL_DOWN_SWIPE, Defaults.PREF_SPACE_VERTICAL_DOWN_SWIPE)) {
                "move_cursor" -> KeyboardActionListener.SWIPE_MOVE_CURSOR
                "switch_language" -> KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                "toggle_numpad" -> KeyboardActionListener.SWIPE_TOGGLE_NUMPAD
                "hide_keyboard" -> KeyboardActionListener.SWIPE_HIDE_KEYBOARD
                "touchpad_mode" -> KeyboardActionListener.SWIPE_TOUCHPAD_MODE
                else -> KeyboardActionListener.SWIPE_NO_ACTION
            }
        }

        fun readFullKeyboardSwipe(prefs: SharedPreferences): Int {
            if (!prefs.contains(PREF_FULL_KEYBOARD_SWIPE) && prefs.contains(PREF_FULL_SWIPE_SWITCH_LANGUAGE)) {
                if (prefs.getBoolean(PREF_FULL_SWIPE_SWITCH_LANGUAGE, false)) {
                    return KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                }
            }
            return when (prefs.getString(PREF_FULL_KEYBOARD_SWIPE, Defaults.PREF_FULL_KEYBOARD_SWIPE)) {
                "move_cursor" -> KeyboardActionListener.SWIPE_MOVE_CURSOR
                "switch_language" -> KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                "toggle_numpad" -> KeyboardActionListener.SWIPE_TOGGLE_NUMPAD
                "hide_keyboard" -> KeyboardActionListener.SWIPE_HIDE_KEYBOARD
                "delete_word" -> KeyboardActionListener.SWIPE_DELETE_WORD
                "delete_space" -> KeyboardActionListener.SWIPE_DELETE_SPACE
                else -> KeyboardActionListener.SWIPE_NO_ACTION
            }
        }

        fun readToolbarSwipeUp(prefs: SharedPreferences): Int {
            return when (prefs.getString(PREF_TOOLBAR_SWIPE_UP_GESTURE, Defaults.PREF_TOOLBAR_SWIPE_UP_GESTURE)) {
                "move_cursor" -> KeyboardActionListener.SWIPE_MOVE_CURSOR
                "switch_language" -> KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                "toggle_numpad" -> KeyboardActionListener.SWIPE_TOGGLE_NUMPAD
                "hide_keyboard" -> KeyboardActionListener.SWIPE_HIDE_KEYBOARD
                "touchpad_mode" -> KeyboardActionListener.SWIPE_TOUCHPAD_MODE
                "more_suggestions" -> KeyboardActionListener.SWIPE_MORE_SUGGESTIONS
                else -> KeyboardActionListener.SWIPE_NO_ACTION
            }
        }

        fun readToolbarSwipeDown(prefs: SharedPreferences): Int {
            if (!prefs.contains(PREF_TOOLBAR_SWIPE_DOWN_GESTURE) && prefs.contains(PREF_TOOLBAR_SWIPE_DOWN_DISMISS)) {
                if (prefs.getBoolean(PREF_TOOLBAR_SWIPE_DOWN_DISMISS, Defaults.PREF_TOOLBAR_SWIPE_DOWN_DISMISS)) {
                    return KeyboardActionListener.SWIPE_HIDE_KEYBOARD
                }
            }
            return when (prefs.getString(PREF_TOOLBAR_SWIPE_DOWN_GESTURE, Defaults.PREF_TOOLBAR_SWIPE_DOWN_GESTURE)) {
                "move_cursor" -> KeyboardActionListener.SWIPE_MOVE_CURSOR
                "switch_language" -> KeyboardActionListener.SWIPE_SWITCH_LANGUAGE
                "toggle_numpad" -> KeyboardActionListener.SWIPE_TOGGLE_NUMPAD
                "hide_keyboard" -> KeyboardActionListener.SWIPE_HIDE_KEYBOARD
                "touchpad_mode" -> KeyboardActionListener.SWIPE_TOUCHPAD_MODE
                "more_suggestions" -> KeyboardActionListener.SWIPE_MORE_SUGGESTIONS
                else -> KeyboardActionListener.SWIPE_NO_ACTION
            }
        }

        fun readFullscreenModeAllowed(res: Resources): Boolean = res.getBoolean(R.bool.config_fullscreen_mode_allowed)

        fun readOneHandedModeEnabled(prefs: SharedPreferences, landscape: Boolean, split: Boolean): Boolean {
            val index = findIndexOfDefaultSetting(landscape, split)
            val key = createPrefKeyForBooleanSettings(PREF_ONE_HANDED_MODE_PREFIX, index, 2)
            return prefs.getBoolean(key, Defaults.PREF_ONE_HANDED_MODE)
        }

        fun readOneHandedModeScale(prefs: SharedPreferences, landscape: Boolean, split: Boolean): Float {
            val index = findIndexOfDefaultSetting(landscape, split)
            val key = createPrefKeyForBooleanSettings(PREF_ONE_HANDED_SCALE_PREFIX, index, 2)
            return prefs.getFloat(key, Defaults.PREF_ONE_HANDED_SCALE)
        }

        fun readOneHandedModeGravity(prefs: SharedPreferences, landscape: Boolean, split: Boolean): Int {
            val index = findIndexOfDefaultSetting(landscape, split)
            val key = createPrefKeyForBooleanSettings(PREF_ONE_HANDED_GRAVITY_PREFIX, index, 2)
            return prefs.getInt(key, Defaults.PREF_ONE_HANDED_GRAVITY)
        }

        fun readSplitKeyboardEnabled(prefs: SharedPreferences, isLandscape: Boolean): Boolean {
            return readSplitKeyboardEnabled(prefs, isLandscape, helium314.keyboard.latin.utils.ScreenProfile.COMPACT)
        }

        fun readSplitKeyboardEnabled(prefs: SharedPreferences, isLandscape: Boolean, profile: helium314.keyboard.latin.utils.ScreenProfile): Boolean {
            val basePref = if (isLandscape) PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE else PREF_ENABLE_SPLIT_KEYBOARD
            val defaultValue = if (isLandscape) Defaults.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE else Defaults.PREF_ENABLE_SPLIT_KEYBOARD
            if (profile.isLarge()) {
                val profileKey = getProfileAwarePrefKey(basePref, profile)
                if (prefs.contains(profileKey)) {
                    return prefs.getBoolean(profileKey, Defaults.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED)
                }
                if (prefs.contains(PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED)) {
                    return prefs.getBoolean(PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED, Defaults.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED)
                }
                val portraitPref = getProfileAwarePrefKey(PREF_ENABLE_SPLIT_KEYBOARD, profile)
                if (prefs.contains(portraitPref)) {
                    return prefs.getBoolean(portraitPref, Defaults.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED)
                }
                return Defaults.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED
            }
            return getProfileAwareBoolean(prefs, basePref, profile, defaultValue)
        }

        /** Used by the toolbar key and the settings switches, so they can't override each other. */
        fun saveSplitKeyboardEnabled(prefs: SharedPreferences, enabled: Boolean, isLandscape: Boolean,
                profile: helium314.keyboard.latin.utils.ScreenProfile) {
            val basePref = if (isLandscape) PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE else PREF_ENABLE_SPLIT_KEYBOARD
            val editor = prefs.edit().putBoolean(getProfileAwarePrefKey(basePref, profile), enabled)
            if (!profile.isLarge()) {
                editor.putBoolean(basePref, enabled)
            } else if (!isLandscape) {
                // no base key here: the folded screen of a foldable falls back to it
                editor.putBoolean(PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED, enabled)
            }
            editor.apply()
        }

        /** Saves the portrait split switch for large screens, without changing the landscape state. */
        fun pinLargeLandscapeSplit(prefs: SharedPreferences) {
            val large = helium314.keyboard.latin.utils.ScreenProfile.LARGE
            val landscapeKey = getProfileAwarePrefKey(PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, large)
            if (!prefs.contains(landscapeKey))
                prefs.edit().putBoolean(landscapeKey, readSplitKeyboardEnabled(prefs, true, large)).apply()
        }

        /** What tablets use while they have no own split distance: older versions saved it in the regular keys. */
        fun readRegularSplitSpacerScales(prefs: SharedPreferences): Array<Float> =
            Array(Defaults.PREF_SPLIT_SPACER_SCALE.size) {
                prefs.getFloat(createPrefKeyForBooleanSettings(PREF_SPLIT_SPACER_SCALE_PREFIX, it, 1),
                    Defaults.PREF_SPLIT_SPACER_SCALE[it])
            }

        fun readSplitSpacerScale(prefs: SharedPreferences, landscape: Boolean): Float {
            return readSplitSpacerScale(prefs, landscape, helium314.keyboard.latin.utils.ScreenProfile.COMPACT)
        }

        fun readSplitSpacerScale(prefs: SharedPreferences, landscape: Boolean, profile: helium314.keyboard.latin.utils.ScreenProfile): Float {
            val index = findIndexOfDefaultSetting(landscape)
            val defaults = Defaults.PREF_SPLIT_SPACER_SCALE
            val defaultValue = defaults[index]
            val basePref = createPrefKeyForBooleanSettings(PREF_SPLIT_SPACER_SCALE_PREFIX, index, 1)
            return getProfileAwareFloat(prefs, basePref, profile, defaultValue)
        }

        fun readBottomPaddingScale(prefs: SharedPreferences, landscape: Boolean): Float {
            return readBottomPaddingScale(prefs, landscape, helium314.keyboard.latin.utils.ScreenProfile.COMPACT)
        }

        fun readBottomPaddingScale(prefs: SharedPreferences, landscape: Boolean, profile: helium314.keyboard.latin.utils.ScreenProfile): Float {
            val index = findIndexOfDefaultSetting(landscape)
            val defaults = if (profile.isLarge()) Defaults.PREF_UNFOLDED_BOTTOM_PADDING_SCALE else Defaults.PREF_BOTTOM_PADDING_SCALE
            val defaultValue = defaults[index]
            val basePref = createPrefKeyForBooleanSettings(PREF_BOTTOM_PADDING_SCALE_PREFIX, index, 1)
            return getProfileAwareFloat(prefs, basePref, profile, defaultValue)
        }

        fun readSidePaddingScale(prefs: SharedPreferences, landscape: Boolean, split: Boolean): Float {
            return readSidePaddingScale(prefs, landscape, split, helium314.keyboard.latin.utils.ScreenProfile.COMPACT)
        }

        fun readSidePaddingScale(prefs: SharedPreferences, landscape: Boolean, split: Boolean, profile: helium314.keyboard.latin.utils.ScreenProfile): Float {
            val index = findIndexOfDefaultSetting(landscape, split)
            val defaults = if (profile.isLarge()) Defaults.PREF_UNFOLDED_SIDE_PADDING_SCALE else Defaults.PREF_SIDE_PADDING_SCALE
            val defaultValue = defaults[index]
            if (profile.isLarge()) {
                val largeKey = createPrefKeyForBooleanSettings(PREF_UNFOLDED_SIDE_PADDING_SCALE_PREFIX, index, 2)
                if (prefs.contains(largeKey)) {
                    return prefs.getFloat(largeKey, defaultValue)
                }
            }
            val normalKey = createPrefKeyForBooleanSettings(PREF_SIDE_PADDING_SCALE_PREFIX, index, 2)
            return prefs.getFloat(normalKey, defaultValue)
        }

        fun readHeightScale(prefs: SharedPreferences, landscape: Boolean): Float {
            return readHeightScale(prefs, landscape, helium314.keyboard.latin.utils.ScreenProfile.COMPACT)
        }

        fun readHeightScale(prefs: SharedPreferences, landscape: Boolean, profile: helium314.keyboard.latin.utils.ScreenProfile): Float {
            val index = findIndexOfDefaultSetting(landscape)
            val defaults = if (profile.isLarge()) Defaults.PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE else Defaults.PREF_KEYBOARD_HEIGHT_SCALE
            val defaultValue = defaults[index]
            val basePref = createPrefKeyForBooleanSettings(PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, index, 1)
            return getProfileAwareFloat(prefs, basePref, profile, defaultValue)
        }

        fun readHasHardwareKeyboard(conf: Configuration): Boolean {
            return conf.keyboard != Configuration.KEYBOARD_NOKEYS && conf.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
        }

        fun readUserBackgroundImage(context: Context, night: Boolean): Drawable? {
            val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val index = (if (night) 1 else 0) + (if (landscape) 2 else 0)
            val prefs = context.prefs()
            var image = getCustomBackgroundFile(context, night, landscape)
            if (!image.isFile && landscape) {
                image = getCustomBackgroundFile(context, night, false)
            }
            if (!image.isFile && prefs.getBoolean(PREF_USE_SYSTEM_WALLPAPER, Defaults.PREF_USE_SYSTEM_WALLPAPER)) {
                val sysImage = getSystemWallpaperFile(context)
                updateSystemWallpaperFile(context, prefs, sysImage)
                if (sysImage.isFile) {
                    image = sysImage
                }
            }
            if (!image.isFile) return null
            if (sCachedBackgroundImages[index] != null) return sCachedBackgroundImages[index]

            val blurAmount = prefs.getInt(PREF_BACKGROUND_BLUR_AMOUNT, Defaults.PREF_BACKGROUND_BLUR_AMOUNT)
            return try {
                if (blurAmount <= 0) {
                    val bm = BitmapUtils.decodeSampledBitmap(image, 2048, true) ?: return null
                    sCachedBackgroundImages[index] = CenterCropDrawable(bm)
                } else {
                    val blurFile = getCustomBackgroundBlurFile(context, night, landscape, blurAmount)
                    val blurredBm = if (blurFile.isFile) {
                        BitmapUtils.decodeSampledBitmap(blurFile, 1024, true)
                    } else {
                        val rawBm = BitmapUtils.decodeSampledBitmap(image, 1024, true)
                        if (rawBm != null) {
                            val gen = FastBlurEngine.generateBlurredThumbnail(rawBm, radius = blurAmount)
                            try {
                                blurFile.outputStream().use { out ->
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        gen.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)
                                    } else {
                                        @Suppress("DEPRECATION")
                                        gen.compress(Bitmap.CompressFormat.WEBP, 85, out)
                                    }
                                }
                            } catch (e: Exception) {
                                Log.w("Settings", "Failed to cache blurred wallpaper: ${e.message}")
                            }
                            if (rawBm != gen) rawBm.recycle()
                            gen
                        } else null
                    } ?: return null
                    val scrimColor = if (night) 0x66000000.toInt() else 0x40FFFFFF.toInt()
                    sCachedBackgroundImages[index] = CenterCropDrawable(blurredBm, scrimColor)
                }
                sCachedBackgroundImages[index]
            } catch (e: Throwable) {
                null
            }
        }

        /** Fetches the system wallpaper if there is no copy in [file] yet, or if it was changed since. */
        private fun updateSystemWallpaperFile(context: Context, prefs: SharedPreferences, file: File) {
            val id = WallpaperFetcher.getSystemWallpaperId(context)
            if (file.isFile && (id == null || id == prefs.getInt(PREF_SYSTEM_WALLPAPER_ID, -1))) return
            val wp = WallpaperFetcher.getSystemWallpaper(context) ?: return
            try {
                file.outputStream().use { out ->
                    wp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } catch (e: Exception) {
                Log.w("Settings", "Failed to cache system wallpaper: ${e.message}")
                return
            }
            if (id != null) prefs.edit { putInt(PREF_SYSTEM_WALLPAPER_ID, id) }
            clearCachedBackgroundImages(context)
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }

        fun getCustomBackgroundFile(context: Context, night: Boolean, landscape: Boolean): File {
            return File(
                DeviceProtectedUtils.getFilesDir(context),
                "custom_background_image" + (if (landscape) "_landscape" else "") + (if (night) "_night" else "")
            )
        }

        fun getCustomBackgroundBlurFile(context: Context, night: Boolean, landscape: Boolean, blurAmount: Int): File {
            return File(
                DeviceProtectedUtils.getFilesDir(context),
                "custom_background_blur" + (if (landscape) "_landscape" else "") + (if (night) "_night" else "") + "_$blurAmount.webp"
            )
        }

        fun getSystemWallpaperFile(context: Context) = File(DeviceProtectedUtils.getFilesDir(context), "system_wallpaper.png")

        fun hasCustomBackgroundImage(context: Context): Boolean {
            val dir = DeviceProtectedUtils.getFilesDir(context)
            return File(dir, "custom_background_image").isFile ||
                    File(dir, "custom_background_image_night").isFile ||
                    File(dir, "custom_background_image_landscape").isFile ||
                    File(dir, "custom_background_image_landscape_night").isFile
        }

        /**
         * From Android 15 the keyboard extends behind the navigation bar, and coloring the bar covers the wallpaper.
         * So setting a wallpaper switches the color off, the user can switch it on again. Removing the last
         * wallpaper restores it, unless the user changed the setting in the meantime.
         */
        fun adjustNavBarColorForWallpaper(context: Context, wallpaperWasSet: Boolean) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
            val prefs = context.prefs()
            if (wallpaperWasSet) {
                if (prefs.getBoolean(PREF_NAVBAR_COLOR, Defaults.PREF_NAVBAR_COLOR))
                    prefs.edit {
                        putBoolean(PREF_NAVBAR_COLOR, false)
                        putBoolean(PREF_NAVBAR_COLOR_OFF_FOR_WALLPAPER, true)
                    }
            } else if (prefs.getBoolean(PREF_NAVBAR_COLOR_OFF_FOR_WALLPAPER, false) && !hasCustomBackgroundImage(context)
                && !prefs.getBoolean(PREF_USE_SYSTEM_WALLPAPER, Defaults.PREF_USE_SYSTEM_WALLPAPER)) {
                prefs.edit {
                    putBoolean(PREF_NAVBAR_COLOR, true)
                    remove(PREF_NAVBAR_COLOR_OFF_FOR_WALLPAPER)
                }
            }
        }

        fun clearCachedBackgroundImages(context: Context? = null) {
            sCachedBackgroundImages.fill(null)
            val ctx = context ?: sInstance.mContext
            if (ctx != null) {
                try {
                    val dir = DeviceProtectedUtils.getFilesDir(ctx)
                    dir.listFiles { _, name -> name.startsWith("custom_background_blur") }?.forEach { it.delete() }
                } catch (e: Exception) {
                    Log.w("Settings", "Failed to clear blur cache: ${e.message}")
                }
            }
        }

        fun getDayNightContext(context: Context, wantNight: Boolean): Context {
            val isNight = ResourceUtils.isNight(context.resources)
            if (isNight == wantNight) return context
            val config = Configuration(context.resources.configuration)
            val night = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val uiModeWithNightBitsZero = config.uiMode - night
            config.uiMode = uiModeWithNightBitsZero + if (wantNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val wrapper = ContextThemeWrapper(context, R.style.platformActivityTheme)
            wrapper.applyOverrideConfiguration(config)
            return wrapper
        }

        fun getCustomFontFile(context: Context): File = File(DeviceProtectedUtils.getFilesDir(context), "custom_font")

        fun getSpacebarFontFile(context: Context) = File(DeviceProtectedUtils.getFilesDir(context), "custom_spacebar_font")

        internal fun spacebarTypeface(context: Context): Typeface? {
            if (!spacebarFontLoaded) {
                val file = getSpacebarFontFile(context)
                if (file.isFile) spacebarFont = runCatching { Typeface.createFromFile(file) }.getOrNull()
                spacebarFontLoaded = true
            }
            return spacebarFont
        }

        fun getCustomEmojiFontFile(context: Context): File = File(DeviceProtectedUtils.getFilesDir(context), "custom_emoji_font")

        fun readDefaultLayoutName(type: LayoutType, prefs: SharedPreferences): String =
            prefs.getString(PREF_LAYOUT_PREFIX + type.name, type.default) ?: type.default

        fun writeDefaultLayoutName(name: String?, type: LayoutType, prefs: SharedPreferences) {
            if (name == null)
                prefs.edit().remove(PREF_LAYOUT_PREFIX + type.name).apply()
            else
                prefs.edit().putString(PREF_LAYOUT_PREFIX + type.name, name).apply()
        }

        fun clearCachedTypeface() {
            sCachedTypeface = null
            sCustomTypefaceLoaded = false
            spacebarFont = null
            spacebarFontLoaded = false
            sCachedEmojiTypeface = null
            sCustomEmojiTypefaceLoaded = false
        }

        @JvmStatic
        fun readAutoCorrectAggressiveness(prefs: SharedPreferences): Int {
            if (prefs.contains(PREF_AUTO_CORRECT_AGGRESSIVENESS)) {
                return prefs.getInt(PREF_AUTO_CORRECT_AGGRESSIVENESS, Defaults.PREF_AUTO_CORRECT_AGGRESSIVENESS)
            }
            val threshold = prefs.getFloat(PREF_AUTO_CORRECT_THRESHOLD, Defaults.PREF_AUTO_CORRECT_THRESHOLD)
            val more = prefs.getBoolean(PREF_MORE_AUTO_CORRECTION, Defaults.PREF_MORE_AUTO_CORRECTION)
            return when {
                threshold < 0f -> AUTO_CORRECT_LEVEL_VERY_AGGRESSIVE
                threshold >= 0.18f -> AUTO_CORRECT_LEVEL_MODEST
                more -> AUTO_CORRECT_LEVEL_AGGRESSIVE
                else -> AUTO_CORRECT_LEVEL_BALANCED
            }
        }

        @JvmStatic
        fun applyAutoCorrectAggressivenessPreset(prefs: SharedPreferences, level: Int) {
            val (threshold, moreAutocorrect) = when (level) {
                AUTO_CORRECT_LEVEL_MODEST -> Pair(0.185f, false)
                AUTO_CORRECT_LEVEL_AGGRESSIVE -> Pair(0.067f, true)
                AUTO_CORRECT_LEVEL_VERY_AGGRESSIVE -> Pair(-1f, true)
                else -> Pair(0.067f, false) // AUTO_CORRECT_LEVEL_BALANCED
            }
            prefs.edit()
                .putInt(PREF_AUTO_CORRECT_AGGRESSIVENESS, level)
                .putFloat(PREF_AUTO_CORRECT_THRESHOLD, threshold)
                .putBoolean(PREF_MORE_AUTO_CORRECTION, moreAutocorrect)
                .apply()
        }

        @JvmStatic
        fun applySuggestionBalancePreset(prefs: SharedPreferences, level: Int) {
            val (prioritizePersonal, strictNgram) = when (level) {
                SUGGESTION_BALANCE_DICTIONARY_FOCUSED -> Pair(false, true)
                SUGGESTION_BALANCE_CONSERVATIVE -> Pair(false, true)
                SUGGESTION_BALANCE_PERSONALIZED -> Pair(true, false)
                SUGGESTION_BALANCE_HIGHLY_PERSONALIZED -> Pair(true, false)
                else -> Pair(false, false) // SUGGESTION_BALANCE_BALANCED
            }
            prefs.edit()
                .putInt(PREF_SUGGESTION_BALANCE, level)
                .putBoolean(PREF_PRIORITIZE_PERSONAL_SUGGESTIONS, prioritizePersonal)
                .putBoolean(PREF_NEXT_WORD_STRICT_NGRAM, strictNgram)
                .apply()
        }
    }
}

fun customIconNames(prefs: SharedPreferences) = runCatching {
    val raw = prefs.getString(Settings.PREF_CUSTOM_ICON_NAMES, Defaults.PREF_CUSTOM_ICON_NAMES) ?: Defaults.PREF_CUSTOM_ICON_NAMES
    Json.decodeFromString<Map<String, String>>(raw)
}.getOrElse { emptyMap() }

@SuppressLint("DiscouragedApi")
fun customIconIds(context: Context, prefs: SharedPreferences) = customIconNames(prefs)
    .mapNotNull { entry ->
        val id = runCatching { context.resources.getIdentifier(entry.value, "drawable", context.packageName) }.getOrNull()
        if (id != null && id != 0) entry.key to id else null
    }

/** Derive an index from a number of boolean [settingValues], used to access the matching default value in a defaults array */
fun findIndexOfDefaultSetting(vararg settingValues: Boolean): Int {
    var i = -1
    return settingValues.sumOf { i++; if (it) 1.shl(i) else 0 }
}

/** Create pref key that is derived from a [number] of boolean conditions. The [index] is as created by [findIndexOfDefaultSetting]. */
fun createPrefKeyForBooleanSettings(prefix: String, index: Int, number: Int): String =
    "${prefix}_${Array(number) { index.shr(it) % 2 == 1 }.joinToString("_")}"

fun getTransitionAnimationScale(context: Context) =
    Global.getFloat(context.contentResolver, Global.TRANSITION_ANIMATION_SCALE, 1f)

fun getProfileAwarePrefKey(key: String, profile: helium314.keyboard.latin.utils.ScreenProfile): String =
    "${key}_${profile.name.lowercase()}"

fun getProfileAwareBoolean(prefs: SharedPreferences, key: String, profile: helium314.keyboard.latin.utils.ScreenProfile, defaultValue: Boolean): Boolean {
    val profileKey = getProfileAwarePrefKey(key, profile)
    if (prefs.contains(profileKey)) return prefs.getBoolean(profileKey, defaultValue)
    if (profile.isLarge()) {
        val profileKeyVariant = if (key.contains("_")) {
            val prefix = key.substringBeforeLast("_")
            val suffix = key.substringAfterLast("_")
            "${prefix}_${profile.name.lowercase()}_$suffix"
        } else null
        if (profileKeyVariant != null && prefs.contains(profileKeyVariant)) return prefs.getBoolean(profileKeyVariant, defaultValue)
    }
    if (prefs.contains(key)) return prefs.getBoolean(key, defaultValue)
    return defaultValue
}

fun getProfileAwareFloat(prefs: SharedPreferences, key: String, profile: helium314.keyboard.latin.utils.ScreenProfile, defaultValue: Float): Float {
    val profileKey = getProfileAwarePrefKey(key, profile)
    if (prefs.contains(profileKey)) return prefs.getFloat(profileKey, defaultValue)
    if (profile.isLarge()) {
        val profileKeyVariant = if (key.contains("_")) {
            val prefix = key.substringBeforeLast("_")
            val suffix = key.substringAfterLast("_")
            "${prefix}_${profile.name.lowercase()}_$suffix"
        } else null
        if (profileKeyVariant != null && prefs.contains(profileKeyVariant)) return prefs.getFloat(profileKeyVariant, defaultValue)
        val profilePrefix = "${key}_large"
        if (prefs.contains(profilePrefix)) return prefs.getFloat(profilePrefix, defaultValue)
    }
    if (prefs.contains(key)) return prefs.getFloat(key, defaultValue)
    return defaultValue
}
