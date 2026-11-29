// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlin.math.roundToInt

/** How long clips are kept (minutes, above 120 means no limit), and how many (steps of 10, above 500 means no limit). */
@Composable
fun ClipboardRetentionDialog(onDismissRequest: () -> Unit, onDone: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    var minutes by remember {
        mutableFloatStateOf(prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME,
            Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME).toFloat().coerceIn(MINUTES))
    }
    var tens by remember {
        mutableFloatStateOf((prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES,
            Defaults.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES) / 10).toFloat().coerceIn(TENS))
    }
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.settings_category_clipboard_history)) },
        neutralButtonText = stringResource(R.string.button_default),
        onNeutral = {
            prefs.edit {
                remove(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
                remove(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES)
            }
            onDismissRequest()
            onDone()
        },
        onConfirmed = {
            prefs.edit {
                putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, minutes.roundToInt())
                putInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, tens.roundToInt() * 10)
            }
            onDone()
        },
        content = {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SliderWithButtons(minutes, MINUTES, 1f, { minutes = it.roundToInt().toFloat() })
                    Text(if (minutes > 120) stringResource(R.string.settings_no_limit)
                        else stringResource(R.string.abbreviation_unit_minutes, minutes.roundToInt().toString()))
                    SliderWithButtons(tens, TENS, 1f, { tens = it.roundToInt().toFloat() })
                    Text(if (tens > 50) stringResource(R.string.settings_no_limit) else (tens.roundToInt() * 10).toString())
                }
            }
        },
    )
}

private val MINUTES = 1f..121f
private val TENS = 1f..51f
