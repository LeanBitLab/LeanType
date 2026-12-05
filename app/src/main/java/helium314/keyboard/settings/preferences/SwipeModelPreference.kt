// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.latin.utils.GestureLibraryDownloader
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.settings.dialogs.PreferenceDialog
import helium314.keyboard.settings.filePicker
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

private const val CREDIT = "OpenSwipe, (c) 2026 Destin Moss (youcoded.ai), MIT. Trained on FUTO swipe data, MIT."

/** Download or import of the model for the built-in swipe engine. [onChange] is called after it changed. */
@Composable
fun SwipeModelPreference(title: String, onChange: () -> Unit) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Int?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = SwipeDecoder.isInstalled(ctx)

    fun install(file: File) {
        if (SwipeDecoder.install(ctx, file)) {
            showDialog = false
            onChange()
        } else {
            FeedbackManager.message(ctx, R.string.file_read_error)
        }
    }

    val picker = filePicker { uri ->
        val file = File(ctx.filesDir, "tmp_swipe_model")
        try {
            FileUtils.copyContentUriToNewFile(uri, ctx, file)
            install(file)
        } catch (e: IOException) {
            file.delete()
            FeedbackManager.message(ctx, R.string.file_read_error)
        }
    }

    Preference(
        name = title,
        description = stringResource(
            if (installed) R.string.libraries_status_active else R.string.libraries_status_not_installed
        ),
        onClick = { showDialog = true }
    )
    if (!showDialog) return

    PreferenceDialog(
        onDismissRequest = { if (progress == null) showDialog = false },
        title = stringResource(R.string.load_gesture_library),
        showCloseButton = progress == null,
        buttons = {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(CREDIT, style = MaterialTheme.typography.bodySmall)
                val percent = progress
                if (percent != null) {
                    Text(stringResource(R.string.load_gesture_library_downloading))
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                } else if (installed) {
                    Button(
                        onClick = {
                            SwipeDecoder.uninstall(ctx)
                            showDialog = false
                            onChange()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.load_gesture_library_button_delete)) }
                } else {
                    Button(
                        onClick = {
                            if (!hasInternet(ctx)) {
                                // no network in this build: the browser downloads, "load" imports
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SwipeDecoder.MODEL_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                return@Button
                            }
                            progress = 0
                            scope.launch {
                                val result = GestureLibraryDownloader.downloadLibrary(ctx, SwipeDecoder.MODEL_URL) { progress = it }
                                progress = null
                                result.fold(::install) {
                                    FeedbackManager.message(ctx,
                                        ctx.getString(R.string.load_gesture_library_download_failed, it.message.orEmpty()))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.load_gesture_library_button_download)) }
                    OutlinedButton(
                        onClick = {
                            picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("application/octet-stream"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.load_gesture_library_button_load)) }
                }
            }
        }
    )
}

private fun hasInternet(context: Context) = context.packageManager.checkPermission(
    android.Manifest.permission.INTERNET, context.packageName
) == android.content.pm.PackageManager.PERMISSION_GRANTED
