// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.settings.ImportingDialog
import android.content.Intent
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.ActivityResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Checkbox
import androidx.core.content.edit
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.AppUpgrade
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ProofreadService
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.PersonalDictionaryTransfer
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.filePicker
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import helium314.keyboard.settings.FeedbackManager

@Composable
fun BackupRestorePreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var showApiKeyWarningDialog by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    var error: String? by rememberSaveable { mutableStateOf(null) }
    var selectedCategories by remember {
        mutableStateOf(
            setOf(
                BackupCategory.LAYOUTS,
                BackupCategory.THEME_APPEARANCE,
                BackupCategory.DICTIONARIES,
                BackupCategory.PERSONAL_DICTIONARY,
                BackupCategory.TEXT_EXPANDER,
                BackupCategory.TYPING_HISTORY,
                BackupCategory.CLIPBOARD,
                BackupCategory.GENERAL_SETTINGS
            )
        )
    }
    val backupLauncher = backupLauncher(selectedCategories) { error = it }
    val restoreLauncher = restoreLauncher(selectedCategories) { error = it }
    Preference(name = setting.title, onClick = { showDialog = true })
    if (showDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.backup_restore_title)) },
            content = {
                Column {
                    Text(
                        text = stringResource(R.string.backup_select_items),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    val categories = listOf(
                        BackupCategory.LAYOUTS to R.string.backup_category_layouts,
                        BackupCategory.THEME_APPEARANCE to R.string.backup_category_theme,
                        BackupCategory.DICTIONARIES to R.string.backup_category_dictionaries,
                        BackupCategory.PERSONAL_DICTIONARY to R.string.backup_category_personal_dictionary,
                        BackupCategory.TEXT_EXPANDER to R.string.backup_category_text_expander,
                        BackupCategory.TYPING_HISTORY to R.string.backup_category_typing_history,
                        BackupCategory.CLIPBOARD to R.string.backup_category_clipboard,
                        BackupCategory.API_KEYS to R.string.backup_category_api_keys,
                        BackupCategory.GENERAL_SETTINGS to R.string.backup_category_general
                    )
                    categories.forEach { (category, stringResId) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .toggleable(
                                    value = selectedCategories.contains(category),
                                    onValueChange = { checked ->
                                        if (category == BackupCategory.API_KEYS && checked) {
                                            showApiKeyWarningDialog = true
                                        } else {
                                            selectedCategories = if (checked) {
                                                selectedCategories + category
                                            } else {
                                                selectedCategories - category
                                            }
                                        }
                                    }
                                )
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = selectedCategories.contains(category),
                                onCheckedChange = null
                            )
                            Text(
                                text = stringResource(stringResId),
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = stringResource(R.string.backup_restore_message))
                }
            },
            confirmButtonText = stringResource(R.string.button_backup),
            neutralButtonText = stringResource(R.string.button_restore),
            onNeutral = {
                if (selectedCategories.isEmpty()) {
                    Toast.makeText(ctx, "Please select at least one category", Toast.LENGTH_SHORT).show()
                    return@ConfirmationDialog
                }
                showDialog = false
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip")
                restoreLauncher.launch(intent)
            },
            onConfirmed = {
                if (selectedCategories.isEmpty()) {
                    Toast.makeText(ctx, "Please select at least one category", Toast.LENGTH_SHORT).show()
                    return@ConfirmationDialog
                }
                val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Calendar.getInstance().time)
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(
                        Intent.EXTRA_TITLE,
                        ctx.getString(R.string.english_ime_name)
                            .replace(" ", "_") + "_backup_$currentDate.zip"
                    )
                    .setType("application/zip")
                backupLauncher.launch(intent)
            }
        )
    }
    if (showApiKeyWarningDialog) {
        ConfirmationDialog(
            onDismissRequest = { showApiKeyWarningDialog = false },
            title = { Text(stringResource(R.string.backup_api_keys_warning_title)) },
            content = {
                Text(text = stringResource(R.string.backup_api_keys_warning_message))
            },
            confirmButtonText = stringResource(R.string.backup_api_keys_warning_confirm),
            onConfirmed = {
                showApiKeyWarningDialog = false
                selectedCategories = selectedCategories + BackupCategory.API_KEYS
            }
        )
    }
    val currentError = error
    if (currentError != null) {
        InfoDialog(
            if (currentError.startsWith("b"))
                stringResource(R.string.backup_error, currentError.drop(1))
            else stringResource(R.string.restore_error, currentError.drop(1))
        ) { error = null }
    }
}

@Composable
private fun backupLauncher(
    selectedCategories: Set<BackupCategory>,
    onError: (String) -> Unit
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    return filePicker { uri ->
        val filesDir = ctx.filesDir ?: return@filePicker
        val filesPath = filesDir.path + File.separator
        val files = mutableListOf<File>()
        filesDir.walk().forEach { file ->
            val path = file.path.replace(filesPath, "")
            if (file.isFile && backupFilePatterns.any { path.matches(it) }) {
                val cat = getCategoryForFilePath(path)
                if (cat == null || selectedCategories.contains(cat)) {
                    files.add(file)
                }
            }
        }
        val protectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
        val protectedFiles = mutableListOf<File>()
        if (protectedFilesDir.canonicalPath != filesDir.canonicalPath) {
            val protectedFilesPath = protectedFilesDir.path + File.separator
            protectedFilesDir.walk().forEach { file ->
                val path = file.path.replace(protectedFilesPath, "")
                if (file.isFile && backupFilePatterns.any { path.matches(it) }) {
                    val cat = getCategoryForFilePath(path)
                    if (cat == null || selectedCategories.contains(cat)) {
                        protectedFiles.add(file)
                    }
                }
            }
        }
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.use { os ->
                    val zipStream = ZipOutputStream(os)
                    files.forEach {
                        FileInputStream(it).buffered().use { fileStream ->
                            zipStream.putNextEntry(ZipEntry(it.path.replace(filesPath, "")))
                            fileStream.copyTo(zipStream, 1024)
                            zipStream.closeEntry()
                        }
                    }
                    protectedFiles.forEach {
                        FileInputStream(it).buffered().use { fileStream ->
                            zipStream.putNextEntry(ZipEntry(it.path.replace(protectedFilesDir.path, "unprotected")))
                            fileStream.copyTo(zipStream, 1024)
                            zipStream.closeEntry()
                        }
                    }
                    if (selectedCategories.contains(BackupCategory.CLIPBOARD)) {
                        if (ctx.getDatabasePath(Database.NAME).exists()) {
                            val dbCopy = File.createTempFile("clipboard", ".db", ctx.cacheDir)
                            try {
                                ClipboardDao.copyDatabase(ctx, dbCopy)
                                FileInputStream(dbCopy).buffered().use { fileStream ->
                                    zipStream.putNextEntry(ZipEntry(Database.NAME))
                                    fileStream.copyTo(zipStream, 1024)
                                    zipStream.closeEntry()
                                }
                            } finally {
                                dbCopy.delete()
                            }
                        }
                    }
                    if (selectedCategories.contains(BackupCategory.PERSONAL_DICTIONARY)) {
                        // the personal dictionary is in the system user dictionary, not in the files of the app
                        val words = PersonalDictionaryTransfer.readAll(ctx)
                        if (words.isNotEmpty()) {
                            zipStream.putNextEntry(ZipEntry(PersonalDictionaryTransfer.BACKUP_ENTRY_NAME))
                            val writer = zipStream.writer(Charsets.UTF_8) // not closed, this would close the zip
                            PersonalDictionaryTransfer.write(words.asSequence(), writer)
                            writer.flush()
                            zipStream.closeEntry()
                        }
                    }
                    val proofreadService = ProofreadService(ctx)
                    // Ensure legacy non-secret AI settings are in main prefs before snapshotting them.
                    proofreadService.migrateNonSecretSettings()
                    if (selectedCategories.contains(BackupCategory.API_KEYS)) {
                        val secureSettings = proofreadService.getSecureSettings()
                        if (secureSettings.isNotEmpty()) {
                            zipStream.putNextEntry(ZipEntry(API_KEYS_FILE_NAME))
                            settingsToJsonStream(secureSettings, zipStream)
                            zipStream.closeEntry()
                        }
                    }
                    zipStream.putNextEntry(ZipEntry(CATEGORIES_FILE_NAME))
                    zipStream.write(selectedCategories.joinToString("\n") { it.name }.toByteArray())
                    zipStream.closeEntry()

                    val filteredPrefs = ctx.prefs().all.filter {
                        isInBackup(it.key, selectedCategories)
                    }
                    zipStream.putNextEntry(ZipEntry(PREFS_FILE_NAME))
                    settingsToJsonStream(filteredPrefs, zipStream)
                    zipStream.closeEntry()

                    val filteredProtectedPrefs = ctx.protectedPrefs().all.filter {
                        isInBackup(it.key, selectedCategories)
                    }
                    zipStream.putNextEntry(ZipEntry(PROTECTED_PREFS_FILE_NAME))
                    settingsToJsonStream(filteredProtectedPrefs, zipStream)
                    zipStream.closeEntry()

                    for ((entryName, prefsForBackup) in auxiliaryPrefsToBackUp(ctx)) {
                        val cat = getCategoryForFilePath(entryName)
                        if (cat == null || selectedCategories.contains(cat)) {
                            val filteredAuxPrefs = prefsForBackup.all.filter {
                                isInBackup(it.key, selectedCategories)
                            }
                            zipStream.putNextEntry(ZipEntry(entryName))
                            settingsToJsonStream(filteredAuxPrefs, zipStream)
                            zipStream.closeEntry()
                        }
                    }
                    zipStream.close()
                }
            } catch (t: Throwable) {
                Handler(Looper.getMainLooper()).post {
                    onError("b" + t.message)
                }
                Log.w("AdvancedScreen", "error during backup", t)
            }
        }
    }
}

// not in the composition: a rotation must neither hide the dialog nor allow a second restore next to the first
private var restoring by mutableStateOf(false)

/** Moves all files below [from] to the same place below [to], replacing existing ones. */
internal fun moveFilesInto(from: File, to: File) {
    from.walkTopDown().filter { it.isFile }.toList().forEach { file ->
        val target = File(to, file.relativeTo(from).path)
        target.parentFile?.mkdirs()
        if (!file.renameTo(target)) throw IOException("could not restore ${target.name}")
    }
}

/** Deletes the current files of the [replaced] categories before those of the backup are moved into place. */
internal fun deleteReplacedFiles(replaced: Set<BackupCategory>, filesDir: File, protectedFilesDir: File) {
    val dirs = listOf(filesDir, protectedFilesDir)
    fun delete(name: String) = dirs.forEach { File(it, name).deleteRecursively() }
    fun deleteStartingWith(prefix: String) = dirs.forEach { dir ->
        dir.listFiles()?.forEach { if (it.name.startsWith(prefix)) it.deleteRecursively() }
    }
    if (BackupCategory.LAYOUTS in replaced) delete("layouts")
    if (BackupCategory.DICTIONARIES in replaced) {
        delete("dicts")
        delete("blacklists")
    }
    if (BackupCategory.TEXT_EXPANDER in replaced) {
        delete("text_expander_images")
        helium314.keyboard.latin.utils.TextExpanderImageUtils.clearCache()
    }
    if (BackupCategory.TYPING_HISTORY in replaced) deleteStartingWith("UserHistoryDictionary") // directories
    if (BackupCategory.THEME_APPEARANCE in replaced) {
        delete("custom_font")
        delete("custom_emoji_font")
        deleteStartingWith("custom_background_image")
    }
}

/** Android 6 has only one storage, so its backups contain these files without the prefix for the protected one. */
internal fun belongsInProtectedStorage(category: BackupCategory?) =
    category == BackupCategory.LAYOUTS || category == BackupCategory.THEME_APPEARANCE

@Composable
private fun restoreLauncher(
    selectedCategories: Set<BackupCategory>,
    onError: (String) -> Unit
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    if (restoring) ImportingDialog()
    return filePicker { uri ->
        if (restoring) return@filePicker
        restoring = true
        val restoredDb = ctx.getDatabasePath(Database.NAME + "_restored")
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            val filesDir = ctx.filesDir
            val deviceProtectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
            // on the same storage as the final place, so moving a file there needs no space and can't stop half way
            val unpacked = File(filesDir, "restore_unpacked")
            val unpackedProtected = File(deviceProtectedFilesDir, "restore_unpacked_protected")
            try {
                // read the whole file before anything is deleted, and only replace what it contains
                val contained = ctx.getActivity()?.contentResolver?.openInputStream(uri)?.use { categoriesInBackup(it) }
                    ?: return@execute
                val replaced = selectedCategories.intersect(contained)
                // from an earlier restore that failed
                SQLiteDatabase.deleteDatabase(restoredDb) // with its journal files
                unpacked.deleteRecursively()
                unpackedProtected.deleteRecursively()

                var categories: Set<BackupCategory>? = null
                var apiKeys: Map<String, Any>? = null
                var preferenceLines: List<String>? = null
                var protectedPreferenceLines: List<String>? = null
                val auxiliaryPreferenceLines = mutableMapOf<String, List<String>>()
                val auxiliaryPrefs = auxiliaryPrefsToBackUp(ctx)
                val personalWords = mutableListOf<PersonalDictionaryTransfer.Entry>()

                // nothing is replaced in this loop: a damaged entry or a full storage leaves everything as it was
                (ctx.getActivity()?.contentResolver?.openInputStream(uri) ?: return@execute).use { inputStream ->
                    ZipInputStream(inputStream).use { zip ->
                        var entry: ZipEntry? = zip.nextEntry
                        while (entry != null) {
                            val name = entry.name
                            val isProtected = name.startsWith("unprotected${File.separator}")
                            val fileName = if (isProtected) name.substringAfter("unprotected${File.separator}") else name
                            if (backupFilePatterns.any { fileName.matches(it) }) {
                                val cat = getCategoryForFilePath(fileName)
                                if ((cat == null || selectedCategories.contains(cat))
                                    && !restoreEntryToDir(zip, if (isProtected || belongsInProtectedStorage(cat)) unpackedProtected else unpacked, fileName)
                                ) Log.w("AdvancedScreen", "skipping unsafe backup entry $fileName")
                            } else if (name == Database.NAME) {
                                if (selectedCategories.contains(BackupCategory.CLIPBOARD)) {
                                    FileUtils.copyStreamToNewFile(zip, restoredDb)
                                    Database.checkReadable(restoredDb)
                                }
                            } else if (name == API_KEYS_FILE_NAME) {
                                if (selectedCategories.contains(BackupCategory.API_KEYS))
                                    apiKeys = readJsonLinesToMap(String(zip.readBytes()).split("\n"))
                            } else if (name == PersonalDictionaryTransfer.BACKUP_ENTRY_NAME) {
                                if (selectedCategories.contains(BackupCategory.PERSONAL_DICTIONARY))
                                    personalWords.addAll(PersonalDictionaryTransfer.parse(zip.reader(Charsets.UTF_8).buffered()))
                            } else if (name == CATEGORIES_FILE_NAME) {
                                val names = String(zip.readBytes()).lines()
                                categories = BackupCategory.entries.filterTo(mutableSetOf()) { it.name in names }
                            } else if (name == PREFS_FILE_NAME) {
                                preferenceLines = String(zip.readBytes()).split("\n").also { readJsonLinesToMap(it) }
                            } else if (name == PROTECTED_PREFS_FILE_NAME) {
                                protectedPreferenceLines = String(zip.readBytes()).split("\n").also { readJsonLinesToMap(it) }
                            } else if (name in auxiliaryPrefs) {
                                val cat = getCategoryForFilePath(name)
                                if (cat == null || selectedCategories.contains(cat))
                                    auxiliaryPreferenceLines[name] = String(zip.readBytes()).split("\n").also { readJsonLinesToMap(it) }
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                }

                // the backup is complete and readable, from here on the current data is replaced
                Settings.getInstance().stopListener()
                deleteReplacedFiles(replaced, filesDir, deviceProtectedFilesDir)
                // depends on the font, determined again unless the backup has it
                if (replaced.contains(BackupCategory.THEME_APPEARANCE)) ctx.prefs().edit { remove(Settings.PREF_EMOJI_MAX_SDK) }
                moveFilesInto(unpacked, filesDir)
                moveFilesInto(unpackedProtected, deviceProtectedFilesDir)
                LayoutUtilsCustom.onLayoutFileChanged()
                // adds the words that are not in the user dictionary yet, existing words are kept
                if (personalWords.isNotEmpty()) PersonalDictionaryTransfer.insert(ctx, personalWords, skipExisting = true)
                for ((name, lines) in auxiliaryPreferenceLines) {
                    check(readJsonLinesToSettings(lines, auxiliaryPrefs.getValue(name), selectedCategories, categories)) {
                        "Could not restore preferences from $name"
                    }
                }
                restoreMainPreferencesAndApiKeys(ctx, preferenceLines, protectedPreferenceLines, selectedCategories, categories, apiKeys)
                if (restoredDb.exists()) {
                    ClipboardDao.closeInstance()
                    Database.closeInstance()
                    ctx.deleteDatabase(Database.NAME)
                    Database.copyFromDb(restoredDb, ctx)
                }
                Handler(Looper.getMainLooper()).post {
                    FeedbackManager.message(ctx, R.string.backup_restored)
                    AppUpgrade.checkVersionUpgrade(ctx)
                    if (replaced.contains(BackupCategory.THEME_APPEARANCE)) {
                        Settings.clearCachedTypeface()
                        Settings.clearCachedBackgroundImages(ctx)
                    }
                    Settings.getInstance().startListener()
                    Settings.getInstance().onSharedPreferenceChanged(ctx.prefs(), null) // was not listening, load all
                    AppUpgrade.transferOldPinnedClips(ctx)
                    SubtypeSettings.reloadEnabledSubtypes(ctx)
                    val newDictBroadcast = Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
                    ctx.getActivity()?.sendBroadcast(newDictBroadcast)
                    LayoutUtilsCustom.onLayoutFileChanged()
                    LayoutUtilsCustom.removeMissingLayouts(ctx)
                    (ctx.getActivity() as? SettingsActivity)?.prefChanged()
                    SupportedEmojis.load(ctx)
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                }
            } catch (t: Throwable) {
                Handler(Looper.getMainLooper()).post {
                    Settings.getInstance().startListener() // stopped while restoring
                    onError("r" + t.message)
                }
                Log.w("AdvancedScreen", "error during restore", t)
            } finally {
                unpacked.deleteRecursively()
                unpackedProtected.deleteRecursively()
                SQLiteDatabase.deleteDatabase(restoredDb) // with its journal files
                // after the parts of the restore that were posted above
                Handler(Looper.getMainLooper()).post { restoring = false }
            }
        }
    }
}

internal fun restoreMainPreferencesAndApiKeys(
    context: Context,
    preferenceLines: List<String>?,
    protectedPreferenceLines: List<String>?,
    selectedCategories: Set<BackupCategory>,
    categoriesOfBackup: Set<BackupCategory>?,
    apiKeys: Map<String, Any>?
) {
    val service = ProofreadService(context)
    // moves settings of older versions to the main preferences now, later it would replace the restored ones
    val aiSettings = service.getNonSecretSettings()
    restoreMainPreferences(context, preferenceLines, protectedPreferenceLines, selectedCategories, categoriesOfBackup)
    if (apiKeys != null) {
        // after the main preferences, so the AI settings that older backups have in api_keys.json only fill missing ones
        service.clearSecureSettings()
        service.restoreSecureSettings(apiKeys)
    } else {
        service.keepNonSecretSettings(aiSettings)
    }
}

internal fun restoreMainPreferences(
    context: Context,
    preferenceLines: List<String>?,
    protectedPreferenceLines: List<String>?,
    selectedCategories: Set<BackupCategory>,
    categoriesOfBackup: Set<BackupCategory>? = null
) {
    val prefs = context.prefs()
    // read both before one is replaced
    val categories = categoriesOfBackup ?: try {
        categoriesOf(preferenceLines.orEmpty()) + categoriesOf(protectedPreferenceLines.orEmpty())
    } catch (e: RuntimeException) { // malformed or cut off
        throw IllegalStateException("Could not restore preferences", e)
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || context.isDeviceProtectedStorage) {
        if (preferenceLines == null && protectedPreferenceLines == null) return
        // Both accessors use the same store. Clear once, retaining main-preference priority
        // over legacy protected values regardless of ZIP entry order.
        val combined = protectedPreferenceLines.orEmpty() + preferenceLines.orEmpty()
        check(readJsonLinesToSettings(combined, prefs, selectedCategories, categories)) {
            "Could not restore preferences"
        }
        return
    }
    if (preferenceLines != null) {
        check(readJsonLinesToSettings(preferenceLines, prefs, selectedCategories, categories)) {
            "Could not restore preferences"
        }
    }
    if (protectedPreferenceLines != null) {
        check(readJsonLinesToSettings(protectedPreferenceLines, context.protectedPrefs(), selectedCategories, categories)) {
            "Could not restore protected preferences"
        }
    }
}

@Suppress("UNCHECKED_CAST") // it is checked... but whatever (except string set, because can't check for that))
internal fun settingsToJsonStream(settings: Map<*, Any?>, out: OutputStream) {
    val booleans = settings.filter { it.key is String && it.value is Boolean } as Map<String, Boolean>
    val ints = settings.filter { it.key is String && it.value is Int } as Map<String, Int>
    val longs = settings.filter { it.key is String && it.value is Long } as Map<String, Long>
    val floats = settings.filter { it.key is String && it.value is Float } as Map<String, Float>
    val strings = settings.filter { it.key is String && it.value is String } as Map<String, String>
    val stringSets = settings.filter { it.key is String && it.value is Set<*> } as Map<String, Set<String>>
    // now write
    out.write("boolean settings\n".toByteArray())
    out.write(Json.encodeToString(booleans).toByteArray())
    out.write("\nint settings\n".toByteArray())
    out.write(Json.encodeToString(ints).toByteArray())
    out.write("\nlong settings\n".toByteArray())
    out.write(Json.encodeToString(longs).toByteArray())
    out.write("\nfloat settings\n".toByteArray())
    out.write(Json.encodeToString(floats).toByteArray())
    out.write("\nstring settings\n".toByteArray())
    out.write(Json.encodeToString(strings).toByteArray())
    out.write("\nstring set settings\n".toByteArray())
    out.write(Json.encodeToString(stringSets).toByteArray())
}

/**
 * The checksum of a gesture typing library lets the keyboard load native code from its files. The library
 * itself is not in backups, so its checksum must not come from one either.
 */
// a restore must not open the keyboard to other apps, or close it for someone who uses that
private val neverRestoredKeys = setOf(Settings.PREF_LIBRARY_CHECKSUM, Settings.PREF_AUTOMATION_BROADCASTS)

/** Whether the preference [key] is written to backups and replaced by a restore of [categories] */
private fun isInBackup(key: String, categories: Set<BackupCategory>) =
    key !in neverRestoredKeys && getCategoryForPrefKey(key) in categories

/** The categories that the settings in [lines] belong to. */
private fun categoriesOf(lines: List<String>) = readJsonLinesToMap(lines).keys.mapTo(mutableSetOf(), ::getCategoryForPrefKey)

/**
 * Replaces the settings of [selectedCategories] in [prefs]. Only settings of [categoriesOfBackup] are removed before, so
 * a backup of some categories does not reset the others. Older backups don't list them: null means those with a setting.
 */
private fun readJsonLinesToSettings(
    list: List<String>, prefs: SharedPreferences, selectedCategories: Set<BackupCategory>, categoriesOfBackup: Set<BackupCategory>?
): Boolean {
    val i = list.iterator()
    val e = prefs.edit()
    try {
        val replaced = selectedCategories.intersect(categoriesOfBackup ?: categoriesOf(list))
        prefs.all.keys.filter { isInBackup(it, replaced) }.forEach { e.remove(it) }
        while (i.hasNext()) {
            when (i.next()) {
                "boolean settings" -> Json.decodeFromString<Map<String, Boolean>>(i.next())
                    .filter { isInBackup(it.key, selectedCategories) }
                    .forEach { e.putBoolean(it.key, it.value) }
                "int settings" -> Json.decodeFromString<Map<String, Int>>(i.next())
                    .filter { isInBackup(it.key, selectedCategories) }
                    .forEach { e.putInt(it.key, it.value) }
                "long settings" -> Json.decodeFromString<Map<String, Long>>(i.next())
                    .filter { isInBackup(it.key, selectedCategories) }
                    .forEach { e.putLong(it.key, it.value) }
                "float settings" -> Json.decodeFromString<Map<String, Float>>(i.next())
                    .filter { isInBackup(it.key, selectedCategories) }
                    .forEach { e.putFloat(it.key, it.value) }
                "string settings" -> Json.decodeFromString<Map<String, String>>(i.next())
                    .filter { isInBackup(it.key, selectedCategories) }
                    .forEach { e.putString(it.key, it.value) }
                "string set settings" -> Json.decodeFromString<Map<String, Set<String>>>(i.next())
                    .filter { isInBackup(it.key, selectedCategories) }
                    .forEach { e.putStringSet(it.key, it.value) }
            }
        }
        return e.commit()
    } catch (e: Exception) {
        return false
    }
}

internal fun readJsonLinesToMap(list: List<String>): Map<String, Any> {
    val result = mutableMapOf<String, Any>()
    val i = list.iterator()
    while (i.hasNext()) {
        when (i.next()) {
            "boolean settings" -> result.putAll(Json.decodeFromString<Map<String, Boolean>>(i.next()))
            "int settings" -> result.putAll(Json.decodeFromString<Map<String, Int>>(i.next()))
            "long settings" -> result.putAll(Json.decodeFromString<Map<String, Long>>(i.next()))
            "float settings" -> result.putAll(Json.decodeFromString<Map<String, Float>>(i.next()))
            "string settings" -> result.putAll(Json.decodeFromString<Map<String, String>>(i.next()))
            "string set settings" -> result.putAll(Json.decodeFromString<Map<String, Set<String>>>(i.next()))
        }
    }
    return result
}

/**
 * Auxiliary SharedPreferences files (other than the main prefs and protectedPrefs) that
 * should be included in backups. The key is the zip entry name to use, and the value
 * is the SharedPreferences instance to read from / write back into on restore.
 *
 * NOTE: EncryptedSharedPreferences (e.g. "gemini_prefs") credentials are exported to
 * api_keys.json when the API_KEYS category is explicitly selected by the user.
 */
private fun auxiliaryPrefsToBackUp(ctx: android.content.Context): Map<String, SharedPreferences> =
    mapOf(
        FLOATING_KEYBOARD_PREFS_FILE_NAME
            to DeviceProtectedUtils.getSharedPreferences(ctx, "floating_keyboard_prefs"),
    )

/** Whether [entryName] contains a `..` segment. Such a name can match a backup pattern and still resolve elsewhere. */
private fun hasTraversalSegment(entryName: String) =
    entryName.split(File.separatorChar, '/').any { it == ".." }

internal fun restoreEntryToDir(zip: ZipInputStream, baseDir: File, entryName: String): Boolean {
    // reject traversal: the entry name is attacker-controlled and its raw form is used for
    // pattern matching and categorization before reaching here, so e.g.
    // "custom_background_image/../cjk_plugin.apk" matches the background image pattern
    // and still canonicalizes to a file inside baseDir
    if (hasTraversalSegment(entryName)) return false
    val file = File(baseDir, entryName)
    val canonicalBase = baseDir.canonicalFile
    val canonicalTarget = file.canonicalFile
    if (canonicalTarget.path != canonicalBase.path
        && !canonicalTarget.path.startsWith(canonicalBase.path + File.separator)
    ) return false
    file.delete() // only after the check, the name comes from the backup file
    FileUtils.copyStreamToNewFile(zip, file)
    return true
}

private const val PREFS_FILE_NAME = "preferences.json"
private const val PROTECTED_PREFS_FILE_NAME = "protected_preferences.json"
private const val FLOATING_KEYBOARD_PREFS_FILE_NAME = "floating_keyboard_preferences.json"
private const val API_KEYS_FILE_NAME = "api_keys.json"
private const val CATEGORIES_FILE_NAME = "backup_categories.txt"

private val blacklistsRegex = "blacklists${File.separator}.*\\.txt".toRegex()
private val textExpanderImagesRegex = "text_expander_images${File.separator}img_.*".toRegex()
// not the temporary file of an image that is still being copied
private val clipboardImagesRegex = "clipboard_images${File.separator}img_[^${File.separator}]*(?<!\\.tmp)".toRegex()
private val layoutsRegex = "layouts${File.separator}.*${LayoutUtilsCustom.CUSTOM_LAYOUT_PREFIX}+\\..{0,4}".toRegex()
// the next-word dictionary is a directory of .dict.header and .dict.body files
private val dictsRegex = "dicts${File.separator}.*${File.separator}.*\\.dict(\\.header|\\.body)?".toRegex()
private val historyDictRegex = "UserHistoryDictionary.*${File.separator}UserHistoryDictionary.*\\.(body|header)".toRegex()
// files only: a sub-folder there would sit where the picture itself has to be written
private val bgImgRegex = "custom_background_image[^${File.separator}]*".toRegex()
private val fontRegex = "custom_font".toRegex()
private val emojiFontRegex = "custom_emoji_font".toRegex()

internal fun isThemeAsset(name: String) =
    bgImgRegex.matches(name) || fontRegex.matches(name) || emojiFontRegex.matches(name)

internal val backupFilePatterns by lazy { listOf(
    blacklistsRegex,
    textExpanderImagesRegex,
    clipboardImagesRegex,
    layoutsRegex, // can't expect a period at the end, as this would break restoring older backups
    dictsRegex,
    historyDictRegex,
    bgImgRegex,
    fontRegex,
    emojiFontRegex,
) }

enum class BackupCategory {
    LAYOUTS,
    THEME_APPEARANCE,
    DICTIONARIES,
    PERSONAL_DICTIONARY,
    TEXT_EXPANDER,
    TYPING_HISTORY,
    CLIPBOARD,
    API_KEYS,
    GENERAL_SETTINGS
}

internal object ThemePreferences {
    val palettePrefixes = listOf(Settings.PREF_USER_COLORS_PREFIX, Settings.PREF_USER_ALL_COLORS_PREFIX,
        Settings.PREF_USER_MORE_COLORS_PREFIX)
    val themeKeys = setOf(
        "theme_style", "icon_style", "theme_colors", "theme_colors_night",
        "theme_key_borders", "theme_auto_day_night", "custom_icon_names",
        "navbar_color", "font_scale", "secondary_font_scale", "emoji_font_scale", "narrow_key_gaps",
        "narrow_key_gaps_level", "emoji_key_fit", "emoji_skin_tone", "space_bar_text"
    )

    fun isSetting(key: String) = key in themeKeys
        || key.startsWith("keyboard_height_scale")
        || key.startsWith("bottom_padding_scale")
        || key.startsWith("side_padding_scale")
        || key.startsWith("split_spacer_scale")
}

internal fun getCategoryForPrefKey(key: String): BackupCategory {
    if (key.startsWith("layout_")) return BackupCategory.LAYOUTS
    if (ThemePreferences.isSetting(key) || ThemePreferences.palettePrefixes.any(key::startsWith))
        return BackupCategory.THEME_APPEARANCE

    val dictKeys = setOf(
        "use_personalized_dicts", "block_potentially_offensive", "next_word_prediction",
        "suggest_emojis", "inline_emoji_search", "show_emoji_descriptions",
        "auto_correction", "more_auto_correction", "auto_correct_threshold",
        "autocorrect_shortcuts", "backspace_reverts_autocorrect", "suggest_punctuation",
        "add_to_personal_dictionary", "add_to_personal_dict_threshold",
        "auto_correct_aggressiveness"
    )
    if (key.startsWith("pref_text_expander_")) return BackupCategory.TEXT_EXPANDER
    if (dictKeys.contains(key)) return BackupCategory.DICTIONARIES
    
    val clipboardKeys = setOf(
        "enable_clipboard_history", "suggest_screenshots", "compress_screenshots",
        "clipboard_history_retention_time", "clipboard_history_max_entries", "clipboard_history_pinned_first",
        "clipboard_fold_pinned", "clear_clipboard_icon", "clipboard_skip_sensitive", "clipboard_font_scale"
    )
    if (clipboardKeys.contains(key)) return BackupCategory.CLIPBOARD
    
    return BackupCategory.GENERAL_SETTINGS
}

/**
 * The categories the backup in [input] has files for. Reads every entry completely, so a damaged file fails here.
 * Throws if there is nothing of a backup in it, e.g. because it's not a zip file.
 */
internal fun categoriesInBackup(input: InputStream): Set<BackupCategory> {
    val names = mutableListOf<String>()
    ZipInputStream(input).use { zip ->
        val buffer = ByteArray(8192)
        var entry = zip.nextEntry
        while (entry != null) {
            // a name with ".." matches a pattern but is never restored, so it must not pick a category either
            val name = entry.name.removePrefix("unprotected/")
            if (!hasTraversalSegment(name)) names.add(name)
            while (zip.read(buffer) >= 0) { /* checks the content */ }
            entry = zip.nextEntry
        }
    }
    require(names.any { name ->
        name == PREFS_FILE_NAME || name == PROTECTED_PREFS_FILE_NAME || name == API_KEYS_FILE_NAME || name == Database.NAME
            || name == PersonalDictionaryTransfer.BACKUP_ENTRY_NAME || name.endsWith("preferences.json")
            || backupFilePatterns.any { name.matches(it) }
    }) { "not a backup file" }
    // the floating keyboard preferences are in the theme category, but are no reason to delete theme files
    return names.filter { it != FLOATING_KEYBOARD_PREFS_FILE_NAME }.mapNotNullTo(mutableSetOf(), ::getCategoryForFilePath)
}

internal fun getCategoryForFilePath(path: String): BackupCategory? {
    if (path.startsWith("layouts${File.separator}") || path.contains("layouts/")) {
        return BackupCategory.LAYOUTS
    }
    if (path.startsWith("custom_background_image") || path == "custom_font" || path == "custom_emoji_font" || path == FLOATING_KEYBOARD_PREFS_FILE_NAME) {
        return BackupCategory.THEME_APPEARANCE
    }
    if (path.startsWith("dicts${File.separator}") || path.startsWith("dicts/")
        || path.startsWith("blacklists${File.separator}") || path.startsWith("blacklists/")
    ) {
        return BackupCategory.DICTIONARIES
    }
    if (path.startsWith("text_expander_images${File.separator}") || path.startsWith("text_expander_images/")) {
        return BackupCategory.TEXT_EXPANDER
    }
    if (path.startsWith("UserHistoryDictionary")) {
        return BackupCategory.TYPING_HISTORY
    }
    if (path == Database.NAME || path.startsWith("clipboard_images/")) {
        return BackupCategory.CLIPBOARD
    }
    if (path == API_KEYS_FILE_NAME) {
        return BackupCategory.API_KEYS
    }
    return null
}
