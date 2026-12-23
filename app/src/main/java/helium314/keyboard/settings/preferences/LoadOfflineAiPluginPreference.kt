// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.settings.importFilePicker
import helium314.keyboard.settings.importScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.ensureActive
import helium314.keyboard.settings.dialogs.CancelDownloadButton
import kotlinx.coroutines.Job
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.OfflineAiLoader
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.settings.dialogs.PreferenceDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun LoadOfflineAiPluginPreference(
    title: String,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    restartOnSuccess: Boolean = true,
    onSuccess: (() -> Unit)? = null,
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var remoteVersion by remember { mutableStateOf<String?>(null) }
    var updateAvailable by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val hasInternet = remember {
        ctx.packageManager.checkPermission(
            "android.permission.INTERNET",
            ctx.packageName
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    val hasPlugin = OfflineAiLoader.hasPlugin(ctx)
    val localVersion = remember(hasPlugin) { OfflineAiLoader.getPluginVersion(ctx) }

    LaunchedEffect(hasPlugin) {
        if (!hasInternet) return@LaunchedEffect
        isCheckingUpdate = true
        scope.launch(Dispatchers.IO) {
            PluginUpdateHelper.fetchLatestReleaseTag("LeanBitLab/LeanType-Offline-AI-Plugin")?.let { tag ->
                remoteVersion = tag
                if (hasPlugin && localVersion != null) {
                    updateAvailable = PluginUpdateHelper.isUpdateAvailable(localVersion, tag)
                }
            }
            isCheckingUpdate = false
        }
    }

    val launcher = importFilePicker { uri ->
        val success = OfflineAiLoader.loadPlugin(ctx, uri)
        return@importFilePicker {
            if (success) {
                if (restartOnSuccess) FeedbackManager.message(ctx, R.string.offline_ai_plugin_loaded_restarting)
                onSuccess?.invoke()
                showDialog = false
                if (restartOnSuccess) {
                    importScope.launch {
                        delay(2000)
                        Runtime.getRuntime().exit(0)
                    }
                }
            } else {
                FeedbackManager.message(ctx, R.string.load_offline_ai_plugin_failed)
            }
        }
    }

    fun startDownload() {
        if (!hasInternet) {
            showDialog = false
            val url = "https://github.com/LeanBitLab/LeanType-Offline-AI-Plugin/releases"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            try {
                ctx.startActivity(intent)
                Toast.makeText(ctx, ctx.getString(R.string.offline_ai_plugin_open_browser_toast), Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, ctx.getString(R.string.open_browser_failed_format, e.localizedMessage ?: ""), Toast.LENGTH_SHORT).show()
            }
            return
        }

        isDownloading = true
        downloadProgress = 0f
        downloadJob = scope.launch(Dispatchers.IO) {
            try {
                val tempFile = File(ctx.cacheDir, "offline_ai_plugin_download_${System.currentTimeMillis()}.apk")
                coroutineContext.job.invokeOnCompletion { tempFile.delete() } // also after a failed or cancelled download
                val downloadSuccess = OfflineAiLoader.downloadPluginApk(ctx, remoteVersion, tempFile) { prog ->
                    ensureActive() // stops the download after Cancel
                    scope.launch(Dispatchers.Main) {
                        downloadProgress = prog
                    }
                }
                if (!isActive) {
                    tempFile.delete()
                    return@launch
                }
                downloadJob = null // too late to cancel, hides the button while installing
                if (!downloadSuccess) {
                    withContext<Unit>(Dispatchers.Main) {
                        isDownloading = false
                        downloadProgress = 0f
                        FeedbackManager.message(ctx, R.string.load_offline_ai_plugin_failed)
                    }
                    return@launch
                }

                val success = OfflineAiLoader.loadPluginFromTempFile(ctx, tempFile)
                withContext<Unit>(Dispatchers.Main) {
                    isDownloading = false
                    downloadProgress = 0f
                    if (success) {
                        if (restartOnSuccess) FeedbackManager.message(ctx, R.string.offline_ai_plugin_loaded_restarting)
                        onSuccess?.invoke()
                        showDialog = false
                        if (restartOnSuccess) {
                            importScope.launch {
                                delay(2000)
                                Runtime.getRuntime().exit(0)
                            }
                        }
                    } else {
                        FeedbackManager.message(ctx, R.string.load_offline_ai_plugin_failed)
                    }
                }
            } catch (e: Exception) {
                withContext<Unit>(Dispatchers.Main) {
                    isDownloading = false
                    Toast.makeText(ctx, ctx.getString(R.string.plugin_download_failed_format, e.localizedMessage ?: ""), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Preference(
        name = title,
        description = summary,
        icon = icon,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        PreferenceDialog(
            onDismissRequest = { if (!isDownloading) showDialog = false },
            title = title,
            showCloseButton = !isDownloading,
            buttons = {
                if (isDownloading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (downloadProgress > 0f) {
                                    stringResource(R.string.downloading) + " ${(downloadProgress * 100).toInt()}%"
                                } else {
                                    stringResource(R.string.downloading)
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (downloadProgress > 0f) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                            )
                        }
                        if (downloadJob != null) CancelDownloadButton {
                            downloadJob?.cancel()
                            isDownloading = false
                            downloadProgress = 0f
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!hasPlugin || updateAvailable) {
                            Button(
                                onClick = { startDownload() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (updateAvailable) stringResource(R.string.updates_badge_update) else if (hasInternet) stringResource(R.string.download) else stringResource(R.string.button_download_in_browser))
                            }
                        }
                        if (!hasPlugin) {
                            OutlinedButton(
                                onClick = {
                                    showDialog = false
                                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE)
                                        .setType("*/*")
                                    try {
                                        launcher.launch(intent)
                                    } catch (_: Exception) { }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.button_import))
                            }
                        }
                        if (hasPlugin) {
                            Button(
                                onClick = {
                                    OfflineAiLoader.removePlugin(ctx)
                                    if (restartOnSuccess) FeedbackManager.message(ctx, R.string.offline_ai_plugin_removed_restarting)
                                    onSuccess?.invoke()
                                    showDialog = false
                                    if (restartOnSuccess) {
                                        importScope.launch {
                                            delay(2000)
                                            Runtime.getRuntime().exit(0)
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.delete))
                            }
                        }
                    }
                }
            }
        ) {
            val message = when {
                hasPlugin && updateAvailable -> stringResource(R.string.offline_ai_plugin_update_available_dialog, localVersion.orEmpty(), remoteVersion ?: "")
                hasPlugin -> stringResource(R.string.offline_ai_plugin_active_desc, localVersion.orEmpty())
                remoteVersion != null -> stringResource(R.string.offline_ai_plugin_download_dialog_version_msg, remoteVersion ?: "")
                else -> stringResource(R.string.offline_ai_plugin_download_dialog_msg)
            }
            Text(message)
        }
    }
}
