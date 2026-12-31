// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.CategorizedSettingsScreen
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.previewDark
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.preferences.ListPreference
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.isMainDictionaryMissing
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.preferences.LoadGestureLibPreference

@Composable
fun GestureTypingScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val activity = ctx.getActivity() as? SettingsActivity
    val prefChanged = (activity?.prefChanged ?: MutableStateFlow(0)).collectAsState()

    val hasGestureLib = JniUtils.sHaveNativeGestureLib || SwipeDecoder.isInstalled(ctx)
    val swipeTyping = swipeTyping(prefs)
    val gestureEnabled = swipeTyping == Settings.PREF_GESTURE_INPUT
    val gestureFloatingPreviewEnabled = prefs.getBoolean(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT, Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
    val previewTrailEnabled = prefs.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, Defaults.PREF_GESTURE_PREVIEW_TRAIL)
    val enabledSubtypes = SubtypeSettings.getEnabledSubtypes(true)
    val missingDict = enabledSubtypes.any { isMainDictionaryMissing(ctx, it.locale()) }


    val items = remember(
        hasGestureLib, swipeTyping, gestureFloatingPreviewEnabled, previewTrailEnabled,
        prefChanged.value
    ) {
        buildList {
            add(R.string.settings_category_configuration)
            add(Settings.PREF_GESTURE_INPUT)
            if (swipeTyping == Settings.PREF_FLICK_TYPING) {
                add(Settings.PREF_FLICK_DISTANCE)
                add(Settings.PREF_FLICK_DOWN_SYMBOLS)
            }
            if (gestureEnabled && (helium314.keyboard.latin.BuildConfig.BUILD_TYPE != "nouserlib" || SwipeDecoder.available)) {
                add(SettingsWithoutKey.LOAD_GESTURE_LIB)
            }

            if (hasGestureLib && gestureEnabled) {
                add(R.string.settings_category_visuals)
                add(Settings.PREF_GESTURE_PREVIEW_TRAIL)
                add(Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
                if (gestureFloatingPreviewEnabled) {
                    add(Settings.PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC)
                }
                if ((previewTrailEnabled || gestureFloatingPreviewEnabled)) {
                    add(Settings.PREF_GESTURE_TRAIL_FADEOUT_DURATION)
                }
                add(Settings.PREF_GESTURE_SPACE_AWARE)
                add(Settings.PREF_GESTURE_FAST_TYPING_COOLDOWN)
                add(Settings.PREF_AUTOSPACE_BEFORE_GESTURE_TYPING)
                add(Settings.PREF_AUTOSPACE_AFTER_GESTURE_TYPING)
            }

            add(R.string.settings_category_gestures_advanced)
            add(Settings.PREF_SPACE_HORIZONTAL_SWIPE)
            add(Settings.PREF_DELETE_SWIPE)
            add(Settings.PREF_DELETE_SWIPE_WORD_BY_WORD)
            add(Settings.PREF_FULL_KEYBOARD_SWIPE)
            add(Settings.PREF_TOUCHPAD_FULLSCREEN)
            add(R.string.fine_tune_swipes_title)
            if (Settings.readFullKeyboardSwipe(prefs) != KeyboardActionListener.SWIPE_NO_ACTION
                || Settings.readHorizontalSpaceSwipe(prefs) == KeyboardActionListener.SWIPE_SWITCH_LANGUAGE) {
                add(Settings.PREF_LANGUAGE_SWIPE_DISTANCE)
            }
            add(Settings.PREF_CURSOR_SWIPE_STEP)
            add(Settings.PREF_VERTICAL_SWIPE_THRESHOLD)
            add(Settings.PREF_SPACE_VERTICAL_SWIPE)
            add(Settings.PREF_SPACE_VERTICAL_DOWN_SWIPE)
            add(Settings.PREF_TOOLBAR_SWIPE_UP_GESTURE)
            add(Settings.PREF_TOOLBAR_SWIPE_DOWN_GESTURE)
            add(Settings.PREF_TOUCHPAD_SENSITIVITY)
        }
    }
    CategorizedSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_gestures_swipes),
        settings = items,
        headerContent = if (hasGestureLib && gestureEnabled && missingDict) {
            {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_dictionary_download),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.glide_typing_no_dict_warning_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.glide_typing_no_dict_warning_summary),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { SettingsDestination.navigateTo(SettingsDestination.Dictionaries) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        ) {
                            Text(stringResource(R.string.download_dictionaries_button))
                        }
                    }
                }
            }
        } else null
    )
}

fun createGestureTypingSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_FLICK_DISTANCE, R.string.flick_distance, R.string.flick_distance_summary) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_FLICK_DISTANCE,
            range = 20f..80f,
            stepSize = 5,
            description = { value ->
                if (value.toInt() == Defaults.PREF_FLICK_DISTANCE) "${value.toInt()}% (${stringResource(R.string.button_default)})"
                else "${value.toInt()}%"
            }
        )
    },
    Setting(context, Settings.PREF_FLICK_DOWN_SYMBOLS, R.string.flick_down_symbols, R.string.flick_down_symbols_summary) {
        SwitchPreference(it, Defaults.PREF_FLICK_DOWN_SYMBOLS)
    },
    Setting(context, Settings.PREF_GESTURE_INPUT, R.string.swipe_on_letters) {
        val ctx = LocalContext.current
        val prefChanged = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        val items = listOf(
            stringResource(R.string.fine_tune_gesture_title) to Settings.PREF_GESTURE_INPUT,
            stringResource(R.string.flick_typing) to Settings.PREF_FLICK_TYPING,
            stringResource(R.string.action_none) to "",
        )
        val current = remember(prefChanged?.value) { swipeTyping(ctx.prefs()) }
        ListPreference(it, items, current, persist = false) { selected ->
            ctx.prefs().edit {
                putBoolean(Settings.PREF_GESTURE_INPUT, selected == Settings.PREF_GESTURE_INPUT)
                putBoolean(Settings.PREF_FLICK_TYPING, selected == Settings.PREF_FLICK_TYPING)
                if (selected.isNotEmpty()) {
                    putString(Settings.PREF_FULL_KEYBOARD_SWIPE, "none")
                    putBoolean(Settings.PREF_FULL_SWIPE_SWITCH_LANGUAGE, false)
                }
            }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_GESTURE_PREVIEW_TRAIL, R.string.gesture_preview_trail) {
        SwitchPreference(it, Defaults.PREF_GESTURE_PREVIEW_TRAIL)
    },
    Setting(context, Settings.PREF_GESTURE_FLOATING_PREVIEW_TEXT,
        R.string.gesture_floating_preview_static, R.string.gesture_floating_preview_static_summary)
    {
        SwitchPreference(it, Defaults.PREF_GESTURE_FLOATING_PREVIEW_TEXT)
    },
    Setting(context, Settings.PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC,
        R.string.gesture_floating_preview_text, R.string.gesture_floating_preview_dynamic_summary)
    { def ->
        val ctx = LocalContext.current
        // default value is based on system reduced motion
        val default = Settings.readGestureDynamicPreviewDefault(ctx)
        SwitchPreference(def, default) {
            // is this complexity and 2 pref keys for one setting really needed?
            val followingSystem = it == default
            // allow the default to be overridden
            ctx.prefs().edit { putBoolean(Settings.PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM, followingSystem) }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_GESTURE_SPACE_AWARE, R.string.gesture_space_aware, R.string.gesture_space_aware_summary) {
        SwitchPreference(it, Defaults.PREF_GESTURE_SPACE_AWARE)
    },
    Setting(context, Settings.PREF_AUTOSPACE_AFTER_GESTURE_TYPING, R.string.autospace_after_gesture_typing) {
        SwitchPreference(it, Defaults.PREF_AUTOSPACE_AFTER_GESTURE_TYPING)
    },
    Setting(context, Settings.PREF_AUTOSPACE_BEFORE_GESTURE_TYPING, R.string.autospace_before_gesture_typing) {
        SwitchPreference(it, Defaults.PREF_AUTOSPACE_BEFORE_GESTURE_TYPING)
    },
    Setting(context, Settings.PREF_GESTURE_FAST_TYPING_COOLDOWN, R.string.gesture_fast_typing_cooldown) { def ->
        SliderPreference(
            name = def.title,
            key = def.key,
            default = Defaults.PREF_GESTURE_FAST_TYPING_COOLDOWN,
            range = 0f..500f,
            description = {
                if (it <= 0) stringResource(R.string.gesture_fast_typing_cooldown_instant)
                else stringResource(R.string.abbreviation_unit_milliseconds, it.toString())
            }
        )
    },
    Setting(context, Settings.PREF_GESTURE_TRAIL_FADEOUT_DURATION, R.string.gesture_trail_fadeout_duration) { def ->
        SliderPreference(
            name = def.title,
            key = def.key,
            default = Defaults.PREF_GESTURE_TRAIL_FADEOUT_DURATION,
            range = 100f..1900f,
            description = { stringResource(R.string.abbreviation_unit_milliseconds, (it + 100).toString()) },
            stepSize = 10,
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, SettingsWithoutKey.LOAD_GESTURE_LIB, R.string.load_gesture_library) {
        val ctx = LocalContext.current
        // redraws the screen, whose options depend on whether swiping is possible
        LoadGestureLibPreference(it.title, onSuccess = { (ctx.getActivity() as? SettingsActivity)?.prefChanged() })
    },
    Setting(context, Settings.PREF_FULL_KEYBOARD_SWIPE, R.string.full_keyboard_swipe_gesture, R.string.full_keyboard_swipe_gesture_summary) {
        val items = listOf(
            stringResource(R.string.switch_language) to "switch_language",
            stringResource(R.string.space_swipe_move_cursor_entry) to "move_cursor",
            stringResource(R.string.space_swipe_toggle_numpad_entry) to "toggle_numpad",
            stringResource(R.string.space_swipe_hide_keyboard_entry) to "hide_keyboard",
            stringResource(R.string.space_swipe_delete_word_entry) to "delete_word",
            "${stringResource(R.string.spoken_description_delete)} / ${stringResource(R.string.spoken_description_space)}" to "delete_space",
            stringResource(R.string.action_none) to "none",
        )
        val ctx = LocalContext.current
        ListPreference(it, items, Defaults.PREF_FULL_KEYBOARD_SWIPE) { selected ->
            if (selected != "none") {
                ctx.prefs().edit {
                    putBoolean(Settings.PREF_GESTURE_INPUT, false)
                    putBoolean(Settings.PREF_FLICK_TYPING, false)
                }
            }
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_LANGUAGE_SWIPE_DISTANCE, R.string.prefs_language_swipe_distance) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_LANGUAGE_SWIPE_DISTANCE,
            range = 2f..18f,
            description = { it.toString() }
        )
    },
    Setting(context, Settings.PREF_SPACE_HORIZONTAL_SWIPE, R.string.show_horizontal_space_swipe) {
        val items = listOf(
            stringResource(R.string.space_swipe_move_cursor_entry) to "move_cursor",
            stringResource(R.string.switch_language) to "switch_language",
            stringResource(R.string.space_swipe_toggle_numpad_entry) to "toggle_numpad",
            stringResource(R.string.action_none) to "none",
        )
        ListPreference(it, items, Defaults.PREF_SPACE_HORIZONTAL_SWIPE)
    },
    Setting(context, Settings.PREF_SPACE_VERTICAL_SWIPE, R.string.show_vertical_space_swipe) {
        val items = listOf(
            stringResource(R.string.select_mode) to "select_text",
            stringResource(R.string.space_swipe_move_cursor_entry) to "move_cursor",
            stringResource(R.string.switch_language) to "switch_language",
            stringResource(R.string.space_swipe_toggle_numpad_entry) to "toggle_numpad",
            stringResource(R.string.space_swipe_hide_keyboard_entry) to "hide_keyboard",
            stringResource(R.string.space_swipe_touchpad_mode_entry) to "touchpad_mode",
            stringResource(R.string.action_none) to "none",
        )
        ListPreference(it, items, Defaults.PREF_SPACE_VERTICAL_SWIPE)
    },
    Setting(context, Settings.PREF_SPACE_VERTICAL_DOWN_SWIPE, R.string.show_vertical_down_space_swipe) {
        val items = listOf(
            stringResource(R.string.space_swipe_move_cursor_entry) to "move_cursor",
            stringResource(R.string.switch_language) to "switch_language",
            stringResource(R.string.space_swipe_toggle_numpad_entry) to "toggle_numpad",
            stringResource(R.string.space_swipe_hide_keyboard_entry) to "hide_keyboard",
            stringResource(R.string.space_swipe_touchpad_mode_entry) to "touchpad_mode",
            stringResource(R.string.action_none) to "none",
        )
        ListPreference(it, items, Defaults.PREF_SPACE_VERTICAL_DOWN_SWIPE)
    },
    Setting(context, Settings.PREF_TOOLBAR_SWIPE_UP_GESTURE, R.string.toolbar_swipe_up_gesture) {
        val items = listOf(
            stringResource(R.string.space_swipe_move_cursor_entry) to "move_cursor",
            stringResource(R.string.switch_language) to "switch_language",
            stringResource(R.string.space_swipe_toggle_numpad_entry) to "toggle_numpad",
            stringResource(R.string.space_swipe_hide_keyboard_entry) to "hide_keyboard",
            stringResource(R.string.space_swipe_touchpad_mode_entry) to "touchpad_mode",
            stringResource(R.string.toolbar_swipe_more_suggestions_entry) to "more_suggestions",
            stringResource(R.string.action_none) to "none",
        )
        ListPreference(it, items, Defaults.PREF_TOOLBAR_SWIPE_UP_GESTURE)
    },
    Setting(context, Settings.PREF_TOOLBAR_SWIPE_DOWN_GESTURE, R.string.toolbar_swipe_down_gesture) {
        val items = listOf(
            stringResource(R.string.space_swipe_move_cursor_entry) to "move_cursor",
            stringResource(R.string.switch_language) to "switch_language",
            stringResource(R.string.space_swipe_toggle_numpad_entry) to "toggle_numpad",
            stringResource(R.string.space_swipe_hide_keyboard_entry) to "hide_keyboard",
            stringResource(R.string.space_swipe_touchpad_mode_entry) to "touchpad_mode",
            stringResource(R.string.toolbar_swipe_more_suggestions_entry) to "more_suggestions",
            stringResource(R.string.action_none) to "none",
        )
        val prefs = LocalContext.current.prefs()
        val defaultVal = if (!prefs.contains(Settings.PREF_TOOLBAR_SWIPE_DOWN_GESTURE)
            && prefs.getBoolean(Settings.PREF_TOOLBAR_SWIPE_DOWN_DISMISS, Defaults.PREF_TOOLBAR_SWIPE_DOWN_DISMISS)) {
            "hide_keyboard"
        } else {
            Defaults.PREF_TOOLBAR_SWIPE_DOWN_GESTURE
        }
        ListPreference(it, items, defaultVal)
    },
    Setting(context, Settings.PREF_VERTICAL_SWIPE_THRESHOLD, R.string.vertical_swipe_threshold, R.string.vertical_swipe_threshold_summary) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_VERTICAL_SWIPE_THRESHOLD,
            range = 5f..100f,
            stepSize = 5,
            description = { value ->
                if (value.toInt() == Defaults.PREF_VERTICAL_SWIPE_THRESHOLD) {
                    "${value.toInt()} dp (${stringResource(R.string.button_default)})"
                } else {
                    "${value.toInt()} dp"
                }
            }
        )
    },
    Setting(context, Settings.PREF_CURSOR_SWIPE_STEP, R.string.cursor_swipe_step, R.string.cursor_swipe_step_summary) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_CURSOR_SWIPE_STEP,
            range = 5f..40f,
            stepSize = 1,
            description = { value ->
                if (value.toInt() == Defaults.PREF_CURSOR_SWIPE_STEP) {
                    "${value.toInt()} dp (${stringResource(R.string.button_default)})"
                } else {
                    "${value.toInt()} dp"
                }
            }
        )
    },
    Setting(context, Settings.PREF_TOUCHPAD_SENSITIVITY, R.string.touchpad_sensitivity) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_TOUCHPAD_SENSITIVITY,
            range = 0f..100f,
            description = { value -> value.toInt().toString() }
        )
    },
    Setting(context, Settings.PREF_TOUCHPAD_FULLSCREEN, R.string.touchpad_fullscreen, R.string.touchpad_fullscreen_summary) {
        SwitchPreference(it, Defaults.PREF_TOUCHPAD_FULLSCREEN)
    },
    Setting(context, Settings.PREF_DELETE_SWIPE, R.string.delete_swipe, R.string.delete_swipe_summary) {
        SwitchPreference(it, Defaults.PREF_DELETE_SWIPE)
    },
    Setting(context, Settings.PREF_DELETE_SWIPE_WORD_BY_WORD, R.string.delete_swipe_word_by_word, R.string.delete_swipe_word_by_word_summary) {
        val prefs = LocalContext.current.prefs()
        SwitchPreference(
            it,
            Defaults.PREF_DELETE_SWIPE_WORD_BY_WORD,
            enabled = prefs.getBoolean(Settings.PREF_DELETE_SWIPE, Defaults.PREF_DELETE_SWIPE)
        )
    },
)

@Preview
@Composable
private fun Preview() {
    JniUtils.sHaveGestureLib = true
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            GestureTypingScreen { }
        }
    }
}

/** The key of the enabled way to type by swiping on letters, or an empty string if there is none */
internal fun swipeTyping(prefs: SharedPreferences) = when {
    Settings.readFullKeyboardSwipe(prefs) != KeyboardActionListener.SWIPE_NO_ACTION -> ""
    prefs.getBoolean(Settings.PREF_FLICK_TYPING, Defaults.PREF_FLICK_TYPING) -> Settings.PREF_FLICK_TYPING
    prefs.getBoolean(Settings.PREF_GESTURE_INPUT, Defaults.PREF_GESTURE_INPUT) -> Settings.PREF_GESTURE_INPUT
    else -> ""
}
