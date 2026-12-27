// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.Dispatchers
import helium314.keyboard.settings.dialogs.PreferenceDialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Modifier
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.fillMaxWidth
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.dictionary.DictPackInstaller
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.dialogs.NewDictionaryDialog
import java.io.File
import java.util.Locale

// dictionary files and language zips
val dictionaryPickerIntent = Intent(Intent.ACTION_OPEN_DOCUMENT)
    .addCategory(Intent.CATEGORY_OPENABLE)
    .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/zip"))
    .setType("*/*")

val layoutIntent = Intent(Intent.ACTION_OPEN_DOCUMENT)
    .addCategory(Intent.CATEGORY_OPENABLE)
    .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/*", "application/octet-stream", "application/json"))
    .setType("*/*")

@Composable
fun filePicker(onUri: (Uri) -> Unit) =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = it.data?.data ?: return@rememberLauncherForActivityResult
        onUri(uri)
    }

// not tied to the composition: an import that leaves the screen still has to finish and report
internal val importScope = MainScope()

/** Shown while an imported file is copied and loaded */
@Composable
fun ImportingDialog() {
    PreferenceDialog(
        onDismissRequest = {},
        title = stringResource(R.string.voice_badge_loading),
        showCloseButton = false,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

/** A [filePicker] whose [import] runs off the main thread behind [ImportingDialog]; what it returns runs on it */
@Composable
fun importFilePicker(import: (Uri) -> () -> Unit): ManagedActivityResultLauncher<Intent, ActivityResult> {
    var importing by remember { mutableStateOf(false) }
    if (importing) ImportingDialog()
    return filePicker { uri ->
        importing = true
        importScope.launch {
            try {
                withContext(Dispatchers.IO) { import(uri) }()
            } finally {
                importing = false
            }
        }
    }
}

@Composable
fun layoutFilePicker(
    onSuccess: (content: String, name: String?) -> Unit
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    var errorDialog by remember { mutableStateOf(false) }
    val loadFilePicker = filePicker { uri ->
        val cr = ctx.getActivity()?.contentResolver ?: return@filePicker
        val name = cr.query(uri, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val index = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index < 0) null
            else c.getString(index)
        }
        cr.openInputStream(uri)?.use {
            val content = it.reader().readText()
            errorDialog = !LayoutUtilsCustom.checkLayout(content, ctx)
            if (!errorDialog)
                onSuccess(content, name)
        }
    }
    if (errorDialog)
        InfoDialog(stringResource(R.string.file_read_error)) { errorDialog = false }
    return loadFilePicker
}

@Composable
fun dictionaryFilePicker(mainLocale: Locale?, onImported: () -> Unit = {}): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    val cachedDictionaryFile = File(ctx.cacheDir?.path + File.separator + "temp_dict")
    val packDir = File(ctx.cacheDir, "dict_pack")
    var done by remember { mutableStateOf(false) }
    var dictFile by remember { mutableStateOf(cachedDictionaryFile) }
    var badZip by remember { mutableStateOf(false) }
    val picker = importFilePicker { uri ->
        cachedDictionaryFile.delete()
        packDir.deleteRecursively()
        FileUtils.copyContentUriToNewFile(uri, ctx, cachedDictionaryFile)
        dictFile = cachedDictionaryFile
        if (DictPackInstaller.isZip(cachedDictionaryFile)) {
            val main = DictPackInstaller.unpackLanguagePack(cachedDictionaryFile, packDir)
            cachedDictionaryFile.delete()
            if (main == null) badZip = true else dictFile = main
        }
        return@importFilePicker { done = !badZip }
    }
    if (badZip)
        InfoDialog(stringResource(R.string.dictionary_file_error), onDismissRequest = { badZip = false })
    if (done)
        NewDictionaryDialog(
            onDismissRequest = { done = false; packDir.deleteRecursively() },
            dictFile,
            mainLocale,
            isLanguagePack = dictFile.parentFile == packDir,
            onImported = onImported
        )

    return picker
}
