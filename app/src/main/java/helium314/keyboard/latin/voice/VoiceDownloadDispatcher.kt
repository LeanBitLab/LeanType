// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import helium314.keyboard.latin.common.Links
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import com.leanbitlab.leantype.voice.ModelImportRequest
import helium314.keyboard.compat.contentLengthLongCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NetworkUtils
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object VoiceDownloadDispatcher {
    private const val TAG = "VoiceDownloadDispatcher"

    // Observable download state for Compose UI
    val downloadingModelId = mutableStateOf<String?>(null)
    val downloadProgress = mutableFloatStateOf(0f)

    fun hasInternetPermission(context: Context): Boolean {
        return context.packageManager.checkPermission(
            "android.permission.INTERNET",
            context.packageName
        ) == PackageManager.PERMISSION_GRANTED
    }

    // not tied to the dialog, so closing it keeps the download running
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    fun start(context: Context, model: VoiceModelItem, onSuccess: () -> Unit) {
        val app = context.applicationContext
        val previous = job
        downloadingModelId.value = model.id
        job = scope.launch {
            try {
                previous?.join() // a cancelled download uses the same temp file and state until it ends
                // its own connection: the settings screen closes its one when it is left
                downloadAndInstall(app, model, VoicePluginManager(app), onSuccess) {
                    Toast.makeText(app, it, Toast.LENGTH_LONG).show()
                }
            } finally {
                if (job === coroutineContext[Job]) downloadingModelId.value = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    private suspend fun downloadAndInstall(
        context: Context,
        model: VoiceModelItem,
        pluginManager: VoicePluginManager,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        // before the download: without the plugin the model cannot be imported
        if (!pluginManager.bindIfNeeded()) {
            withContext(Dispatchers.Main) {
                onError(pluginManager.bindError)
            }
            return@withContext
        }

        if (!hasInternetPermission(context)) {
            withContext(Dispatchers.Main) {
                fallbackToBrowser(context, model)
            }
            return@withContext
        }

        if (!NetworkUtils.isNetworkAvailable(context)) {
            withContext(Dispatchers.Main) {
                onError(context.getString(R.string.voice_no_internet_warning))
            }
            return@withContext
        }

        withContext(Dispatchers.Main) {
            downloadingModelId.value = model.id
            downloadProgress.floatValue = 0f
        }

        val cacheDir = File(context.cacheDir, "models")
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val tempFile = File(cacheDir, "download_${model.id}.bin")
        if (tempFile.exists()) tempFile.delete()

        try {
            Log.i(TAG, "Starting in-app download for ${model.displayName} from ${model.downloadUrl}")
            var currentUrl = URL(model.downloadUrl)
            var conn = currentUrl.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", Links.USER_AGENT)
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.connect()

            var redirectCount = 0
            while ((conn.responseCode == HttpURLConnection.HTTP_MOVED_PERM ||
                        conn.responseCode == HttpURLConnection.HTTP_MOVED_TEMP ||
                        conn.responseCode == 307 || conn.responseCode == 308) && redirectCount < 8) {
                val location = conn.getHeaderField("Location") ?: break
                currentUrl = URL(currentUrl, location) // the header may be relative
                conn.disconnect()
                conn = currentUrl.openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", Links.USER_AGENT)
                conn.connectTimeout = 15000
                conn.readTimeout = 60000
                conn.connect()
                redirectCount++
            }

            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw Exception("Server returned HTTP ${conn.responseCode}")
            }

            val totalBytes = conn.contentLengthLongCompat()
            var downloadedBytes = 0L
            val digest = MessageDigest.getInstance("SHA-256")

            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(32768)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        digest.update(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead
                        if (totalBytes > 0L) {
                            val prog = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            ensureActive()
                            downloadProgress.floatValue = prog // read once per frame, no need to switch threads
                        }
                    }
                }
            }

            if (!checksumMatches(model.sha256, digest.digest())) {
                // the catch below deletes the file and reports the failure
                Log.e(TAG, "Checksum mismatch for ${model.id}")
                throw Exception(context.getString(R.string.download_failed))
            }

            Log.i(TAG, "Download complete (${tempFile.length()} bytes). Dispatching import to voice plugin...")

            ensureActive()
            // too late to cancel: the plugin goes on importing, so the result must still be recorded
            withContext(NonCancellable) {
                val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                pluginManager.getOrAwaitEngine()
                val slot = VoiceModelRegistry.slotOf(model, pluginManager.getInfo()?.contractVersion)
                val imported = try {
                    val request = ModelImportRequest(
                        engineType = slot,
                        language = model.language,
                        sha256 = null,
                        sizeBytes = tempFile.length(),
                        file = pfd
                    )
                    pluginManager.bindAndImport(request)
                } finally {
                    try { pfd.close() } catch (_: Exception) {}
                    try { tempFile.delete() } catch (_: Exception) {}
                }

                withContext(Dispatchers.Main) {
                    downloadingModelId.value = null
                    downloadProgress.floatValue = 0f
                    if (imported) {
                        context.prefs().edit().putString(VoiceModelRegistry.installedModelKey(slot), model.id).apply()
                        Toast.makeText(context, context.getString(R.string.voice_model_installed_success, model.displayName), Toast.LENGTH_SHORT).show()
                        onSuccess()
                    } else {
                        val msg = if (!pluginManager.isPluginInstalled()) {
                            context.getString(R.string.voice_plugin_not_installed)
                        } else {
                            pluginManager.bindError.ifEmpty { context.getString(R.string.voice_plugin_import_failed) }
                        }
                        onError(msg)
                    }
                }
            }
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Model download failed", e)
            try { tempFile.delete() } catch (_: Exception) {}
            withContext(Dispatchers.Main) {
                downloadingModelId.value = null
                downloadProgress.floatValue = 0f
                onError(e.localizedMessage ?: context.getString(R.string.download_failed))
            }
        } finally {
            // a cancelled download would otherwise keep all download buttons disabled
            downloadingModelId.value = null
            downloadProgress.floatValue = 0f
        }
    }

    /** True if [expected] (hex) is the SHA-256 [actual] */
    internal fun checksumMatches(expected: String, actual: ByteArray): Boolean =
        actual.joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)

    fun fallbackToBrowser(context: Context, model: VoiceModelItem) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(model.browserUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Toast.makeText(context, context.getString(R.string.voice_opening_browser_for, model.displayName), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch browser", e)
        }
    }
}
