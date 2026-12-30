// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import helium314.keyboard.latin.utils.keyboardCornerRadiusPx
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isGone
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import android.graphics.Outline
import android.view.ViewOutlineProvider
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.isValidNumber
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.databinding.ClipboardSuggestionBinding
import helium314.keyboard.latin.databinding.ScreenshotSuggestionBinding
import helium314.keyboard.latin.ocr.OcrPluginLoader
import helium314.keyboard.latin.ocr.OcrPipeline
import helium314.keyboard.latin.ocr.ScreenshotHelper
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.ToolbarKey
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlin.concurrent.thread
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs

class ClipboardHistoryManager(
        private val latinIME: LatinIME
) : ClipboardManager.OnPrimaryClipChangedListener {

    private lateinit var clipboardManager: ClipboardManager
    // Cache the main-thread Handler. ClipboardHistoryManager is a
    // singleton scoped to the IME service, so a single Handler bound
    // to the main Looper is fine for the whole process. This avoids
    // allocating a fresh Handler on every postDelayed().
    private val mainHandler = Handler(Looper.getMainLooper())
    private var clipboardSuggestionView: View? = null
    private var _clipboardDao: ClipboardDao? = null
    private var clipboardDao: ClipboardDao?
        get() {
            if (_clipboardDao == null || _clipboardDao?.isClosed == true) {
                _clipboardDao = ClipboardDao.getInstance(latinIME)
            }
            return _clipboardDao
        }
        set(value) {
            _clipboardDao = value
        }
    private var dontShowCurrentSuggestion: Boolean = false
    // ponytail: track last clip state to avoid resetting dismiss state on duplicate events
    private var lastPrimaryClipText: String? = null
    private var lastDismissedClipText: String? = null // only in memory, it can be a password
    private var lastPrimaryClipUri: String? = null
    private var lastPrimaryClipTimestamp: Long = 0L
    private var isListening = false

    private data class ScreenshotInfo(
        val uri: Uri,
        val fileName: String,
        val fullPath: String,
        val dateAdded: Long
    )

    @Volatile
    private var cachedScreenshotInfo: ScreenshotInfo? = null

    private var screenshotObserver: ContentObserver? = null
    private var screenshotDebounceRunnable: Runnable? = null

    private fun registerScreenshotObserver() {
        if (screenshotObserver != null) return
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.Manifest.permission.READ_MEDIA_IMAGES
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (latinIME.checkCallingOrSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        try {
            val observer = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    super.onChange(selfChange, uri)
                    if (!latinIME.isInputViewShown) return
                    if (latinIME.mSettings.current.mSuggestScreenshots) {
                        screenshotDebounceRunnable?.let { mainHandler.removeCallbacks(it) }
                        val runnable = Runnable {
                            if (!latinIME.isInputViewShown) return@Runnable
                            updateLatestScreenshotCache {
                                latinIME.tryShowClipboardSuggestion()
                            }
                        }
                        screenshotDebounceRunnable = runnable
                        mainHandler.postDelayed(runnable, 300L)
                    }
                }
            }
            screenshotObserver = observer
            latinIME.contentResolver.registerContentObserver(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
        } catch (e: Exception) {
            // Ignore observer registration failures
        }
    }

    private fun unregisterScreenshotObserver() {
        screenshotDebounceRunnable?.let {
            mainHandler.removeCallbacks(it)
            screenshotDebounceRunnable = null
        }
        try {
            screenshotObserver?.let {
                latinIME.contentResolver.unregisterContentObserver(it)
                screenshotObserver = null
            }
        } catch (e: Exception) {
            // Ignore
        }
    }

    private fun updateLatestScreenshotCache(onComplete: (() -> Unit)? = null) {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.Manifest.permission.READ_MEDIA_IMAGES
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (latinIME.checkCallingOrSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            cachedScreenshotInfo = null
            onComplete?.invoke()
            return
        }
        if (!ScreenshotHelper.isExternalStorageAvailable(latinIME)) {
            cachedScreenshotInfo = null
            onComplete?.invoke()
            return
        }

        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            val projection = mutableListOf(
                android.provider.MediaStore.Images.Media._ID,
                android.provider.MediaStore.Images.Media.DISPLAY_NAME,
                android.provider.MediaStore.Images.Media.DATE_ADDED
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                projection.add(android.provider.MediaStore.Images.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                projection.add(android.provider.MediaStore.Images.Media.DATA)
            }
            
            val sortOrder = "${android.provider.MediaStore.Images.Media.DATE_ADDED} DESC"
            
            try {
                val cursor = latinIME.contentResolver.query(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection.toTypedArray(),
                    null,
                    null,
                    sortOrder
                )
                
                cursor?.use {
                    var count = 0
                    while (it.moveToNext() && count < 10) {
                        count++
                        val dateIndex = it.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media.DATE_ADDED)
                        val dateAdded = it.getLong(dateIndex) * 1000L
                        val diff = System.currentTimeMillis() - dateAdded
                        
                        if (diff < RECENT_SCREENSHOT_TIME_MILLIS) {
                            val nameIndex = it.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media.DISPLAY_NAME)
                            val fileName = it.getString(nameIndex) ?: ""
                            
                            var fullPath = "Unknown"
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val relIndex = it.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media.RELATIVE_PATH)
                                fullPath = it.getString(relIndex) ?: ""
                            } else {
                                val dataIndex = it.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media.DATA)
                                @Suppress("DEPRECATION")
                                fullPath = it.getString(dataIndex) ?: ""
                            }

                            if (ScreenshotHelper.isScreenshot(fileName, fullPath)) {
                                val idIndex = it.getColumnIndexOrThrow(android.provider.MediaStore.Images.Media._ID)
                                val id = it.getLong(idIndex)
                                val contentUri = android.content.ContentUris.withAppendedId(
                                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
                                )
                                if (isScreenshotDeleted(contentUri)) {
                                    continue
                                }

                                if (cachedScreenshotInfo?.uri != contentUri) {
                                    dontShowCurrentSuggestion = false
                                }
                                cachedScreenshotInfo = ScreenshotInfo(contentUri, fileName, fullPath, dateAdded)
                                
                                if (latinIME.mSettings.current.mClipboardHistoryEnabled) {
                                    val cachedPath = cacheImage(contentUri)
                                    // it may have been deleted while it was copied
                                    if (cachedPath != null && !isScreenshotDeleted(contentUri)) {
                                        // its own time: this runs on every keyboard open and must not move it to the top
                                        clipboardDao?.addClip(dateAdded, false, SCREENSHOT_CLIP_TEXT, cachedPath)
                                    }
                                }

                                mainHandler.post {
                                    onComplete?.invoke()
                                    latinIME.tryShowClipboardSuggestion()
                                }
                                return@execute
                            }
                        } else {
                            break
                        }
                    }
                }
            } catch (e: IllegalArgumentException) {
                helium314.keyboard.latin.utils.Log.d("ClipboardHistoryManager", "Screenshot volume unavailable: ${e.message}")
            } catch (e: Exception) {
                helium314.keyboard.latin.utils.Log.e("ClipboardHistoryManager", "Failed to query screenshots in background", e)
            }
            cachedScreenshotInfo = null
            mainHandler.post {
                onComplete?.invoke()
            }
        }
    }

    fun stopListening() {
        try {
            if (::clipboardManager.isInitialized) {
                clipboardManager.removePrimaryClipChangedListener(this)
            }
        } catch (e: Exception) {
            // Ignore
        }
        isListening = false
    }

    /** Registers or removes the clip change listener to match the setting, which can change while the service runs. */
    private fun updateListener() {
        val enabled = latinIME.prefs().getBoolean(helium314.keyboard.latin.settings.Settings.PREF_ENABLE_CLIPBOARD_LISTENER,
            helium314.keyboard.latin.settings.Defaults.PREF_ENABLE_CLIPBOARD_LISTENER)
        if (enabled == isListening) return
        if (enabled) {
            clipboardManager.addPrimaryClipChangedListener(this)
            isListening = true
        } else {
            stopListening()
        }
    }

    fun onCreate() {
        // the system can hold on to the manager long after the listener is removed, so it must not know this service
        clipboardManager = latinIME.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        updateListener()
        clipboardDao = ClipboardDao.getInstance(latinIME)
        // versions up to 4.4.6-beta4 stored the text of a dismissed suggestion, which can be a password
        val prefs = latinIME.prefs()
        if (prefs.contains("last_dismissed_clipboard_text"))
            prefs.edit().remove("last_dismissed_clipboard_text").apply()
        // ponytail: initialize last clip state
        try {
            val clipData = clipboardManager.primaryClip
            if (clipData != null && clipData.itemCount > 0) {
                lastPrimaryClipText = clipData.getItemAt(0)?.coerceToText(latinIME)?.toString()
                lastPrimaryClipUri = clipData.getItemAt(0)?.uri?.toString()
                lastPrimaryClipTimestamp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) clipData.description.timestamp else 0L
            }
        } catch (e: Exception) {
            // Ignore
        }
        if (latinIME.mSettings.current.mClipboardHistoryEnabled)
            ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute { fetchPrimaryClip() }
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute { cleanUpImageCache() }
    }

    fun onStartInputView() {
        updateListener()
        clearExpiredPrimaryClip()
        val prefs = latinIME.prefs()
        val lastDismissed = prefs.getString("last_dismissed_screenshot_uri", "")
        if (cachedScreenshotInfo != null && cachedScreenshotInfo?.uri?.toString() != lastDismissed) {
            dontShowCurrentSuggestion = false
        }
        val clipData = try {
            clipboardManager.primaryClip
        } catch (e: Exception) {
            null
        }
        val currentText = if (clipData != null && clipData.itemCount > 0) {
            clipData.getItemAt(0)?.coerceToText(latinIME)?.toString()
        } else {
            null
        }
        if (!currentText.isNullOrEmpty() && currentText != lastDismissedClipText && currentText != lastPrimaryClipText) {
            dontShowCurrentSuggestion = false
        }
        if (latinIME.mSettings.current.mSuggestScreenshots) {
            registerScreenshotObserver()
            updateLatestScreenshotCache()
        } else {
            unregisterScreenshotObserver()
        }
    }

    fun onFinishInputView() {
        unregisterScreenshotObserver()
        mainHandler.removeCallbacksAndMessages(null)
    }

    fun onWindowHidden() {
        unregisterScreenshotObserver()
        mainHandler.removeCallbacksAndMessages(null)
    }

    // images live in filesDir: cache cleaners wipe cacheDir and would blank pinned images (#1094); cacheDir is the old location
    private fun cleanUpImageCache() {
        try {
            val validUris = (clipboardDao?.getClips() ?: return).mapNotNull { it.imageUri }.toSet()
            for (base in listOf(latinIME.filesDir, latinIME.cacheDir)) {
                java.io.File(base, "clipboard_images").listFiles()?.forEach { file ->
                    // a young temp file is still being written
                    val inProgress = file.name.endsWith(".tmp") && System.currentTimeMillis() - file.lastModified() < 60_000
                    if (!inProgress && !validUris.contains(file.absolutePath)) file.delete()
                }
            }
        } catch (e: Exception) {
            helium314.keyboard.latin.utils.Log.e("ClipboardHistoryManager", "Failed to clean up image cache: " + e.message)
        }
    }

    fun onDestroy() {
        unregisterScreenshotObserver()
        stopListening()
        mainHandler.removeCallbacksAndMessages(null)
        ClipboardDao.closeInstance()
    }

    override fun onPrimaryClipChanged() {
        mainHandler.post { latinIME.keyboardSwitcher.suggestionStripView?.updateClipboardKeysDimmed() }
        // Read clipboard content if history or suggestion setting is enabled
        if (latinIME.mSettings.current.mClipboardHistoryEnabled || latinIME.mSettings.current.mSuggestClipboardContent) {
            // ponytail: ignore duplicate events where clipboard contents didn't actually change
            val clipData = try {
                clipboardManager.primaryClip
            } catch (e: Exception) {
                helium314.keyboard.latin.utils.Log.w("ClipboardHistoryManager", "can't read clip on change: ${e.message}")
                null
            }
            // some systems deny clipboard access while the keyboard is hidden, then such clips can't be added to history (#911)
            if (clipData == null)
                helium314.keyboard.latin.utils.Log.w("ClipboardHistoryManager", "clip changed, but no readable clip")
            val currentText = if (clipData != null && clipData.itemCount > 0) {
                clipData.getItemAt(0)?.coerceToText(latinIME)?.toString()
            } else {
                null
            }
            val currentUri = if (clipData != null && clipData.itemCount > 0) {
                clipData.getItemAt(0)?.uri?.toString()
            } else {
                null
            }
            val currentTimestamp = if (clipData != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                clipData.description.timestamp
            } else {
                0L
            }

            val hasChanged = currentText != lastPrimaryClipText
                    || currentUri != lastPrimaryClipUri
                    || (currentTimestamp != 0L && currentTimestamp != lastPrimaryClipTimestamp)

            if (hasChanged) {
                lastPrimaryClipText = currentText
                lastPrimaryClipUri = currentUri
                lastPrimaryClipTimestamp = currentTimestamp
                dontShowCurrentSuggestion = false
                lastDismissedClipText = null

                // Immediately update suggestion strip on UI thread without waiting for background DB I/O
                mainHandler.post {
                    if (latinIME.isInputViewShown) {
                        latinIME.tryShowClipboardSuggestion()
                    }
                }

                mainHandler.post { if (latinIME.isInputViewShown) clearExpiredPrimaryClip() }
                if (latinIME.mSettings.current.mClipboardHistoryEnabled) {
                    ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
                        fetchPrimaryClip()
                    }
                }
            }
        }
    }

    private fun fetchPrimaryClip() {
        val clipData = try {
            clipboardManager.primaryClip
        } catch (e: Exception) {
            null
        }
        
        if (clipData == null || clipData.itemCount == 0) return
        
        var hasText = clipData.description?.hasMimeType("text/*") == true || clipData.description?.hasMimeType("text/plain") == true || clipData.description?.hasMimeType("text/html") == true
        var hasImage = clipData.description?.hasMimeType("image/*") == true
        
        if (!hasImage && clipData.itemCount > 0) {
            val uri = clipData.getItemAt(0)?.uri
            if (uri != null) {
                val type = latinIME.contentResolver.getType(uri)
                if (type?.startsWith("image/") == true) {
                    hasImage = true
                }
            }
        }
        
        if (!hasText && !hasImage) return
        
        clipData.getItemAt(0)?.let { clipItem ->
            val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)
            var content = ""
            var imageUri: String? = null
            
            if (hasImage && clipItem.uri != null) {
                // Determine mime type and copy to local cache
                imageUri = cacheImage(clipItem.uri, uriReused = true)
                if (imageUri != null) {
                    content = "[Image]"
                }
            }
            if (hasText && imageUri == null) {
                content = clipItem.coerceToText(latinIME)?.toString() ?: ""
            }
            
            if (TextUtils.isEmpty(content) && imageUri == null) return
            // passwords (marked as sensitive by the copying app) and one-time codes are not kept in the history
            if (latinIME.mSettings.current.mClipboardSkipSensitive && imageUri == null
                && isSensitiveForHistory(clipData.description, content)) return
            clipboardDao?.addClip(timeStamp, false, content, imageUri)
        }
    }

    /** Copies the image to the app files. [uriReused]: apps can copy another image with the same uri, so its content is compared. */
    private fun cacheImage(uri: android.net.Uri, uriReused: Boolean = false): String? {
        var original: java.io.File? = null
        var compressed: java.io.File? = null
        try {
            val cacheDir = java.io.File(latinIME.filesDir, "clipboard_images")
            if (!cacheDir.exists()) cacheDir.mkdirs()
            
            val compress = latinIME.mSettings.current.mCompressScreenshots
            val name = "img_${md5(uri)}"
            val suffix = if (compress) "_compressed" else ""
            var file = java.io.File(cacheDir, "$name$suffix.jpg")
            if (!uriReused && file.exists() && file.length() > 0) {
                return file.absolutePath
            }
            // unique, as two copies of one image can run at once
            original = java.io.File.createTempFile(name, ".tmp", cacheDir)
            val digest = java.security.MessageDigest.getInstance("MD5")
            java.security.DigestInputStream(latinIME.contentResolver.openInputStream(uri) ?: return null, digest).use { input ->
                original.outputStream().use { input.copyTo(it) }
            }
            if (original.length() == 0L) return null
            if (uriReused) {
                file = java.io.File(cacheDir, "${name}_${digest.digest().joinToString("") { "%02x".format(it) }}$suffix.jpg")
                if (file.exists() && file.length() > 0) return file.absolutePath
            }
            if (!compress) return file.absolutePath.takeIf { original.renameTo(file) }

            val options = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            android.graphics.BitmapFactory.decodeFile(original.path, options)
            val reqWidth = 1024
            val reqHeight = 1024
            var inSampleSize = 1
            if (options.outHeight > reqHeight || options.outWidth > reqWidth) {
                val halfHeight = options.outHeight / 2
                val halfWidth = options.outWidth / 2
                while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                    inSampleSize *= 2
                }
            }

            val decodeOptions = android.graphics.BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
            }
            val bitmap = android.graphics.BitmapFactory.decodeFile(original.path, decodeOptions) ?: return null
            compressed = java.io.File.createTempFile(name, ".tmp", cacheDir)
            val written = compressed.outputStream().use { output ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, output)
            }
            bitmap.recycle()
            return file.absolutePath.takeIf { written && compressed.renameTo(file) }
        } catch (e: Exception) {
            return null
        } finally { // nothing is left to delete after a rename
            original?.delete()
            compressed?.delete()
        }
    }

    fun toggleClipPinned(id: Long) {
        clipboardDao?.togglePinned(id)
    }

    fun clearHistory() {
        val (pinned, removed) = clipboardDao?.getClips().orEmpty().partition { it.isPinned }
        // or the next keyboard open would add the recent ones again
        val screenshots = removed.filter { it.text == SCREENSHOT_CLIP_TEXT }.mapNotNullTo(mutableSetOf()) { it.imageUri }
        cachedScreenshotInfo?.uri?.let { uri ->
            if (pinned.none { it.imageUri?.contains(cachedImageName(uri)) == true }) screenshots.add(uri.toString())
        }
        if (screenshots.isNotEmpty())
            latinIME.prefs().edit().putStringSet("deleted_screenshot_uris", deletedScreenshots() + screenshots).apply()
        clipboardDao?.clearNonPinned()
        cachedScreenshotInfo = null
        ClipboardManagerCompat.clearPrimaryClip(clipboardManager)
        removeClipboardSuggestion()
    }

    private fun deletedScreenshots(): Set<String> =
        latinIME.prefs().getStringSet("deleted_screenshot_uris", emptySet()).orEmpty()
            .filterTo(mutableSetOf()) { it.startsWith("content://") || it.contains("clipboard_images") }

    // the set has the uri, or the path of the cached image if it was deleted in the history
    private fun isScreenshotDeleted(uri: android.net.Uri): Boolean {
        val name = cachedImageName(uri)
        return deletedScreenshots().any { it == uri.toString() || it.contains(name) }
    }

    /** Start of the file name of a cached image, which is named after the [uri] it was copied from */
    private fun cachedImageName(uri: android.net.Uri) = "img_${md5(uri)}"

    private fun markScreenshotDeleted(imageUri: String) {
        val prefs = latinIME.prefs()
        val rawDeletedSet = prefs.getStringSet("deleted_screenshot_uris", emptySet()) ?: emptySet()
        val deletedSet = rawDeletedSet.filter { it.startsWith("content://") || it.contains("clipboard_images") }.toMutableSet()
        deletedSet.add(imageUri)
        val curCached = cachedScreenshotInfo
        if (curCached != null) {
            val md = java.security.MessageDigest.getInstance("MD5")
            val hash = md.digest(curCached.uri.toString().toByteArray()).joinToString("") { "%02x".format(it) }
            if (imageUri.contains(hash) || curCached.fullPath == imageUri || curCached.uri.toString() == imageUri) {
                deletedSet.add(curCached.uri.toString())
                prefs.edit().putString("last_dismissed_screenshot_uri", curCached.uri.toString()).apply()
                cachedScreenshotInfo = null
            }
        }
        prefs.edit().putStringSet("deleted_screenshot_uris", deletedSet).apply()
    }

    fun canRemove(index: Int) = clipboardDao?.isPinned(index) == false

    fun removeEntry(index: Int): ClipboardHistoryEntry? {
        if (!canRemove(index)) return null
        val entry = clipboardDao?.deleteClipAt(index)
        if (entry != null) {
            if (entry.imageUri != null) {
                markScreenshotDeleted(entry.imageUri)
            }
            clearPrimaryClipIfDeleted(entry)
        }
        return entry
    }

    fun deleteEntryById(id: Long): ClipboardHistoryEntry? {
        val entry = clipboardDao?.deleteClipById(id) ?: return null
        if (entry.imageUri != null) {
            markScreenshotDeleted(entry.imageUri)
        }
        clearPrimaryClipIfDeleted(entry)
        return entry
    }

    private fun clearPrimaryClipIfDeleted(entry: ClipboardHistoryEntry) {
        try {
            if (isPrimaryClip(entry)) ClipboardManagerCompat.clearPrimaryClip(clipboardManager)
        } catch (_: Exception) {
            // the system may deny reading the clipboard, then there is nothing to compare
        }
    }

    private fun isPrimaryClip(entry: ClipboardHistoryEntry): Boolean {
        val uri = clipboardManager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        // a cached image is named after the uri it was copied from
        val isImage = uri != null && entry.imageUri?.contains("img_${md5(uri)}") == true
        return isImage || retrieveClipboardContent().toString() == entry.text
    }

    private val clearExpiredRunnable = Runnable { clearExpiredPrimaryClip() }

    /**
     * Android keeps the last copied clip, so it can be pasted after it is gone from the history (#1272).
     * Checked when the keyboard opens and, while it stays open, when the clip expires.
     */
    private fun clearExpiredPrimaryClip() {
        mainHandler.removeCallbacks(clearExpiredRunnable)
        val settings = latinIME.mSettings.current
        val retentionMinutes = settings.mClipboardHistoryRetentionTime
        if (!settings.mClipboardHistoryEnabled || retentionMinutes == 121L) return // 121 is no limit
        // the default limit is for the history only: users who never chose one would lose what they copied
        if (!latinIME.prefs().contains(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return // the clip has no copy time
        try {
            val copied = clipboardManager.primaryClipDescription?.timestamp ?: return
            if (copied <= 0L) return
            val remaining = copied + retentionMinutes * 60 * 1000L - System.currentTimeMillis()
            if (remaining > 0) {
                mainHandler.postDelayed(clearExpiredRunnable, remaining)
                return
            }
            // pinned clips do not expire
            if (clipboardDao?.getClips()?.any { it.isPinned && isPrimaryClip(it) } == true) return
            ClipboardManagerCompat.clearPrimaryClip(clipboardManager)
            if (clipboardSuggestionView?.isShown == true) removeClipboardSuggestion()
        } catch (e: Exception) {
            // some systems deny access to the clipboard
            helium314.keyboard.latin.utils.Log.w("ClipboardHistoryManager", "can't check the age of the clip: ${e.message}")
        }
    }

    private fun md5(uri: android.net.Uri) = java.security.MessageDigest.getInstance("MD5")
        .digest(uri.toString().toByteArray()).joinToString("") { "%02x".format(it) }

    fun deleteEntries(ids: Collection<Long>): List<ClipboardHistoryEntry> {
        return ids.mapNotNull { deleteEntryById(it) }
    }

    fun setClipsPinned(ids: Collection<Long>, pinned: Boolean) {
        ids.forEach { clipboardDao?.setPinned(it, pinned) }
        sortHistoryEntries()
    }

    fun restoreEntry(entry: ClipboardHistoryEntry) {
        clipboardDao?.restoreClip(entry)
    }

    fun updateClipText(id: Long, newText: String) {
        clipboardDao?.updateClipText(id, newText)
    }

    fun sortHistoryEntries() {
        clipboardDao?.sort()
    }

    // We do not want to update history while user is visualizing it, so we check retention only
    // when history is about to be shown
    fun prepareClipboardHistory() = clipboardDao?.clearOldClips(true)

    fun getHistorySize() = clipboardDao?.count() ?: 0

    fun getClips() = clipboardDao?.getClips() ?: emptyList()

    fun getHistoryEntry(position: Int) = clipboardDao?.getAt(position)

    fun getHistoryEntryContent(id: Long) = clipboardDao?.get(id)

    fun setHistoryChangeListener(listener: ClipboardDao.Listener?) {
        clipboardDao?.listener = listener
    }

    fun retrieveClipboardContent(): CharSequence {
        val clipData = clipboardManager.primaryClip ?: return ""
        if (clipData.itemCount == 0) return ""
        return clipData.getItemAt(0)?.coerceToText(latinIME) ?: ""
    }

    /** Clip marked as sensitive (e.g. by password managers), or a one-time code (4 to 8 digits) */
    private fun isSensitiveForHistory(description: android.content.ClipDescription?, content: String): Boolean =
        ClipboardManagerCompat.getClipSensitivity(description) == true || isOneTimeCode(content)

    private fun isClipSensitive(inputType: Int): Boolean {
        ClipboardManagerCompat.getClipSensitivity(clipboardManager.primaryClip?.description)?.let { return it }
        return InputTypeUtils.isPasswordInputType(inputType)
    }

    fun getClipboardSuggestionView(editorInfo: EditorInfo?, parent: ViewGroup?): View? {
        clipboardSuggestionView = null
        if (dontShowCurrentSuggestion) return null
        if (parent == null) return null

        val suggestScreenshot = latinIME.mSettings.current.mSuggestScreenshots
        val suggestText = latinIME.mSettings.current.mSuggestClipboardContent

        // Check text clip availability and timestamp
        val inputType = editorInfo?.inputType ?: InputType.TYPE_NULL
        var textClipContent: CharSequence? = null
        var textClipTimestamp: Long = 0L
        if (suggestText) {
            val clipData = try {
                clipboardManager.primaryClip
            } catch (e: Exception) {
                null // the system may deny reading the clipboard
            }
            if (clipData != null && clipData.itemCount > 0 && clipData.description?.hasMimeType("text/*") != false) {
                val clipItem = clipData.getItemAt(0)
                val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)
                if (System.currentTimeMillis() - timeStamp <= RECENT_TIME_MILLIS) {
                    val content = clipItem?.coerceToText(latinIME)
                    val numberOk = !InputTypeUtils.isNumberInputType(inputType) || content?.isValidNumber() == true
                    if (!TextUtils.isEmpty(content) && content.toString() != lastDismissedClipText && numberOk) {
                        textClipContent = content
                        textClipTimestamp = timeStamp
                    }
                }
            }
        }

        // Check screenshot availability and timestamp
        var screenshotTimestamp: Long = 0L
        if (suggestScreenshot) {
            val screenshotInfo = cachedScreenshotInfo
            if (screenshotInfo != null) {
                val prefs = latinIME.prefs()
                val lastDismissedScreenshotUri = prefs.getString("last_dismissed_screenshot_uri", "")
                val rawDeletedSet = prefs.getStringSet("deleted_screenshot_uris", emptySet()) ?: emptySet()
                val isDismissed = screenshotInfo.uri.toString() == lastDismissedScreenshotUri ||
                    rawDeletedSet.contains(screenshotInfo.uri.toString()) ||
                    rawDeletedSet.contains(screenshotInfo.fullPath)
                val diff = System.currentTimeMillis() - screenshotInfo.dateAdded
                if (diff < RECENT_SCREENSHOT_TIME_MILLIS && !isDismissed) {
                    screenshotTimestamp = screenshotInfo.dateAdded
                }
            }
        }

        // Prioritize newest: if screenshot is newer than text, try to show screenshot
        if (screenshotTimestamp > 0L && (textClipContent == null || screenshotTimestamp >= textClipTimestamp)) {
            val screenshotView = getScreenshotSuggestionView(parent)
            if (screenshotView != null) {
                clipboardSuggestionView = screenshotView
                return screenshotView
            }
        }

        // Otherwise show text if available
        if (textClipContent != null) {
            val view = buildTextClipboardSuggestionView(textClipContent, inputType, parent)
            clipboardSuggestionView = view
            return view
        }

        // Fallback to screenshot if text is not available
        if (suggestScreenshot) {
            val screenshotView = getScreenshotSuggestionView(parent)
            if (screenshotView != null) {
                clipboardSuggestionView = screenshotView
                return screenshotView
            }
        }

        return null
    }

    private fun buildTextClipboardSuggestionView(content: CharSequence, inputType: Int, parent: ViewGroup): View {
        val binding = ClipboardSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false)
        val textView = binding.clipboardSuggestionText
        latinIME.mSettings.getCustomTypeface()?.let { textView.typeface = it }
        textView.text = (if (isClipSensitive(inputType)) "*".repeat(content.length) else content)
            .take(200) // truncate displayed text for performance reasons
        textView.setOnClickListener {
            dontShowCurrentSuggestion = true
            latinIME.onTextInput(content.toString())
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            // not only hide the view: this also removes the external suggestion from the strip and brings the toolbar back
            removeClipboardSuggestion()
        }
        val closeButton = binding.clipboardSuggestionClose
        closeButton.setImageDrawable(latinIME.mKeyboardSwitcher.keyboard?.mIconsSet?.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
        closeButton.setOnClickListener {
            lastDismissedClipText = content.toString()
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
            removeClipboardSuggestion()
        }

        val colors = latinIME.mSettings.current.mColors
        textView.setTextColor(colors.get(ColorType.KEY_TEXT))
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)

        return binding.root
    }

    private fun getScreenshotSuggestionView(parent: ViewGroup?): View? {
        if (parent == null || dontShowCurrentSuggestion) return null
        
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.Manifest.permission.READ_MEDIA_IMAGES
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (latinIME.checkCallingOrSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return null
        }

        val screenshotInfo = cachedScreenshotInfo
        if (screenshotInfo == null) {
            updateLatestScreenshotCache()
            return null
        }

        val prefs = latinIME.prefs()
        val lastDismissedScreenshotUri = prefs.getString("last_dismissed_screenshot_uri", "")
        if (screenshotInfo.uri.toString() == lastDismissedScreenshotUri) return null

        val rawDeletedSet = prefs.getStringSet("deleted_screenshot_uris", emptySet()) ?: emptySet()
        if (rawDeletedSet.contains(screenshotInfo.uri.toString()) || rawDeletedSet.contains(screenshotInfo.fullPath)) {
            cachedScreenshotInfo = null
            return null
        }

        val diff = System.currentTimeMillis() - screenshotInfo.dateAdded
        if (diff >= RECENT_SCREENSHOT_TIME_MILLIS) {
            cachedScreenshotInfo = null
            return null
        }

        val contentUri = screenshotInfo.uri
        val ocrEnabled = OcrPluginLoader.hasPlugin(latinIME) && latinIME.prefs().getBoolean(OcrPluginLoader.PREF_OCR_SUGGEST_SCREENSHOT_TEXT, true)
        val binding = ScreenshotSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false)
        val pasteButton = binding.screenshotPasteButton
        val thumbnailImage = binding.screenshotThumbnailImage
        val extractButton = binding.screenshotExtractTextButton
        val closeButton = binding.screenshotSuggestionClose

        val cornerRadius = keyboardCornerRadiusPx(latinIME.resources)
        pasteButton.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
            }
        }
        pasteButton.clipToOutline = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val thumb = latinIME.contentResolver.loadThumbnail(contentUri, android.util.Size(160, 160), null)
                thumbnailImage.setImageBitmap(thumb)
            } catch (e: Exception) {
                val clipIcon = latinIME.mKeyboardSwitcher.keyboard?.mIconsSet?.getIconDrawable(ToolbarKey.PASTE.name.lowercase())
                thumbnailImage.setImageDrawable(clipIcon)
            }
        }

        if (ocrEnabled) {
            extractButton.visibility = View.VISIBLE
            extractButton.setImageResource(R.drawable.ic_ocr_extract)

            extractButton.setOnClickListener {
                dontShowCurrentSuggestion = true
                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
                binding.root.isGone = true

                ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
                    val bitmap = ScreenshotHelper.loadScaledBitmap(latinIME, contentUri)
                    if (bitmap != null) {
                        OcrPipeline(latinIME).processImage(
                            bitmap = bitmap,
                            onSuccess = { lines ->
                                latinIME.mKeyboardSwitcher.showOcrResult(lines)
                            },
                            onError = { err ->
                                Toast.makeText(latinIME, err, Toast.LENGTH_SHORT).show()
                            }
                        )
                    } else {
                        mainHandler.post {
                            Toast.makeText(latinIME, R.string.ocr_screenshot_load_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        } else {
            extractButton.visibility = View.GONE
        }

        pasteButton.setOnClickListener {
            val prefs = latinIME.prefs()
            val rawDeletedSet = prefs.getStringSet("deleted_screenshot_uris", emptySet()) ?: emptySet()
            val deletedSet = rawDeletedSet.filter { it.startsWith("content://") || it.contains("clipboard_images") }.toMutableSet()
            deletedSet.add(contentUri.toString())
            prefs.edit().putStringSet("deleted_screenshot_uris", deletedSet)
                .putString("last_dismissed_screenshot_uri", contentUri.toString()).apply()
            cachedScreenshotInfo = null
            dontShowCurrentSuggestion = true
            pasteScreenshot(contentUri)
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
            removeClipboardSuggestion()
        }

        val closeDrawable = latinIME.mKeyboardSwitcher.keyboard?.mIconsSet?.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase())
            ?: androidx.core.content.ContextCompat.getDrawable(latinIME, R.drawable.ic_close)
        closeButton.setImageDrawable(closeDrawable)
        closeButton.setOnClickListener { 
            val prefs = latinIME.prefs()
            val rawDeletedSet = prefs.getStringSet("deleted_screenshot_uris", emptySet()) ?: emptySet()
            val deletedSet = rawDeletedSet.filter { it.startsWith("content://") || it.contains("clipboard_images") }.toMutableSet()
            deletedSet.add(contentUri.toString())
            prefs.edit().putStringSet("deleted_screenshot_uris", deletedSet)
                .putString("last_dismissed_screenshot_uri", contentUri.toString()).apply()
            cachedScreenshotInfo = null
            dontShowCurrentSuggestion = true
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
            removeClipboardSuggestion() 
        }

        val colors = latinIME.mSettings.current.mColors
        colors.setColor(extractButton, ColorType.REMOVE_SUGGESTION_ICON)
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)

        return binding.root
    }

    private fun pasteScreenshot(uri: android.net.Uri) {
        if (!latinIME.mSettings.current.mCompressScreenshots) {
            latinIME.onImageSelected(uri.toString())
            return
        }
        val editorInfo = latinIME.currentInputEditorInfo
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            val image = cacheImage(uri) ?: uri.toString()
            mainHandler.post {
                // not if the user moved to another field in the meantime
                if (latinIME.currentInputEditorInfo === editorInfo) latinIME.onImageSelected(image)
            }
        }
    }

    private fun removeClipboardSuggestion() {
        dontShowCurrentSuggestion = true
        clipboardSuggestionView?.isGone = true
        clipboardSuggestionView = null
        latinIME.removeExternalSuggestions()
    }

    companion object {
        private const val SCREENSHOT_CLIP_TEXT = "[Screenshot]"
        const val RECENT_TIME_MILLIS = 1 * 60 * 1000L // 1 minute (for clipboard suggestions)
        const val RECENT_SCREENSHOT_TIME_MILLIS = 5 * 60 * 1000L // 5 minutes
        private val ONE_TIME_CODE = Regex("\\d{4,8}")
        fun isOneTimeCode(text: String) = ONE_TIME_CODE.matches(text.trim())
    }

}
