// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.DropDownField
import kotlin.math.roundToInt

/**
 * How long clips are kept (a number plus minutes, hours or days, up to a week, or no limit),
 * and how many (steps of 10, above 500 means no limit).
 */
@Composable
fun ClipboardRetentionDialog(onDismissRequest: () -> Unit, onDone: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    val stored = prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
    val initialUnit = RetentionUnit.of(stored)
    var unit by remember { mutableStateOf(initialUnit) }
    var amount by remember {
        mutableStateOf(if (initialUnit == RetentionUnit.NO_LIMIT) "1" else (stored / initialUnit.minutes).toString())
    }
    var tens by remember {
        mutableFloatStateOf((prefs.getInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES,
            Defaults.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES) / 10).toFloat().coerceIn(TENS))
    }
    val retention = unit.toMinutes(amount)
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
                putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, retention)
                putInt(Settings.PREF_CLIPBOARD_HISTORY_MAX_ENTRIES, tens.roundToInt() * 10)
            }
            onDone()
        },
        content = {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = if (unit == RetentionUnit.NO_LIMIT) "" else amount,
                            onValueChange = { new -> amount = new.filter { it.isDigit() }.take(3) },
                            enabled = unit != RetentionUnit.NO_LIMIT,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.4f)
                        )
                        Box(Modifier.weight(0.6f)) {
                            DropDownField(
                                items = RetentionUnit.entries,
                                selectedItem = unit,
                                onSelected = { unit = it },
                            ) { Text(stringResource(it.nameRes)) }
                        }
                    }
                    // shows the value that will actually be saved, so clamping to the allowed range is visible
                    Text(retentionText(retention))
                    SliderWithButtons(tens, TENS, 1f, { tens = it.roundToInt().toFloat() })
                    Text(if (tens > 50) stringResource(R.string.settings_no_limit) else (tens.roundToInt() * 10).toString())
                }
            }
        },
    )
}

/**
 * [minutes] is the size of one unit, [max] the largest amount allowed for it.
 * Minutes stop at 120 and hours are whole multiples of 60, so no choice can produce
 * [Defaults.CLIPBOARD_HISTORY_RETENTION_NO_LIMIT] (121) by accident. The overall cap is one week.
 */
private enum class RetentionUnit(val minutes: Int, val max: Int, val nameRes: Int) {
    MINUTES(1, 120, R.string.clipboard_retention_unit_minutes),
    HOURS(HOUR, 168, R.string.clipboard_retention_unit_hours),
    DAYS(DAY, 7, R.string.clipboard_retention_unit_days),
    NO_LIMIT(0, 0, R.string.settings_no_limit);

    fun toMinutes(amount: String): Int =
        if (this == NO_LIMIT) Defaults.CLIPBOARD_HISTORY_RETENTION_NO_LIMIT
        else (amount.toIntOrNull() ?: 1).coerceIn(1, max) * minutes

    companion object {
        /** Picks the largest unit that represents a stored value exactly. */
        fun of(stored: Int): RetentionUnit = when {
            Defaults.isClipboardRetentionUnlimited(stored.toLong()) -> NO_LIMIT
            stored % DAY == 0 -> DAYS
            stored % HOUR == 0 -> HOURS
            else -> MINUTES
        }
    }
}

@Composable
private fun retentionText(minutes: Int): String = when {
    minutes == Defaults.CLIPBOARD_HISTORY_RETENTION_NO_LIMIT -> stringResource(R.string.settings_no_limit)
    minutes % DAY == 0 -> stringResource(R.string.abbreviation_unit_days, (minutes / DAY).toString())
    minutes % HOUR == 0 -> stringResource(R.string.abbreviation_unit_hours, (minutes / HOUR).toString())
    else -> stringResource(R.string.abbreviation_unit_minutes, minutes.toString())
}

private const val HOUR = 60
private const val DAY = 24 * HOUR
private val TENS = 1f..51f
