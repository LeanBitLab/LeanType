// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ScreenProfile
import helium314.keyboard.latin.utils.ScreenProfileProvider
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
fun ThemeScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val dayNightMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && prefs.getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    val items = listOf(
        Settings.PREF_THEME_STYLE,
        Settings.PREF_THEME_COLORS,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Settings.PREF_THEME_DAY_NIGHT else null,
        if (dayNightMode) Settings.PREF_THEME_COLORS_NIGHT else null,
        SettingsWithoutKey.BACKGROUND_IMAGE,
        SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE,
        Settings.PREF_BACKGROUND_BLUR_AMOUNT,
        Settings.PREF_USE_SYSTEM_WALLPAPER,
        Settings.PREF_NAVBAR_COLOR,
        Settings.PREF_ICON_STYLE,
        Settings.PREF_CUSTOM_ICON_NAMES,
        Settings.PREF_CLEAR_CLIPBOARD_ICON,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_theme),
        settings = items
    )
}

@Composable
fun KeyBordersScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val borders = prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS)
    val items = listOf(
        Settings.PREF_THEME_KEY_BORDERS,
        if (borders) Settings.PREF_KEY_BORDER_RADIUS else null,
        if (borders) Settings.PREF_KEY_BORDER_RADIUS_FUNCTIONAL else null,
        if (borders) Settings.PREF_KEY_BORDER_RADIUS_ACTION else null,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.key_borders),
        settings = items
    )
}

@Composable
fun SizeLayoutScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val narrowGaps = prefs.getBoolean(Settings.PREF_NARROW_KEY_GAPS, Defaults.PREF_NARROW_KEY_GAPS)
    val splitProfile = if (ScreenProfileProvider.isTablet(ctx)) ScreenProfile.LARGE else ScreenProfile.COMPACT
    val split = Settings.readSplitKeyboardEnabled(prefs, false, splitProfile)
        || Settings.readSplitKeyboardEnabled(prefs, true, splitProfile)
    val items = listOf(
        Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
        Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX,
        Settings.PREF_SIDE_PADDING_SCALE_PREFIX,
        Settings.PREF_NARROW_KEY_GAPS,
        if (narrowGaps) Settings.PREF_NARROW_KEY_GAPS_LEVEL else null,
        Settings.PREF_ENABLE_SPLIT_KEYBOARD,
        Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE,
        if (split) Settings.PREF_SPLIT_SPACER_SCALE_PREFIX else null,
        SettingsWithoutKey.CUSTOM_FONT,
        Settings.PREF_FONT_SCALE,
        Settings.PREF_SECONDARY_FONT_SCALE,
        Settings.PREF_SPACE_BAR_TEXT,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_category_size_layout_fonts),
        settings = items
    )
}

@Composable
fun EmojiSettingsScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val emojiScaled = prefs.getFloat(Settings.PREF_EMOJI_FONT_SCALE, Defaults.PREF_EMOJI_FONT_SCALE) != 1f
    val items = listOf(
        SettingsWithoutKey.CUSTOM_EMOJI_FONT,
        Settings.PREF_USE_SYSTEM_EMOJI,
        Settings.PREF_EMOJI_FONT_SCALE,
        if (emojiScaled) Settings.PREF_EMOJI_KEY_FIT else null,
        Settings.PREF_SHOW_EMOJI_DESCRIPTIONS,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.subtype_emoji),
        settings = items
    )
}

@Composable
fun FoldableScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val isTablet = ScreenProfileProvider.isTablet(ctx)
    val items = listOf(
        Settings.PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE_PREFIX,
        if (!isTablet) Settings.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED else null,
        if (!isTablet) Settings.PREF_UNFOLDED_SPLIT_SPACER_SCALE_PREFIX else null,
        Settings.PREF_UNFOLDED_BOTTOM_PADDING_SCALE_PREFIX,
        Settings.PREF_UNFOLDED_SIDE_PADDING_SCALE_PREFIX,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.fine_tune_foldable_title),
        settings = items
    )
}

@Composable
fun KeyAppearanceScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val showHints = prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)
    val items = listOf(
        Settings.PREF_SHOW_HINTS,
        if (showHints) Settings.PREF_POPUP_KEYS_LABELS_ORDER else null,
        Settings.PREF_POPUP_KEYS_ORDER,
        Settings.PREF_SHOW_POPUP_HINTS,
        Settings.PREF_SHOW_TLD_POPUP_KEYS,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_category_key_appearance),
        settings = items
    )
}

@Composable
fun KeyPopupsScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    // recompose when a setting changes, some rows depend on others
    val prefChanged = ((ctx.getActivity() as? SettingsActivity)?.prefChanged ?: MutableStateFlow(0)).collectAsState()
    if (prefChanged.value < 0) return
    val popupOn = prefs.getBoolean(Settings.PREF_POPUP_ON, Defaults.PREF_POPUP_ON)
    val items = listOf(
        Settings.PREF_POPUP_ON,
        if (popupOn) Settings.PREF_KEY_PREVIEW_WIDTH_SCALE else null,
        if (popupOn) Settings.PREF_KEY_PREVIEW_HEIGHT_SCALE else null,
        if (popupOn) Settings.PREF_KEY_PREVIEW_RADIUS else null,
        Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT,
        Settings.PREF_ANIMATION_SPEED_SCALE,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.fine_tune_key_previews_title),
        settings = items
    )
}
