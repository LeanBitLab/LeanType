// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.os.Build
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.fineTuneExpanded
import helium314.keyboard.settings.preferences.ExpandablePreference
import helium314.keyboard.settings.preferences.ListPreference
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.preferences.SliderPreference
import helium314.keyboard.settings.preferences.SwitchPreference
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.dialogs.ColorThemePickerDialog
import helium314.keyboard.settings.dialogs.CustomizeIconsDialog
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.BackgroundImagePref
import helium314.keyboard.settings.preferences.CustomFontPreference
import helium314.keyboard.settings.preferences.ReorderSwitchPreference
import helium314.keyboard.settings.preferences.SwitchPreferenceWithEmojiDictWarning
import helium314.keyboard.settings.preferences.MultiSliderPreference
import helium314.keyboard.settings.preferences.TextInputPreference
import helium314.keyboard.settings.previewDark
import androidx.core.content.edit
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.getProfileAwarePrefKey
import helium314.keyboard.latin.utils.ScreenProfile
import helium314.keyboard.latin.utils.ScreenProfileProvider
import helium314.keyboard.latin.utils.WallpaperFetcher
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AppearanceScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val activity = ctx.getActivity() as? SettingsActivity
    val prefChanged = (activity?.prefChanged ?: MutableStateFlow(0)).collectAsState()

    val dayNightMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    val themeBordersEnabled = prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
    val popupOnEnabled = prefs.getBoolean(Settings.PREF_POPUP_ON, Defaults.PREF_POPUP_ON)
    val showHintsEnabled = prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)
    val narrowGapsEnabled = prefs.getBoolean(Settings.PREF_NARROW_KEY_GAPS, Defaults.PREF_NARROW_KEY_GAPS)
    val isTablet = ScreenProfileProvider.isTablet(ctx)
    val splitProfile = if (isTablet) ScreenProfile.LARGE else ScreenProfile.COMPACT
    val splitEnabled = Settings.readSplitKeyboardEnabled(prefs, false, splitProfile)
        || Settings.readSplitKeyboardEnabled(prefs, true, splitProfile)

    val fineTuneThemeExpanded = fineTuneExpanded(prefs, Settings.PREF_EXPAND_FINE_TUNE_THEME, Defaults.PREF_EXPAND_FINE_TUNE_THEME)
    val fineTuneKeyPreviewsExpanded = fineTuneExpanded(prefs, Settings.PREF_EXPAND_FINE_TUNE_KEY_PREVIEWS, Defaults.PREF_EXPAND_FINE_TUNE_KEY_PREVIEWS)
    val fineTuneKeyboardLayoutExpanded = fineTuneExpanded(prefs, Settings.PREF_EXPAND_FINE_TUNE_KEYBOARD_LAYOUT, Defaults.PREF_EXPAND_FINE_TUNE_KEYBOARD_LAYOUT)
    val fineTuneFoldableExpanded = fineTuneExpanded(prefs, Settings.PREF_EXPAND_FINE_TUNE_FOLDABLE, Defaults.PREF_EXPAND_FINE_TUNE_FOLDABLE)

    val items = remember(
        dayNightMode, themeBordersEnabled, popupOnEnabled, showHintsEnabled, narrowGapsEnabled, splitEnabled,
        fineTuneThemeExpanded, fineTuneKeyPreviewsExpanded, fineTuneKeyboardLayoutExpanded, fineTuneFoldableExpanded, prefChanged.value
    ) {
        listOf(
            // Theme
            R.string.settings_screen_theme,
            Settings.PREF_THEME_STYLE,
            Settings.PREF_THEME_COLORS,
            Settings.PREF_THEME_KEY_BORDERS,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                Settings.PREF_THEME_DAY_NIGHT else null,
            if (dayNightMode) Settings.PREF_THEME_COLORS_NIGHT else null,
            SettingsWithoutKey.BACKGROUND_IMAGE,
            Settings.PREF_USE_SYSTEM_WALLPAPER,
            Settings.PREF_EXPAND_FINE_TUNE_THEME,
            if (fineTuneThemeExpanded && themeBordersEnabled)
                Settings.PREF_KEY_BORDER_RADIUS else null,
            if (fineTuneThemeExpanded && themeBordersEnabled)
                Settings.PREF_KEY_BORDER_RADIUS_FUNCTIONAL else null,
            if (fineTuneThemeExpanded && themeBordersEnabled)
                Settings.PREF_KEY_BORDER_RADIUS_ACTION else null,
            if (fineTuneThemeExpanded) Settings.PREF_NAVBAR_COLOR else null,
            if (fineTuneThemeExpanded) SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE else null,
            if (fineTuneThemeExpanded) Settings.PREF_BACKGROUND_BLUR_AMOUNT else null,
            if (fineTuneThemeExpanded) Settings.PREF_ICON_STYLE else null,
            if (fineTuneThemeExpanded) Settings.PREF_CUSTOM_ICON_NAMES else null,
            if (fineTuneThemeExpanded) Settings.PREF_CLEAR_CLIPBOARD_ICON else null,

            // Keyboard sizing, layout & fonts
            R.string.settings_category_size_layout_fonts,
            Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
            Settings.PREF_ENABLE_SPLIT_KEYBOARD,
            SettingsWithoutKey.CUSTOM_FONT,
            SettingsWithoutKey.CUSTOM_EMOJI_FONT,
            Settings.PREF_SPACE_BAR_TEXT,
            Settings.PREF_EXPAND_FINE_TUNE_FOLDABLE,
            if (fineTuneFoldableExpanded) Settings.PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE_PREFIX else null,
            if (fineTuneFoldableExpanded && !isTablet) Settings.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED else null,
            if (fineTuneFoldableExpanded && !isTablet) Settings.PREF_UNFOLDED_SPLIT_SPACER_SCALE_PREFIX else null,
            if (fineTuneFoldableExpanded) Settings.PREF_UNFOLDED_BOTTOM_PADDING_SCALE_PREFIX else null,
            if (fineTuneFoldableExpanded) Settings.PREF_UNFOLDED_SIDE_PADDING_SCALE_PREFIX else null,
            Settings.PREF_EXPAND_FINE_TUNE_KEYBOARD_LAYOUT,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_SIDE_PADDING_SCALE_PREFIX else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_NARROW_KEY_GAPS else null,
            if (fineTuneKeyboardLayoutExpanded && narrowGapsEnabled)
                Settings.PREF_NARROW_KEY_GAPS_LEVEL else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE else null,
            if (fineTuneKeyboardLayoutExpanded && splitEnabled)
                Settings.PREF_SPLIT_SPACER_SCALE_PREFIX else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_FONT_SCALE else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_SECONDARY_FONT_SCALE else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_EMOJI_FONT_SCALE else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_USE_SYSTEM_EMOJI else null,
            if (fineTuneKeyboardLayoutExpanded) Settings.PREF_SHOW_EMOJI_DESCRIPTIONS else null,
            if (fineTuneKeyboardLayoutExpanded && prefs.getFloat(Settings.PREF_EMOJI_FONT_SCALE, Defaults.PREF_EMOJI_FONT_SCALE) != 1f)
                Settings.PREF_EMOJI_KEY_FIT else null,

            // Key appearance
            R.string.settings_category_key_appearance,
            Settings.PREF_SHOW_HINTS,
            Settings.PREF_POPUP_KEYS_ORDER,
            Settings.PREF_POPUP_ON,
            Settings.PREF_EXPAND_FINE_TUNE_KEY_PREVIEWS,
            if (fineTuneKeyPreviewsExpanded && popupOnEnabled)
                Settings.PREF_KEY_PREVIEW_WIDTH_SCALE else null,
            if (fineTuneKeyPreviewsExpanded && popupOnEnabled)
                Settings.PREF_KEY_PREVIEW_HEIGHT_SCALE else null,
            if (fineTuneKeyPreviewsExpanded && popupOnEnabled)
                Settings.PREF_KEY_PREVIEW_RADIUS else null,
            if (fineTuneKeyPreviewsExpanded) Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT else null,
            if (fineTuneKeyPreviewsExpanded) Settings.PREF_ANIMATION_SPEED_SCALE else null,
            if (fineTuneKeyPreviewsExpanded && showHintsEnabled)
                Settings.PREF_POPUP_KEYS_LABELS_ORDER else null,
            if (fineTuneKeyPreviewsExpanded) Settings.PREF_SHOW_POPUP_HINTS else null,
            if (fineTuneKeyPreviewsExpanded) Settings.PREF_SHOW_TLD_POPUP_KEYS else null,
        )
    }
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_appearance),
        settings = items
    )
}

@Composable
private fun SplitSwitch(
    setting: Setting,
    landscape: Boolean,
    profile: ScreenProfile,
    beforeChange: () -> Unit = {},
    afterSave: () -> Unit = {},
) {
    val prefs = LocalContext.current.prefs()
    val baseKey = if (landscape) Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE else Settings.PREF_ENABLE_SPLIT_KEYBOARD
    SwitchPreference(
        name = setting.title,
        description = setting.description,
        // show and save the value the keyboard actually reads, which the toolbar key may have set
        key = getProfileAwarePrefKey(baseKey, profile),
        default = Settings.readSplitKeyboardEnabled(prefs, landscape, profile),
        allowCheckedChange = {
            beforeChange()
            true
        },
    ) {
        Settings.saveSplitKeyboardEnabled(prefs, it, landscape, profile)
        afterSave()
        KeyboardSwitcher.getInstance().reloadKeyboard()
    }
}

/** The regular split switches control the large screen values only on tablets, which can't be folded. */
@Composable
private fun RegularSplitSwitch(setting: Setting, landscape: Boolean) {
    val ctx = LocalContext.current
    val isTablet = ScreenProfileProvider.isTablet(ctx)
    SplitSwitch(
        setting = setting,
        landscape = landscape,
        profile = if (isTablet) ScreenProfile.LARGE else ScreenProfile.COMPACT,
        // runs before the new value is saved, while the landscape state can still be read
        beforeChange = { if (isTablet && !landscape) Settings.pinLargeLandscapeSplit(ctx.prefs()) },
    )
}

fun createAppearanceSettings(context: Context) = listOf(
    Setting(context, Settings.PREF_THEME_STYLE, R.string.theme_style) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        val items = KeyboardTheme.STYLES.map {
            it.getStringResourceOrName("style_name_", ctx) to it
        }
        ListPreference(
            setting,
            items,
            Defaults.PREF_ICON_STYLE
        ) {
            if (it != KeyboardTheme.STYLE_HOLO) {
                if (prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS) == KeyboardTheme.THEME_HOLO_WHITE)
                    prefs.edit { remove(Settings.PREF_THEME_COLORS) }
                if (prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT) == KeyboardTheme.THEME_HOLO_WHITE)
                    prefs.edit { remove(Settings.PREF_THEME_COLORS_NIGHT) }
            }
            KeyboardIconsSet.needsReload = true // only relevant for Settings.PREF_CUSTOM_ICON_NAMES
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_ICON_STYLE, R.string.icon_style) { setting ->
        val ctx = LocalContext.current
        val items = KeyboardTheme.STYLES.map { it.getStringResourceOrName("style_name_", ctx) to it }
        ListPreference(
            setting,
            items,
            Defaults.PREF_ICON_STYLE
        ) {
            KeyboardIconsSet.needsReload = true // only relevant for Settings.PREF_CUSTOM_ICON_NAMES
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_CUSTOM_ICON_NAMES, R.string.customize_icons) { setting ->
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            onClick = { showDialog = true }
        )
        if (showDialog) {
            KeyboardIconsSet.instance.loadIcons(LocalContext.current)
            CustomizeIconsDialog(setting.key) { showDialog = false }
        }
    },
    Setting(context, Settings.PREF_CLEAR_CLIPBOARD_ICON, R.string.clear_clipboard_icon) { setting ->
        val ctx = LocalContext.current
        val items = listOf(
            stringResource(R.string.clear_clipboard_icon_bin) to "bin",
            stringResource(R.string.clear_clipboard_icon_sweep) to "sweep",
            stringResource(R.string.clear_clipboard_icon_sweep_slanted) to "sweep_slanted",
            stringResource(R.string.clear_clipboard_icon_clipboard_slash) to "clipboard_slash",
            stringResource(R.string.clear_clipboard_icon_legacy) to "legacy"
        )
        ListPreference(
            setting = setting,
            items = items,
            default = Defaults.PREF_CLEAR_CLIPBOARD_ICON
        ) {
            KeyboardIconsSet.needsReload = true
            KeyboardIconsSet.instance.loadIcons(ctx)
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_THEME_COLORS, R.string.theme_colors) { setting ->
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = (prefs.getString(setting.key, Defaults.PREF_THEME_COLORS) ?: Defaults.PREF_THEME_COLORS).getStringResourceOrName("theme_name_", ctx),
            onClick = { showDialog = true }
        )
        if (showDialog)
            ColorThemePickerDialog(
                onDismissRequest = { showDialog = false },
                setting = setting,
                isNight = false,
                default = Defaults.PREF_THEME_COLORS
            )
    },
    Setting(context, Settings.PREF_THEME_COLORS_NIGHT, R.string.theme_colors_night) { setting ->
        val ctx = LocalContext.current
        val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
        val prefs = ctx.prefs()
        if ((b?.value ?: 0) < 0)
            Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
        var showDialog by rememberSaveable { mutableStateOf(false) }
        Preference(
            name = setting.title,
            description = (prefs.getString(setting.key, Defaults.PREF_THEME_COLORS_NIGHT) ?: Defaults.PREF_THEME_COLORS_NIGHT).getStringResourceOrName("theme_name_", ctx),
            onClick = { showDialog = true }
        )
        if (showDialog)
            ColorThemePickerDialog(
                onDismissRequest = { showDialog = false },
                setting = setting,
                isNight = true,
                default = Defaults.PREF_THEME_COLORS_NIGHT
            )
    },
    Setting(context, Settings.PREF_THEME_KEY_BORDERS, R.string.key_borders) {
        SwitchPreference(it, Defaults.PREF_THEME_KEY_BORDERS) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEY_BORDER_RADIUS, R.string.key_border_radius) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_BORDER_RADIUS,
            range = 0f..20f,
            stepSize = 1,
            description = { radius ->
                val isDef = radius.toInt() == Defaults.PREF_KEY_BORDER_RADIUS.toInt() || radius < 0f
                if (isDef) "${Defaults.PREF_KEY_BORDER_RADIUS.toInt()}dp (${stringResource(R.string.button_default)})"
                else "${radius.toInt()}dp"
            }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEY_BORDER_RADIUS_FUNCTIONAL, R.string.key_border_radius_functional) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_BORDER_RADIUS_FUNCTIONAL,
            range = 0f..25f,
            stepSize = 1,
            description = { radius ->
                val isDef = radius.toInt() == Defaults.PREF_KEY_BORDER_RADIUS_FUNCTIONAL.toInt() || radius < 0f
                if (isDef) "${Defaults.PREF_KEY_BORDER_RADIUS_FUNCTIONAL.toInt()}dp (${stringResource(R.string.button_default)})"
                else "${radius.toInt()}dp"
            }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEY_BORDER_RADIUS_ACTION, R.string.key_border_radius_action) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_BORDER_RADIUS_ACTION,
            range = 0f..25f,
            stepSize = 1,
            description = { radius ->
                val isDef = radius.toInt() == Defaults.PREF_KEY_BORDER_RADIUS_ACTION.toInt() || radius < 0f
                if (isDef) "${Defaults.PREF_KEY_BORDER_RADIUS_ACTION.toInt()}dp (${stringResource(R.string.button_default)})"
                else "${radius.toInt()}dp"
            }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_THEME_DAY_NIGHT, R.string.day_night_mode, R.string.day_night_mode_summary) {
        SwitchPreference(it, Defaults.PREF_THEME_DAY_NIGHT) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_NAVBAR_COLOR, R.string.theme_navbar, R.string.day_night_mode_summary) {
        SwitchPreference(it, Defaults.PREF_NAVBAR_COLOR) {
            // the user decided, so removing the wallpaper must not change it
            context.prefs().edit { remove(Settings.PREF_NAVBAR_COLOR_OFF_FOR_WALLPAPER) }
        }
    },
    Setting(context, SettingsWithoutKey.BACKGROUND_IMAGE, R.string.customize_background_image) {
        BackgroundImagePref(it, false)
    },
    Setting(context, SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
        R.string.customize_background_image_landscape, R.string.summary_customize_background_image_landscape)
    {
        BackgroundImagePref(it, true)
    },
    Setting(context, Settings.PREF_BACKGROUND_BLUR_AMOUNT, R.string.background_blur, R.string.background_blur_summary) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_BACKGROUND_BLUR_AMOUNT,
            range = 0f..10f,
            stepSize = 1,
            description = { amount ->
                if (amount == 0) stringResource(R.string.blur_off)
                else stringResource(R.string.blur_radius, amount)
            }
        ) {
            Settings.clearCachedBackgroundImages(context)
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    },
    Setting(context, Settings.PREF_USE_SYSTEM_WALLPAPER, R.string.use_system_wallpaper, R.string.use_system_wallpaper_summary) { setting ->
        var showRestrictedDialog by rememberSaveable { mutableStateOf(false) }
        SwitchPreference(
            setting = setting,
            default = Defaults.PREF_USE_SYSTEM_WALLPAPER,
            allowCheckedChange = { enable ->
                if (enable) {
                    val wp = WallpaperFetcher.getSystemWallpaper(context)
                    if (wp == null) {
                        showRestrictedDialog = true
                        false
                    } else {
                        true
                    }
                } else {
                    true
                }
            }
        ) { enabled ->
            Settings.clearCachedBackgroundImages(context)
            Settings.adjustNavBarColorForWallpaper(context, enabled)
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
        if (showRestrictedDialog) {
            InfoDialog(
                message = stringResource(R.string.system_wallpaper_restricted),
                title = stringResource(android.R.string.dialog_alert_title),
                onDismissRequest = { showRestrictedDialog = false }
            )
        }
    },
    Setting(context, Settings.PREF_ENABLE_SPLIT_KEYBOARD, R.string.enable_split_keyboard) {
        RegularSplitSwitch(it, landscape = false)
    },
    Setting(context, Settings.PREF_EXPAND_FINE_TUNE_FOLDABLE,
        R.string.fine_tune_foldable_title, R.string.fine_tune_foldable_summary
    ) {
        ExpandablePreference(it, Defaults.PREF_EXPAND_FINE_TUNE_FOLDABLE)
    },
    Setting(context, Settings.PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE_PREFIX, R.string.unfolded_keyboard_height_scale) { setting ->
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape)),
            defaults = Defaults.PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE,
            range = 0.3f..1.5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED, R.string.unfolded_split_keyboard) {
        // returning early also hides it from settings search
        if (ScreenProfileProvider.isTablet(LocalContext.current)) return@Setting
        val prefs = LocalContext.current.prefs()
        SplitSwitch(it, landscape = false, profile = ScreenProfile.LARGE, afterSave = {
            // a landscape value saved by the toolbar key would otherwise keep overriding this switch
            prefs.edit { remove(getProfileAwarePrefKey(Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, ScreenProfile.LARGE)) }
        })
    },
    Setting(context, Settings.PREF_UNFOLDED_SPLIT_SPACER_SCALE_PREFIX, R.string.unfolded_split_spacer_scale) { setting ->
        if (ScreenProfileProvider.isTablet(LocalContext.current)) return@Setting
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape)),
            defaults = Defaults.PREF_SPLIT_SPACER_SCALE,
            range = 0.5f..2f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_UNFOLDED_BOTTOM_PADDING_SCALE_PREFIX, R.string.unfolded_bottom_padding_scale) { setting ->
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape)),
            defaults = Defaults.PREF_UNFOLDED_BOTTOM_PADDING_SCALE,
            range = 0f..5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_UNFOLDED_SIDE_PADDING_SCALE_PREFIX, R.string.unfolded_side_padding_scale) { setting ->
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.split)),
            defaults = Defaults.PREF_UNFOLDED_SIDE_PADDING_SCALE,
            range = 0f..3f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SHOW_HINTS, R.string.show_hints, R.string.show_hints_summary) {
        SwitchPreference(it, Defaults.PREF_SHOW_HINTS) { KeyboardSwitcher.getInstance().reloadKeyboard() }
    },
    Setting(context, Settings.PREF_POPUP_KEYS_LABELS_ORDER, R.string.hint_source) {
        ReorderSwitchPreference(it, Defaults.PREF_POPUP_KEYS_LABELS_ORDER)
    },
    Setting(context, Settings.PREF_POPUP_KEYS_ORDER, R.string.popup_order) {
        ReorderSwitchPreference(it, Defaults.PREF_POPUP_KEYS_ORDER)
    },
    Setting(
        context, Settings.PREF_SHOW_TLD_POPUP_KEYS, R.string.show_tld_popup_keys,
        R.string.show_tld_popup_keys_summary
    ) {
        SwitchPreference(it, Defaults.PREF_SHOW_TLD_POPUP_KEYS) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SHOW_POPUP_HINTS, R.string.show_popup_hints, R.string.show_popup_hints_summary) {
        SwitchPreference(it, Defaults.PREF_SHOW_POPUP_HINTS) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT, R.string.prefs_popup_keys_vertical_offset) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT,
            range = 0f..8f,
            stepSize = 1,
            description = { offset ->
                val isDef = offset.toInt() == Defaults.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT.toInt()
                if (isDef) "${offset.toInt()}% (${stringResource(R.string.button_default)})"
                else "${offset.toInt()}%"
            }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_ANIMATION_SPEED_SCALE, R.string.pref_animation_speed_scale, R.string.pref_animation_speed_scale_summary) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_ANIMATION_SPEED_SCALE,
            range = 0f..2f,
            description = { scale ->
                when {
                    scale <= 0.05f -> stringResource(R.string.animation_speed_off)
                    kotlin.math.abs(scale - 1.0f) < 0.05f -> "1.0x (${stringResource(R.string.button_default)})"
                    else -> String.format(Locale.US, "%.2fx", scale)
                }
            }
        ) { KeyboardSwitcher.getInstance().reloadKeyboard() }
    },
    Setting(context, Settings.PREF_POPUP_ON, R.string.popup_on_keypress) {
        SwitchPreference(it, Defaults.PREF_POPUP_ON) { KeyboardSwitcher.getInstance().reloadKeyboard() }
    },
    Setting(context, Settings.PREF_KEY_PREVIEW_WIDTH_SCALE, R.string.key_preview_width_scale) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_PREVIEW_WIDTH_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().reloadKeyboard() }
    },
    Setting(context, Settings.PREF_KEY_PREVIEW_HEIGHT_SCALE, R.string.key_preview_height_scale) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_PREVIEW_HEIGHT_SCALE,
            range = 0.5f..2.0f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().reloadKeyboard() }
    },
    Setting(context, Settings.PREF_KEY_PREVIEW_RADIUS, R.string.key_preview_radius) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_KEY_PREVIEW_RADIUS,
            range = 0f..25f,
            stepSize = 1,
            description = { radius ->
                val isDef = radius.toInt() == Defaults.PREF_KEY_PREVIEW_RADIUS.toInt()
                if (isDef) "${Defaults.PREF_KEY_PREVIEW_RADIUS.toInt()}dp (${stringResource(R.string.button_default)})"
                else "${radius.toInt()}dp"
            }
        ) { KeyboardSwitcher.getInstance().reloadKeyboard() }
    },
    Setting(context, Settings.PREF_SPLIT_SPACER_SCALE_PREFIX, R.string.split_spacer_scale) { setting ->
        val ctx = LocalContext.current
        val isTablet = ScreenProfileProvider.isTablet(ctx)
        MultiSliderPreference(
            name = setting.title,
            // large screens prefer these keys over the regular ones
            baseKey = if (isTablet) Settings.PREF_UNFOLDED_SPLIT_SPACER_SCALE_PREFIX else setting.key,
            dimensions = listOf(stringResource(R.string.landscape)),
            defaults = if (isTablet) Settings.readRegularSplitSpacerScales(ctx.prefs()) else Defaults.PREF_SPLIT_SPACER_SCALE,
            range = 0.5f..2f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, R.string.enable_split_keyboard_landscape) {
        RegularSplitSwitch(it, landscape = true)
    },
    Setting(context, Settings.PREF_NARROW_KEY_GAPS, R.string.prefs_narrow_key_gaps) {
        SwitchPreference(it, Defaults.PREF_NARROW_KEY_GAPS) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_NARROW_KEY_GAPS_LEVEL, R.string.prefs_narrow_key_gaps_level) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_NARROW_KEY_GAPS_LEVEL,
            range = 0f..10f,
            stepSize = 1,
            description = { level -> if (level.toInt() == 0) "0 (Standard)" else level.toInt().toString() }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, R.string.prefs_keyboard_height_scale) { setting ->
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape)),
            defaults = Defaults.PREF_KEYBOARD_HEIGHT_SCALE,
            range = 0.3f..1.5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX, R.string.prefs_bottom_padding_scale) { setting ->
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape)),
            defaults = Defaults.PREF_BOTTOM_PADDING_SCALE,
            range = 0f..5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SIDE_PADDING_SCALE_PREFIX, R.string.prefs_side_padding_scale) { setting ->
        MultiSliderPreference(
            name = setting.title,
            baseKey = setting.key,
            dimensions = listOf(stringResource(R.string.landscape), stringResource(R.string.split)),
            defaults = Defaults.PREF_SIDE_PADDING_SCALE,
            range = 0f..3f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SPACE_BAR_TEXT, R.string.prefs_space_bar_text) {
        TextInputPreference(it, Defaults.PREF_SPACE_BAR_TEXT)
    },
    Setting(context, SettingsWithoutKey.CUSTOM_FONT, R.string.custom_font) {
        CustomFontPreference(it, Settings.getCustomFontFile(LocalContext.current), R.string.custom_font)
    },
    Setting(context, Settings.PREF_FONT_SCALE, R.string.prefs_font_scale) { def ->
        SliderPreference(
            name = def.title,
            key = def.key,
            default = Defaults.PREF_FONT_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SECONDARY_FONT_SCALE, R.string.prefs_secondary_font_scale) { def ->
        SliderPreference(
            name = def.title,
            key = def.key,
            default = Defaults.PREF_SECONDARY_FONT_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, SettingsWithoutKey.CUSTOM_EMOJI_FONT, R.string.custom_emoji_font) {
        CustomFontPreference(it, Settings.getCustomEmojiFontFile(LocalContext.current), R.string.custom_emoji_font)
    },
    Setting(context, Settings.PREF_EMOJI_FONT_SCALE, R.string.prefs_emoji_font_scale) { setting ->
        SliderPreference(
            name = setting.title,
            key = setting.key,
            default = Defaults.PREF_EMOJI_FONT_SCALE,
            range = 0.5f..1.5f,
            description = { "${(100 * it).roundToInt()}%" }
        ) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_USE_SYSTEM_EMOJI, R.string.prefs_use_system_emoji, R.string.prefs_use_system_emoji_summary) { setting ->
        val ctx = LocalContext.current
        SwitchPreference(setting, Defaults.PREF_USE_SYSTEM_EMOJI) { newValue ->
            ctx.prefs().edit(commit = true) { putBoolean(Settings.PREF_USE_SYSTEM_EMOJI, newValue) }
            Runtime.getRuntime().exit(0)
        }
    },
    Setting(context, Settings.PREF_EMOJI_KEY_FIT, R.string.prefs_emoji_key_fit) {
        SwitchPreference(it, Defaults.PREF_EMOJI_KEY_FIT) { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
    },
    Setting(context, Settings.PREF_SHOW_EMOJI_DESCRIPTIONS, R.string.show_emoji_descriptions) {
        SwitchPreferenceWithEmojiDictWarning(it, Defaults.PREF_SHOW_EMOJI_DESCRIPTIONS)
    },
    Setting(context, Settings.PREF_EXPAND_FINE_TUNE_THEME,
        R.string.fine_tune_theme_title, R.string.fine_tune_theme_summary
    ) {
        ExpandablePreference(it, Defaults.PREF_EXPAND_FINE_TUNE_THEME)
    },
    Setting(context, Settings.PREF_EXPAND_FINE_TUNE_KEY_PREVIEWS,
        R.string.fine_tune_key_previews_title, R.string.fine_tune_key_previews_summary
    ) {
        ExpandablePreference(it, Defaults.PREF_EXPAND_FINE_TUNE_KEY_PREVIEWS)
    },
    Setting(context, Settings.PREF_EXPAND_FINE_TUNE_KEYBOARD_LAYOUT,
        R.string.fine_tune_keyboard_layout_title, R.string.fine_tune_keyboard_layout_summary
    ) {
        ExpandablePreference(it, Defaults.PREF_EXPAND_FINE_TUNE_KEYBOARD_LAYOUT)
    },
)

@Preview
@Composable
private fun Preview() {
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AppearanceScreen { }
        }
    }
}
