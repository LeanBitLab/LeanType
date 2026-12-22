// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.settings.ImportingDialog
import kotlinx.coroutines.ensureActive
import helium314.keyboard.settings.dialogs.CancelDownloadButton
import kotlinx.coroutines.Job
import android.net.Uri
import helium314.keyboard.latin.BuildConfig
import android.content.Intent
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.core.content.edit
import helium314.keyboard.compat.contentLengthLongCompat
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.latin.utils.getActivity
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
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.settings.FeedbackManager
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.filePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun LoadEmojiLibPreference(
    title: String,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    onSuccess: (() -> Unit)? = null,
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    
    val locale = RichInputMethodManager.getInstance().currentSubtype.locale
    val lang = locale.language
    val dictName = "emoji_$lang.dict"
    val cachePath = DictionaryInfoUtils.getCacheDirectoryForLocale(locale, ctx)
    val libFile = File(cachePath, dictName)
    val isInstalled = libFile.exists()

    fun refreshAndLoad() {
        helium314.keyboard.keyboard.emoji.EmojiPalettesView.closeDictionaryFacilitator()
        ctx.protectedPrefs().edit { putLong("emoji_lib_last_update", System.currentTimeMillis()) }
        onSuccess?.invoke()
        (ctx.getActivity() as? helium314.keyboard.settings.SettingsActivity)?.let {
            it.prefChanged.value = it.prefChanged.value + 1
        }
    }

    fun startDownload() {
        // no internet permission in offline: the browser downloads, "Load from file" imports
        if (BuildConfig.FLAVOR == "offline") {
            showDialog = false
            val url = "${Links.DICTIONARY_URL}${Links.DICTIONARY_DOWNLOAD_SUFFIX}${Links.DICTIONARY_EMOJI_CLDR_SUFFIX}$dictName"
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            FeedbackManager.message(ctx, R.string.downloading_in_browser_import)
            return
        }
        isDownloading = true
        downloadProgress = 0f
        downloadJob = scope.launch(Dispatchers.IO) {
            try {
                val urlStr = "${Links.DICTIONARY_URL}${Links.DICTIONARY_DOWNLOAD_SUFFIX}${Links.DICTIONARY_EMOJI_CLDR_SUFFIX}$dictName"
                val url = URL(urlStr)
                val conn = url.openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", Links.USER_AGENT)
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.instanceFollowRedirects = true
                conn.connect()

                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("Server returned HTTP ${conn.responseCode}")
                }

                if (cachePath != null) {
                    val targetFile = File(cachePath, dictName)
                    val contentLength = conn.contentLengthLongCompat().takeIf { it > 0 } ?: conn.contentLength.toLong()
                    writeViaTempFile(targetFile, File(ctx.filesDir, TMP_NAME)) { tmpFile ->
                        conn.inputStream.use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                FileUtils.copyStreamWithProgress(input, output, contentLength) {
                                    ensureActive() // stops the download after Cancel
                                    downloadProgress = it
                                }
                            }
                        }
                        // a dropped connection can end the stream without an error
                        if (contentLength > 0 && tmpFile.length() != contentLength) throw IOException("Incomplete download")
                    }
                    downloadJob = null // downloaded, too late to cancel
                    ctx.protectedPrefs().edit {
                        putString("pref_dict_download_link_emoji_${locale}", urlStr)
                        putString("pref_dict_download_link_emoji_${locale.toLanguageTag()}", urlStr)
                    }
                    withContext(Dispatchers.Main) {
                        FeedbackManager.message(ctx, R.string.emoji_dict_loaded_success)
                        isDownloading = false
                        showDialog = false
                        refreshAndLoad()
                    }
                } else {
                    throw IOException("Cache path is null")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isDownloading = false
                    Toast.makeText(ctx, ctx.getString(R.string.emoji_dict_download_failed), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }


    var importing by remember { mutableStateOf(false) }
    if (importing) ImportingDialog()
    val launcher = filePicker { uri ->
        if (cachePath != null) scope.launch {
            importing = true
            try {
                withContext(Dispatchers.IO) { // the file can be large, or come from a cloud provider
                    writeViaTempFile(File(cachePath, dictName), File.createTempFile(TMP_NAME, null, ctx.filesDir)) {
                        FileUtils.copyContentUriToNewFile(uri, ctx, it)
                    }
                }
                FeedbackManager.message(ctx, ctx.getString(R.string.emoji_dict_loaded_success))
                showDialog = false
                refreshAndLoad()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // a provider can also throw SecurityException and others
                Toast.makeText(ctx, ctx.getString(R.string.emoji_dict_load_failed), Toast.LENGTH_SHORT).show()
            } finally {
                importing = false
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
        helium314.keyboard.settings.dialogs.PreferenceDialog(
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
                        Button(
                            onClick = { startDownload() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.download))
                        }
                        OutlinedButton(
                            onClick = {
                                showDialog = false
                                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("application/octet-stream")
                                launcher.launch(intent)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.button_import))
                        }
                        if (isInstalled) {
                            Button(
                                onClick = {
                                    libFile.delete()
                                    showDialog = false
                                    refreshAndLoad()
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
            Text(stringResource(R.string.emoji_dict_download_desc, lang))
        }
    }
}

private const val TMP_NAME = "tmp_emoji_dict"

/** Replaces [target] only if [write] fills [tmp] completely, so a failure keeps the old file or none */
internal fun writeViaTempFile(target: File, tmp: File, write: (File) -> Unit) {
    try {
        write(tmp)
        if (!tmp.renameTo(target)) throw IOException("Could not replace ${target.name}")
    } finally {
        tmp.delete()
    }
}
