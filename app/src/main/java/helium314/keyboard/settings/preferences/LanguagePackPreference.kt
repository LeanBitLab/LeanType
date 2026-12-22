// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.settings.importFilePicker
import helium314.keyboard.settings.importScope
import helium314.keyboard.settings.dialogs.CancelDownloadButton
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.LanguagePacks
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.settings.dialogs.PreferenceDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Download, import or remove the translation pack for the current app language (Android 11+). */
@Composable
fun LanguagePackPreference() {
    val ctx = LocalContext.current
    if (!remember { LanguagePacks.isNeeded(ctx) }) return
    val scope = rememberCoroutineScope()
    var showDialog by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) } // null: not downloading
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val installed = remember { LanguagePacks.installedPack(ctx) != null }
    val language = remember { LanguagePacks.displayName(ctx) }
    val hasInternet = remember {
        ctx.packageManager.checkPermission("android.permission.INTERNET", ctx.packageName) == PackageManager.PERMISSION_GRANTED
    }

    fun finish(result: LanguagePacks.Result) {
        progress = null
        showDialog = false
        when (result) {
            LanguagePacks.Result.OK -> ctx.getActivity()?.recreate() // show the new strings
            LanguagePacks.Result.INVALID -> FeedbackManager.message(ctx, R.string.language_pack_invalid)
            LanguagePacks.Result.WRONG_BUILD -> FeedbackManager.message(ctx, R.string.language_pack_wrong_build)
            LanguagePacks.Result.DOWNLOAD_FAILED -> FeedbackManager.message(ctx, R.string.language_pack_download_failed)
        }
    }

    val launcher = importFilePicker { uri ->
        val result = LanguagePacks.importFromUri(ctx, uri)
        return@importFilePicker { importScope.launch { finish(result) } }
    }

    Preference(
        name = stringResource(R.string.language_pack_title),
        description = stringResource(if (installed) R.string.language_pack_installed else R.string.language_pack_missing, language),
        icon = R.drawable.ic_settings_languages,
        onClick = { showDialog = true }
    )
    if (!showDialog) return
    PreferenceDialog(
        onDismissRequest = { if (progress == null) showDialog = false },
        title = stringResource(R.string.language_pack_dialog_title, language),
        showCloseButton = progress == null,
        buttons = {
            Column(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val currentProgress = progress
                if (currentProgress != null) {
                    LinearProgressIndicator(progress = { currentProgress }, modifier = Modifier.fillMaxWidth())
                    CancelDownloadButton {
                        downloadJob?.cancel()
                        progress = null
                    }
                    return@Column
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = {
                        if (!hasInternet) { // offline flavor: get the file in the browser, then import it
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LanguagePacks.RELEASES_URL)))
                            return@Button
                        }
                        progress = 0f
                        downloadJob = scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                LanguagePacks.download(ctx) { p ->
                                    ensureActive() // stops the download after Cancel
                                    scope.launch { progress = p }
                                }
                            }
                            finish(result)
                        }
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.download)) }
                    OutlinedButton(onClick = {
                        launcher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.button_import)) }
                    if (installed) {
                        Button(onClick = {
                            LanguagePacks.remove(ctx)
                            finish(LanguagePacks.Result.OK)
                        }, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    ) {
        Text(stringResource(R.string.language_pack_dialog_message, language), style = MaterialTheme.typography.bodyMedium)
    }
}
