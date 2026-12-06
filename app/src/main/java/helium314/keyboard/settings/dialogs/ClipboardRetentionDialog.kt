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

/** How long clips are kept (1-59 minutes, 1-23 hours, 1-7 days or no limit), and how many (steps of 10, above 500 means no limit). */
@Composable
fun ClipboardRetentionDialog(onDismissRequest: () -> Unit, onDone: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    var step by remember {
        mutableFloatStateOf(retentionStepOf(prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME,
            Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)).toFloat())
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
                putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, RETENTION_STEPS[step.roundToInt()])
                putInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, tens.roundToInt() * 10)
            }
            onDone()
        },
        content = {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SliderWithButtons(step, STEP_RANGE, 1f, { step = it.roundToInt().toFloat() })
                    Text(retentionText(RETENTION_STEPS[step.roundToInt()]))
                    SliderWithButtons(tens, TENS, 1f, { tens = it.roundToInt().toFloat() })
                    Text(if (tens > 50) stringResource(R.string.settings_no_limit) else (tens.roundToInt() * 10).toString())
                }
            }
        },
    )
}

@Composable
private fun retentionText(minutes: Int): String = when {
    minutes == Defaults.CLIPBOARD_HISTORY_RETENTION_NO_LIMIT -> stringResource(R.string.settings_no_limit)
    minutes >= DAY -> stringResource(R.string.abbreviation_unit_days, (minutes / DAY).toString())
    minutes >= HOUR -> stringResource(R.string.abbreviation_unit_hours, (minutes / HOUR).toString())
    else -> stringResource(R.string.abbreviation_unit_minutes, minutes.toString())
}

/** Slider position for a stored value. Old values that fall between steps (e.g. 90 minutes) snap to the nearest step. */
private fun retentionStepOf(minutes: Int): Int {
    if (Defaults.isClipboardRetentionUnlimited(minutes.toLong())) return RETENTION_STEPS.lastIndex
    return RETENTION_STEPS.dropLast(1).indices.minBy { kotlin.math.abs(RETENTION_STEPS[it] - minutes) }
}

private const val HOUR = 60
private const val DAY = 24 * HOUR

/** Stored values in minutes: 1-59 minutes, 1-23 hours, 1-7 days, then no limit. */
private val RETENTION_STEPS: List<Int> =
    (1..59).toList() + (1..23).map { it * HOUR } + (1..7).map { it * DAY } + Defaults.CLIPBOARD_HISTORY_RETENTION_NO_LIMIT
private val STEP_RANGE = 0f..RETENTION_STEPS.lastIndex.toFloat()
private val TENS = 1f..51f
