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

/** How long clips are kept (slider steps from 1 minute to 1 year, then no limit), and how many (steps from 5 to 500, then no limit). */
@Composable
fun ClipboardRetentionDialog(onDismissRequest: () -> Unit, onDone: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    var position by remember {
        mutableFloatStateOf(retentionToPosition(prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME,
            Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)).toFloat())
    }
    var entries by remember {
        mutableFloatStateOf(closestStep(ENTRY_STEPS, prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES,
            Defaults.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES)).toFloat())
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
                putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, positionToRetention(position.roundToInt()))
                putInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, ENTRY_STEPS[entries.roundToInt() - 1])
            }
            onDone()
        },
        content = {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SliderWithButtons(position, POSITIONS, 1f, { position = it.roundToInt().toFloat() }, RETENTION_STEPS.size - 2)
                    val retention = positionToRetention(position.roundToInt())
                    Text(when {
                        retention == NO_LIMIT -> stringResource(R.string.settings_no_limit)
                        retention >= YEAR -> stringResource(R.string.abbreviation_unit_years, (retention / YEAR).toString())
                        retention >= MONTH -> stringResource(R.string.abbreviation_unit_months, (retention / MONTH).toString())
                        retention >= DAY -> stringResource(R.string.abbreviation_unit_days, (retention / DAY).toString())
                        retention >= HOUR -> stringResource(R.string.abbreviation_unit_hours, (retention / HOUR).toString())
                        else -> stringResource(R.string.abbreviation_unit_minutes, retention.toString())
                    })
                    SliderWithButtons(entries, 1f..ENTRY_STEPS.size.toFloat(), 1f, { entries = it.roundToInt().toFloat() }, ENTRY_STEPS.size - 2)
                    ENTRY_STEPS[entries.roundToInt() - 1].let {
                        Text(if (it > 500) stringResource(R.string.settings_no_limit) else it.toString())
                    }
                }
            }
        },
    )
}

// stored in minutes; NO_LIMIT is the value older versions already used for "no limit"
const val NO_LIMIT = 121
private const val HOUR = 60
private const val DAY = 24 * HOUR
private const val MONTH = 30 * DAY
private const val YEAR = 365 * DAY
// 15 minutes is the default
private val RETENTION_STEPS = listOf(1, 5, 10, 15, 30, HOUR, 2 * HOUR, 5 * HOUR, 10 * HOUR,
    2 * DAY, 5 * DAY, 10 * DAY, MONTH, 6 * MONTH, YEAR, NO_LIMIT)
private val POSITIONS = 1f..RETENTION_STEPS.size.toFloat()

private fun positionToRetention(position: Int) = RETENTION_STEPS[position.coerceIn(1, RETENTION_STEPS.size) - 1]

// above 500 means no limit, as before
private val ENTRY_STEPS = listOf(5, 10, 50, 100, 200, 500, 510)

/** Position (from 1) of the step closest to a value saved by an older version, which allowed any number. */
private fun closestStep(steps: List<Int>, value: Int) = steps.indices.minBy { kotlin.math.abs(steps[it] - value) } + 1
private fun retentionToPosition(retention: Int) = closestStep(RETENTION_STEPS, retention)
