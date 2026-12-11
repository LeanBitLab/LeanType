// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.delay

private val categoryIcons = mapOf(
    R.string.settings_category_input_sound_vibration to R.drawable.ic_settings_preferences,
    R.string.settings_category_additional_keys to R.drawable.ic_plus,
    R.string.settings_category_window_modes to R.drawable.ic_floating_resize,
    R.string.settings_category_clipboard_history to R.drawable.sym_keyboard_paste,
    R.string.settings_category_correction to R.drawable.ic_settings_correction,
    R.string.auto_cap to R.drawable.ic_force_auto_caps,
    R.string.settings_category_space to R.drawable.ic_arrow_horizontal,
    R.string.switch_keyboard_after to R.drawable.sym_keyboard_language_switch,
    R.string.settings_category_suggestions to R.drawable.ic_settings_suggestions,
    R.string.settings_category_prediction to R.drawable.ic_dictionary,
    R.string.settings_category_smart_suggestions to R.drawable.ic_emoji_objects,
    R.string.settings_category_configuration to R.drawable.ic_check_circle_outline,
    R.string.settings_category_visuals to R.drawable.ic_image,
    R.string.settings_category_gestures_advanced to R.drawable.ic_settings_gesture,
    R.string.fine_tune_swipes_title to R.drawable.ic_touchpad,
    R.string.fine_tune_toolbar_title to R.drawable.ic_settings_toolbar,
    R.string.keyboard_layout_set to R.drawable.ic_settings_appearance,
    R.string.fine_tune_advanced_title to R.drawable.ic_settings_advanced,
)

/** The rows before the first category title (title null), then the rows of each category that has any */
internal fun categories(settings: List<Any?>): List<Pair<Int?, List<String>>> {
    val result = mutableListOf<Pair<Int?, MutableList<String>>>(null to mutableListOf())
    settings.forEach {
        if (it is Int) result.add(it to mutableListOf())
        else if (it is String) result.last().second.add(it)
    }
    return result.filter { it.second.isNotEmpty() }
}

/**
 * A settings screen that opens each category of [settings] (the title ids in the list) as its own page.
 * Rows before the first title are shown directly.
 */
@Composable
fun CategorizedSettingsScreen(
    onClickBack: () -> Unit,
    title: String,
    settings: List<Any?>,
    headerContent: (@Composable () -> Unit)? = null,
) {
    val categories = categories(settings)
    var opened by rememberSaveable { mutableStateOf<Int?>(null) }
    var openedBySearch by rememberSaveable { mutableStateOf(false) }
    // a setting chosen in the search shows its category right away, and back returns to the search
    val target = jumpTarget()
    categories.firstOrNull { it.first != null && target in it.second }?.first?.let {
        if (opened != it) {
            opened = it
            openedBySearch = true
        }
    }
    val page = categories.firstOrNull { it.first != null && it.first == opened }
    if (page != null) {
        val back = { if (openedBySearch) onClickBack() else opened = null }
        key(page.first) { // each page has its own scroll position
            SearchSettingsScreen(onClickBack = back, title = stringResource(page.first!!), settings = page.second)
        }
        return
    }
    // a searched setting which is a row of this page is highlighted here, it needs no scrolling
    val jumpState = jumpState()
    var highlighted by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(target) {
        if (target != null && categories.any { it.first == null && target in it.second }) {
            highlighted = target
            jumpState.done()
        }
    }
    LaunchedEffect(highlighted) {
        delay(2500)
        highlighted = null
    }
    SearchSettingsScreen(onClickBack = onClickBack, title = title, settings = emptyList()) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            headerContent?.invoke()
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column {
                    categories.forEach { (header, keys) ->
                        if (header == null) keys.forEach {
                            Box(if (it == highlighted) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                                else Modifier) { SettingsActivity.settingsContainer[it]?.Preference() }
                        }
                        else Preference(
                            name = stringResource(header),
                            onClick = { opened = header; openedBySearch = false },
                            // no icons next to rows that have none, as on the Advanced screen
                            icon = if (categories.any { it.first == null }) null else categoryIcons[header]
                        ) { NextScreenIcon() }
                    }
                }
            }
        }
    }
}
