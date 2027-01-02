// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.KeyPreviewView
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Operation(val question: Int) {
    SAVE(R.string.appearance_preset_overwrite),
    APPLY(R.string.appearance_preset_apply),
    DELETE(R.string.appearance_preset_delete)
}

@Composable
internal fun AppearancePresetsPreference(setting: Setting) {
    var show by rememberSaveable { mutableStateOf(false) }
    Preference(name = setting.title, description = setting.description, onClick = { show = true })
    if (!show) return

    val ctx = LocalContext.current
    val store = remember(ctx) { AppearancePresets(ctx) }
    val scope = rememberCoroutineScope()
    var names by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(true) }
    var text by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Pair<Operation, String>?>(null) }

    LaunchedEffect(store) {
        names = withContext(Dispatchers.IO) { store.names() }
        busy = false
    }

    fun runOperation(op: Operation, name: String) {
        if (busy) return
        busy = true
        scope.launch {
            // Finish refreshing the IME even if the activity rotates during a file copy.
            withContext(NonCancellable) {
                try {
                    if (op == Operation.APPLY) {
                        val changes = withContext(Dispatchers.IO) {
                            store.apply(name)?.also {
                                if (it.backgrounds) Settings.clearCachedBackgroundImages(ctx)
                            }
                        }
                        if (changes != null) {
                            if (changes.fonts) Settings.clearCachedTypeface()
                            if (changes.emoji) SupportedEmojis.load(ctx)
                            KeyboardIconsSet.needsReload = true
                            KeyPreviewView.clearTextCache()
                            Settings.getInstance().onSharedPreferenceChanged(ctx.prefs(), null)
                            KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        }
                        FeedbackManager.message(ctx, ctx.getString(R.string.appearance_preset_applied, name))
                        show = false
                    } else {
                        names = withContext(Dispatchers.IO) {
                            if (op == Operation.SAVE) store.save(name) else store.delete(name)
                            store.names()
                        }
                        if (op == Operation.SAVE) text = ""
                    }
                } catch (_: Exception) {
                    FeedbackManager.message(ctx, R.string.appearance_preset_error)
                } finally {
                    busy = false
                }
            }
        }
    }

    ThreeButtonAlertDialog(
        onDismissRequest = { if (!busy) show = false },
        title = { Text(setting.title) },
        cancelButtonText = stringResource(android.R.string.cancel),
        confirmButtonText = stringResource(R.string.save),
        dismissOnConfirm = false,
        checkOk = { !busy && text.isNotBlank() },
        onConfirmed = {
            val name = text.trim()
            if (name in names) confirm = Operation.SAVE to name else runOperation(Operation.SAVE, name)
        },
        content = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= AppearancePresets.MAX_NAME_LENGTH) text = it },
                    enabled = !busy,
                    singleLine = true,
                    label = { Text(stringResource(R.string.appearance_preset_name)) }
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn {
                    items(names, key = { it }) { name ->
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !busy) { confirm = Operation.APPLY to name },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, Modifier.weight(1f).padding(vertical = 12.dp))
                            IconButton(enabled = !busy, onClick = { confirm = Operation.DELETE to name }) {
                                Icon(painterResource(R.drawable.ic_bin), stringResource(R.string.appearance_preset_delete, name))
                            }
                        }
                    }
                }
            }
        }
    )
    val (op, name) = confirm ?: return
    ConfirmationDialog(
        onDismissRequest = { confirm = null },
        onConfirmed = { runOperation(op, name) },
        title = { Text(stringResource(op.question, name)) },
        content = { if (op == Operation.APPLY) Text(stringResource(R.string.appearance_preset_apply_summary)) }
    )
}
