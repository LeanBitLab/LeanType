// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import helium314.keyboard.settings.preferences.PreferenceCategory
import java.util.EnumMap
import helium314.keyboard.settings.keyCornerShape
import androidx.compose.material3.OutlinedTextField
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.default
import helium314.keyboard.latin.common.encodeBase36
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.CloseIcon
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.contentTextDirectionStyle
import helium314.keyboard.settings.dialogs.ColorPickerDialog
import helium314.keyboard.settings.previewDark
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Composable
fun ColorsScreen(
    isNight: Boolean,
    theme: String?,
    onClickBack: () -> Unit
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")

    val themeName = theme ?: if (isNight) prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT) ?: Defaults.PREF_THEME_COLORS_NIGHT
        else prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS) ?: Defaults.PREF_THEME_COLORS
    var newThemeName by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(themeName)) }

    // is there really no better way of only setting forceOpposite while the screen is shown (and not paused)?
    // lifecycle stuff is weird, there is no pause and similar when activity is paused
    DisposableEffect(isNight) {
        onDispose { // works on pressing back
            (ctx.getActivity() as? SettingsActivity)?.setForceTheme(null, null)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(lifecycleState) {
        if (lifecycleState == Lifecycle.State.RESUMED) {
            (ctx.getActivity() as? SettingsActivity)?.setForceTheme(newThemeName.text, isNight)
        }
    }

    val moreColors = KeyboardTheme.readUserMoreColors(prefs, newThemeName.text)
    val userColors = KeyboardTheme.readUserColors(prefs, newThemeName.text)
    // colors that are not one of the main ones: stored on top of the main colors (and only used when the level is 2)
    val allColorOverrides = if (moreColors == 2) KeyboardTheme.readUserAllColors(prefs, newThemeName.text, null)
        else EnumMap(ColorType::class.java)
    val themeColors = remember(b?.value, newThemeName.text, isNight) {
        val themeStyle = prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE) ?: Defaults.PREF_THEME_STYLE
        KeyboardTheme.getThemeColors(newThemeName.text, themeStyle, ctx, prefs, isNight, false)
    }
    val mainColors = colorPrefsAndResIds.map { (colorName, resId) ->
        val cs = userColors.firstOrNull { it.name == colorName } ?: ColorSetting(colorName, true, null)
        cs.displayName = stringResource(resId)
        cs
    }
    val otherColors = additionalColorTypes.map { ct ->
        ColorSetting(ct.name, null, themeColors.get(ct)).apply { displayName = ct.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() } }
    }
    fun ColorSetting.displayColor() = if (auto == true) KeyboardTheme.determineUserColor(userColors, ctx, name, isNight)
        else color ?: KeyboardTheme.determineUserColor(userColors, ctx, name, isNight)

    var chosenColorString: String by rememberSaveable { mutableStateOf("") }
    val chosenColor = runCatching { Json.decodeFromString<ColorSetting?>(chosenColorString) }.getOrNull()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.writer()?.use { it.write(getColorString(prefs, newThemeName.text)) }
    }
    // the real keyboard is the preview: it opens with the screen, and again after the color dialog or a change
    var previewText by remember { mutableStateOf("") }
    val softKeyboard = LocalSoftwareKeyboardController.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val previewFocus = remember { FocusRequester() }
    SearchScreen(
        headerContent = {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = previewText,
                    onValueChange = { previewText = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(previewFocus),
                    shape = keyCornerShape(),
                    placeholder = { Text(stringResource(R.string.settings_group_keyboard)) },
                    textStyle = contentTextDirectionStyle,
                )
                // redrawing the theme closes the keyboard
                LaunchedEffect(windowFocused, b?.value) {
                    if (windowFocused) {
                        previewFocus.requestFocus()
                        softKeyboard?.show()
                    }
                }
            }
        },
        title = {
            var nameValid by rememberSaveable { mutableStateOf(true) }
            var nameField by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(newThemeName) }
            OutlinedTextField(
                shape = keyCornerShape(),
                value = nameField,
                onValueChange = {
                    nameValid = KeyboardTheme.renameUserColors(newThemeName.text, it.text, prefs)
                    if (nameValid) {
                        newThemeName = it
                        SettingsActivity.forceTheme = newThemeName.text
                    }
                    nameField = it
                },
                isError = !nameValid,
//                supportingText = { if (!nameValid) Text(stringResource(R.string.name_invalid)) } // todo: this is cutting off bottom half of the actual text...
                trailingIcon = { if (!nameValid) CloseIcon(R.string.name_invalid) },
                singleLine = true,
                textStyle = contentTextDirectionStyle,
            )
        },
        menu = listOf(
            stringResource(R.string.button_save_file) to {
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE,"${newThemeName.text}.json")
                    .setType("application/json")
                saveLauncher.launch(intent)
            },
            stringResource(R.string.copy_to_clipboard) to {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("LeanType theme", getColorString(prefs, newThemeName.text)))
            },
        ),
        onClickBack = onClickBack,
        filteredItems = { search ->
            val matches = { color: ColorSetting -> color.displayName.split(" ", "_").any { it.startsWith(search, true) } }
            // a header and the colors of each section, drawn as one card like on the settings screens
            val result = mutableListOf<ColorListRow>()
            colorSections.forEach { section ->
                val colors = (mainColors.filter { mainColorSection(it.name) == section }
                    + otherColors.filter { ColorType.valueOf(it.name).section() == section }).filter(matches)
                if (colors.isEmpty()) return@forEach
                val rows = listOf(ColorListRow(ctx.getString(section), null)) + colors.map { ColorListRow(null, it) }
                result.addAll(rows.mapIndexed { i, row -> row.copy(first = i == 0, last = i == rows.lastIndex) })
            }
            result
        },
        itemContent = { row ->
            val colorSetting = row.color
            val shape = RoundedCornerShape(
                topStart = if (row.first) 12.dp else 0.dp, topEnd = if (row.first) 12.dp else 0.dp,
                bottomStart = if (row.last) 12.dp else 0.dp, bottomEnd = if (row.last) 12.dp else 0.dp
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = if (row.first) 8.dp else 0.dp, bottom = if (row.last) 8.dp else 0.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                if (colorSetting == null) PreferenceCategory(row.header ?: "")
                else Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { chosenColorString = Json.encodeToString(colorSetting) }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Spacer(
                        modifier = Modifier
                            .background(Color(colorSetting.displayColor()), shape = CircleShape)
                            .size(44.dp)
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(colorSetting.displayName, style = MaterialTheme.typography.bodyLarge)
                        if (colorSetting.auto == true)
                            CompositionLocalProvider(
                                LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                Text(stringResource(R.string.auto_user_color))
                            }
                    }
                    if (colorSetting.auto != null)
                        Switch(colorSetting.auto, onCheckedChange = { checked ->
                            val oldUserColors = KeyboardTheme.readUserColors(prefs, newThemeName.text)
                            val newUserColors = (oldUserColors + ColorSetting(colorSetting.name, checked, colorSetting.color))
                                .reversed().distinctBy { it.displayName }
                            KeyboardTheme.writeUserColors(prefs, newThemeName.text, newUserColors)
                        })
                }
            }
        }
    )
    if (chosenColor != null) {
        val colorType = ColorType.entries.firstOrNull { it.name == chosenColor.name }
        val oldAllColors = allColorOverrides
        ColorPickerDialog(
            onDismissRequest = { chosenColorString = "" },
            initialColor = chosenColor.displayColor(),
            title = chosenColor.displayName,
            showDefault = colorType != null && oldAllColors.contains(colorType),
            onDefault = {
                // clear the color
                oldAllColors.remove(colorType)
                KeyboardTheme.writeUserAllColors(prefs, newThemeName.text, oldAllColors)
            }
        ) { color ->
            if (colorType != null) {
                oldAllColors[colorType] = color
                KeyboardTheme.writeUserAllColors(prefs, newThemeName.text, oldAllColors)
                if (moreColors != 2) KeyboardTheme.writeUserMoreColors(prefs, newThemeName.text, 2)
            } else {
                val oldUserColors = KeyboardTheme.readUserColors(prefs, newThemeName.text)
                val newUserColors = (oldUserColors + ColorSetting(chosenColor.name, false, color))
                    .reversed().distinctBy { it.displayName }
                KeyboardTheme.writeUserColors(prefs, newThemeName.text, newUserColors)
            }
        }
    }
}

private fun getColorString(prefs: SharedPreferences, themeName: String): String {
    val moreColors = KeyboardTheme.readUserMoreColors(prefs, themeName)
    val colors = KeyboardTheme.readUserColors(prefs, themeName).associate { it.name to (it.color to (it.auto == true)) }
    if (moreColors == 2) {
        val allColors = KeyboardTheme.readUserAllColors(prefs, themeName, null).map { it.key.name to it.value }
        if (colors.isEmpty()) return Json.encodeToString((allColors + (encodeBase36(themeName) to 0)).toMap()) // put theme name in here too
        return Json.encodeToString(SaveThoseColors(themeName, moreColors, colors, allColors.toMap()))
    }
    return Json.encodeToString(SaveThoseColors(themeName, moreColors, colors))
}

@Serializable
data class SaveThoseColors(val name: String? = null, val moreColors: Int, val colors: Map<String, Pair<Int?, Boolean>>, val allColors: Map<String, Int> = emptyMap())

val colorPrefsAndResIds = listOf(
    KeyboardTheme.COLOR_BACKGROUND to R.string.select_color_background,
    KeyboardTheme.COLOR_STRIP_BACKGROUND to R.string.select_color_strip_background,
    KeyboardTheme.COLOR_KEYS to R.string.select_color_key_background,
    KeyboardTheme.COLOR_FUNCTIONAL_KEYS to R.string.select_color_functional_key_background,
    KeyboardTheme.COLOR_SPACEBAR to R.string.select_color_spacebar_background,
    KeyboardTheme.COLOR_TEXT to R.string.select_color_key,
    KeyboardTheme.COLOR_HINT_TEXT to R.string.select_color_key_hint,
    KeyboardTheme.COLOR_SUGGESTION_TEXT to R.string.select_color_suggestion,
    KeyboardTheme.COLOR_TOOLBAR_KEY to R.string.select_color_toolbar_key,
    KeyboardTheme.COLOR_SPACEBAR_TEXT to R.string.select_color_spacebar_text,
    KeyboardTheme.COLOR_ACCENT to R.string.select_color_accent,
    KeyboardTheme.COLOR_GESTURE to R.string.select_color_gesture,
)

/** A row of the list: the title of a section ([color] is null) or a color; first and last row of a card */
private data class ColorListRow(val header: String?, val color: ColorSetting?, val first: Boolean = false, val last: Boolean = false)

/** The main colors that are the same as a color type, so the color is shown once, as the main color */
private val mainColorTypes = listOf(
    KeyboardTheme.COLOR_BACKGROUND to ColorType.MAIN_BACKGROUND,
    KeyboardTheme.COLOR_STRIP_BACKGROUND to ColorType.STRIP_BACKGROUND,
    KeyboardTheme.COLOR_KEYS to ColorType.KEY_BACKGROUND,
    KeyboardTheme.COLOR_FUNCTIONAL_KEYS to ColorType.FUNCTIONAL_KEY_BACKGROUND,
    KeyboardTheme.COLOR_SPACEBAR to ColorType.SPACE_BAR_BACKGROUND,
    KeyboardTheme.COLOR_TEXT to ColorType.KEY_TEXT,
    KeyboardTheme.COLOR_HINT_TEXT to ColorType.KEY_HINT_TEXT,
    KeyboardTheme.COLOR_SPACEBAR_TEXT to ColorType.SPACE_BAR_TEXT,
    KeyboardTheme.COLOR_TOOLBAR_KEY to ColorType.TOOL_BAR_KEY,
    KeyboardTheme.COLOR_GESTURE to ColorType.GESTURE_TRAIL,
)

internal val additionalColorTypes = ColorType.entries.filter { type ->
    mainColorTypes.none { it.second == type }
}

/** The sections of the list, as the title of each (strings that already name these parts of the keyboard) */
internal val colorSections = listOf(
    R.string.settings_group_keyboard, R.string.layout_functional_keys, R.string.settings_screen_suggestions,
    R.string.settings_screen_toolbar, R.string.text_edit, R.string.clipboard, R.string.emoji, R.string.fine_tune_gesture_title,
)

internal fun mainColorSection(name: String): Int =
    mainColorTypes.firstOrNull { it.first == name }?.second?.section()
        ?: if (name == KeyboardTheme.COLOR_SUGGESTION_TEXT) R.string.settings_screen_suggestions else R.string.settings_group_keyboard // suggestion text, accent

internal fun ColorType.section(): Int = when (this) {
    ColorType.PRESSED_KEY_BACKGROUND, ColorType.SWIPE_KEY_LETTERS_AND_DIGITS, ColorType.SWIPE_KEY_SYMBOLS,
    ColorType.MAIN_BACKGROUND, ColorType.NAVIGATION_BAR, ColorType.KEY_BACKGROUND, ColorType.KEY_TEXT, ColorType.KEY_HINT_TEXT,
    ColorType.KEY_ICON, ColorType.KEY_PREVIEW_BACKGROUND, ColorType.KEY_PREVIEW_TEXT, ColorType.SPACE_BAR_BACKGROUND,
    ColorType.SPACE_BAR_TEXT, ColorType.SHIFT_KEY_ICON, ColorType.POPUP_KEYS_BACKGROUND, ColorType.POPUP_KEY_TEXT,
    ColorType.POPUP_KEY_ICON, ColorType.ONE_HANDED_MODE_BUTTON -> R.string.settings_group_keyboard
    ColorType.FUNCTIONAL_KEY_BACKGROUND, ColorType.FUNCTIONAL_KEY_TEXT, ColorType.ACTION_KEY_ICON, ColorType.ACTION_KEY_BACKGROUND,
    ColorType.PRESSED_FUNCTIONAL_KEY_BACKGROUND, ColorType.ACTION_KEY_POPUP_KEYS_BACKGROUND -> R.string.layout_functional_keys
    ColorType.SUGGESTED_WORD, ColorType.SUGGESTION_AUTO_CORRECT, ColorType.SUGGESTION_TYPED_WORD, ColorType.SUGGESTION_VALID_WORD,
    ColorType.MORE_SUGGESTIONS_HINT, ColorType.MORE_SUGGESTIONS_BACKGROUND, ColorType.MORE_SUGGESTIONS_WORD_BACKGROUND,
    ColorType.REMOVE_SUGGESTION_ICON, ColorType.AUTOFILL_BACKGROUND_CHIP, ColorType.CLIPBOARD_SUGGESTION_BACKGROUND -> R.string.settings_screen_suggestions
    ColorType.STRIP_BACKGROUND, ColorType.TOOL_BAR_KEY, ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND, ColorType.TOOL_BAR_EXPAND_KEY,
    ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND -> R.string.settings_screen_toolbar
    ColorType.EDIT_MODE_DELETE_BACKGROUND, ColorType.EDIT_MODE_FUNC_BACKGROUND, ColorType.EDIT_MODE_ALPHA_BACKGROUND,
    ColorType.EDIT_MODE_NAV_BACKGROUND, ColorType.EDIT_MODE_JUMP_BACKGROUND -> R.string.text_edit
    ColorType.CLIPBOARD_PIN -> R.string.clipboard
    ColorType.EMOJI_CATEGORY, ColorType.EMOJI_CATEGORY_SELECTED, ColorType.EMOJI_KEY_TEXT -> R.string.emoji
    ColorType.GESTURE_TRAIL, ColorType.GESTURE_PREVIEW -> R.string.fine_tune_gesture_title
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        Surface {
            ColorsScreen(false, null) { }
        }
    }
}
