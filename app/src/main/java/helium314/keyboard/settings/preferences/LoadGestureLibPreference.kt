// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.settings.importFilePicker
import helium314.keyboard.settings.importScope
import kotlinx.coroutines.ensureActive
import helium314.keyboard.settings.dialogs.CancelDownloadButton
import kotlinx.coroutines.Job
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.window.Dialog
import androidx.core.content.edit
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.GestureLibraryDownloader
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.gesture.SwipeDecoder
import helium314.keyboard.latin.gesture.SwipePluginLoader
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.updates.AppUpdatesManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

// a deleted library stays loaded until the process restarts, so sHaveNativeGestureLib alone is not enough
private var removedUntilRestart = false
// the library file is not observable, this redraws its readers after an import or delete
private var libChanges by mutableIntStateOf(0)

fun isGestureLibInstalled(context: Context): Boolean {
    libChanges // read to subscribe
    return File(context.filesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME).exists()
        || (JniUtils.sHaveNativeGestureLib && !removedUntilRestart)
}

/** Deletes the supplied gesture library, as the delete button does. The loaded copy stays until the app restarts. */
@SuppressLint("ApplySharedPref")
fun removeGestureLib(context: Context) {
    val file = File(context.filesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME)
    if (!file.exists()) return // a system library can't be removed
    file.delete()
    removedUntilRestart = true
    libChanges++
    context.protectedPrefs().edit(commit = true) { remove(Settings.PREF_LIBRARY_CHECKSUM) }
}

@SuppressLint("ApplySharedPref")
@Composable
fun LoadGestureLibPreference(
    title: String,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    restartOnSuccess: Boolean = true,
    onSuccess: (() -> Unit)? = null,
    showLegacy: Boolean = helium314.keyboard.latin.BuildConfig.BUILD_TYPE != "nouserlib",
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    val ctx = LocalContext.current
    val prefs = ctx.protectedPrefs()
    val abi = Build.SUPPORTED_ABIS[0]
    val libFile = File(ctx.filesDir?.absolutePath + File.separator + JniUtils.JNI_LIB_IMPORT_FILE_NAME)
    val scope = rememberCoroutineScope()

    fun renameToLibFileAndRestart(file: File, checksum: String) {
        SwipeDecoder.uninstall(ctx) // one engine at a time: the library replaces the swipe plugin
        libFile.setWritable(true)
        libFile.delete()
        prefs.edit(commit = true) {
            putString(Settings.PREF_LIBRARY_CHECKSUM, checksum)
            putBoolean("pref_gesture_lib_just_installed", true)
            putBoolean(Settings.PREF_GESTURE_INPUT, true)
            putBoolean(Settings.PREF_FLICK_TYPING, false)
        }
        file.copyTo(libFile)
        removedUntilRestart = false
        libChanges++
        libFile.setReadOnly()
        file.delete()
        try {
            ctx.sendBroadcast(Intent(helium314.keyboard.dictionarypack.DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION))
        } catch (e: Exception) { }
        onSuccess?.invoke()
        isDownloading = false
        showDialog = false
        if (restartOnSuccess) {
            importScope.launch {
                FeedbackManager.message(ctx, R.string.gesture_lib_loaded_restarting)
                delay(3000)
                Runtime.getRuntime().exit(0)
            }
        }
    }

    fun pluginInstallDone(installed: Boolean) {
        isDownloading = false
        if (installed) {
            removeGestureLib(ctx) // one engine at a time: the plugin replaces a supplied library
            showDialog = false
            onSuccess?.invoke()
        } else {
            FeedbackManager.message(ctx, R.string.file_read_error)
        }
    }

    fun startDownload(plugin: Boolean) {
        isDownloading = true
        downloadProgress = 0f
        downloadJob = scope.launch {
            val onProgress = { percent: Int ->
                ensureActive() // stops the download after Cancel
                downloadProgress = (percent / 100f).coerceIn(0f, 1f)
            }
            val result = if (plugin) GestureLibraryDownloader.downloadLibrary(ctx, SwipeDecoder.PLUGIN_URL, onProgress)
                else GestureLibraryDownloader.downloadLibrary(ctx, onProgress = onProgress)
            result.fold(
                onSuccess = { downloadedFile ->
                    if (plugin) pluginInstallDone(SwipeDecoder.installPlugin(ctx, downloadedFile))
                    else renameToLibFileAndRestart(downloadedFile, ChecksumCalculator.checksum(downloadedFile) ?: "")
                },
                onFailure = { error ->
                    isDownloading = false
                    downloadProgress = 0f
                    val errorMsg = ctx.getString(R.string.load_gesture_library_download_failed, error.message ?: "Unknown error")
                    FeedbackManager.message(ctx, errorMsg)
                }
            )
        }
    }

    var tempFilePath: String? by rememberSaveable { mutableStateOf(null) }
    // one import button for both engines: an APK (zip) is the swipe plugin, an ELF file is a gesture library
    val launcher = importFilePicker { uri ->
        val tmpfile = File(ctx.filesDir, "tmplib")
        try {
            FileUtils.copyContentUriToNewFile(uri, ctx, tmpfile)
            val magic = tmpfile.inputStream().use { input -> ByteArray(4).also { input.read(it) } }
            when {
                magic.contentEquals(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)) -> {
                    val installed = SwipeDecoder.installPlugin(ctx, tmpfile)
                    return@importFilePicker { pluginInstallDone(installed) }
                }
                magic.contentEquals(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte())) -> {
                    val checksum = ChecksumCalculator.checksum(tmpfile) ?: ""
                    return@importFilePicker {
                        if (checksum == JniUtils.expectedDefaultChecksum()) renameToLibFileAndRestart(tmpfile, checksum)
                        else tempFilePath = tmpfile.absolutePath
                    }
                }
                else -> {
                    tmpfile.delete()
                    return@importFilePicker { FeedbackManager.message(ctx, R.string.file_read_error) }
                }
            }
        } catch (e: IOException) {
            tmpfile.delete()
            return@importFilePicker { FeedbackManager.message(ctx, R.string.file_read_error) }
        }
        return@importFilePicker {}
    }

    val pluginInstalled = SwipeDecoder.isInstalled(ctx)
    val libInstalled = isGestureLibInstalled(ctx)
    Preference(
        name = title,
        description = summary ?: stringResource(
            if (pluginInstalled || libInstalled) R.string.libraries_status_active
            else R.string.libraries_status_not_installed
        ),
        icon = icon,
        onClick = { showDialog = true }
    )

    val hasInternet = remember {
        ctx.packageManager.checkPermission(
            "android.permission.INTERNET",
            ctx.packageName
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    var latestPluginTag by remember { mutableStateOf(AppUpdatesManager.getPluginLatestVersion(ctx, "swipe")) }
    LaunchedEffect(showDialog, pluginInstalled) {
        if (!showDialog || !pluginInstalled || !hasInternet) return@LaunchedEffect
        PluginUpdateHelper.fetchLatestReleaseTag("LeanBitLab/LeanType-Swipe-Plugin")?.let { latestPluginTag = it }
    }
    // the dialog closes after an install, so its state is a key to read the new version
    val pluginVersion = remember(showDialog, pluginInstalled) {
        if (showDialog && pluginInstalled) SwipePluginLoader.version(ctx) else null
    }
    val pluginUpdate = latestPluginTag?.takeIf { tag ->
        pluginVersion?.let { AppUpdatesManager.isNewerVersion(it, tag) } == true
    }?.removePrefix("plugin-")

    @Composable
    fun EngineRow(name: String, installed: Boolean, plugin: Boolean, update: String? = null, onDelete: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (update != null) stringResource(R.string.updates_plugin_update_available, update)
                    else stringResource(if (installed) R.string.libraries_status_active else R.string.libraries_status_not_installed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (update != null) {
                Button(
                    onClick = { startDownload(plugin) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) { Text(stringResource(R.string.updates_badge_update)) }
            }
            if (installed) {
                Button(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.delete)) }
            } else {
                Button(
                    onClick = {
                        if (hasInternet) {
                            startDownload(plugin)
                        } else {
                            showDialog = false
                            val url = (if (plugin) SwipeDecoder.PLUGIN_URL else GestureLibraryDownloader.getDownloadUrl())
                                ?: "https://github.com/Helium314/HeliBoard/releases"
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                android.widget.Toast.makeText(ctx, ctx.getString(R.string.gesture_lib_open_browser_toast), android.widget.Toast.LENGTH_LONG).show()
                            } catch (_: Exception) {}
                        }
                    }
                ) { Text(stringResource(R.string.download)) }
            }
        }
    }

    if (showDialog) {
        helium314.keyboard.settings.dialogs.PreferenceDialog(
            onDismissRequest = { if (!isDownloading) showDialog = false },
            title = stringResource(R.string.load_gesture_library),
            showCloseButton = !isDownloading,
            scrollContent = true,
            buttons = {
                if (isDownloading) {
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Text(
                            text = if (downloadProgress > 0f) {
                                "${stringResource(R.string.load_gesture_library_downloading)} ${(downloadProgress * 100).toInt()}%"
                            } else {
                                stringResource(R.string.load_gesture_library_downloading)
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (downloadProgress > 0f) {
                            LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                        CancelDownloadButton {
                            downloadJob?.cancel()
                            isDownloading = false
                            downloadProgress = 0f
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            showDialog = false
                            launcher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) { Text(stringResource(R.string.button_import)) }
                }
            }
        ) {
            if (!isDownloading) Column {
                if (SwipeDecoder.available) EngineRow(stringResource(R.string.button_default), pluginInstalled, true, pluginUpdate) {
                    SwipeDecoder.uninstall(ctx)
                    showDialog = false
                    onSuccess?.invoke()
                }
                if (showLegacy) {
                    EngineRow(stringResource(R.string.gesture_engine_google), libInstalled, false) {
                        removeGestureLib(ctx)
                        onSuccess?.invoke()
                        showDialog = false
                        if (restartOnSuccess) {
                            importScope.launch {
                                FeedbackManager.message(ctx, R.string.gesture_lib_removed_restarting)
                                delay(3000)
                                Runtime.getRuntime().exit(0)
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.load_gesture_library_message, abi),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }

    val currentTempPath = tempFilePath
    if (currentTempPath != null)
        ConfirmationDialog(
            title = { Text(stringResource(R.string.backup_api_keys_warning_title)) },
            onDismissRequest = {
                File(currentTempPath).delete()
                tempFilePath = null
            },
            content = { Text(stringResource(R.string.checksum_mismatch_message, abi)) },
            onConfirmed = {
                val tempFile = File(currentTempPath)
                tempFilePath = null
                renameToLibFileAndRestart(tempFile, ChecksumCalculator.checksum(tempFile) ?: "")
            }
        )
}
