// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import helium314.keyboard.latin.dictionary.LeanTypeDictionaries
import helium314.keyboard.latin.dictionary.MainDictChoice
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.compat.locale
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.dictionary.DictPackInstaller
import helium314.keyboard.latin.dictionary.ReadOnlyBinaryDictionary
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.makedict.DictionaryHeader
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.ScriptUtils.script
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.settings.DropDownField
import helium314.keyboard.settings.WithSmallTitle
import java.io.File
import java.util.Locale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import helium314.keyboard.latin.RichInputMethodManager

@Composable
fun NewDictionaryDialog(
    onDismissRequest: () -> Unit,
    cachedFile: File,
    mainLocale: Locale?,
    isLanguagePack: Boolean = false, // a LeanType zip: main dictionary, maybe with next-word data beside it
    onImported: () -> Unit = {},
) {
    // another file can be copied to the same path while the dialog is open
    val (error, header) = remember(cachedFile, cachedFile.lastModified(), cachedFile.length()) { checkDict(cachedFile) }
    if (error != null) {
        InfoDialog(stringResource(error), onDismissRequest = { onDismissRequest(); cachedFile.delete() })
    } else if (header != null) {
        val ctx = LocalContext.current
        val dictLocale = header.mLocaleString.constructLocale()
        val enabledLocales = SubtypeSettings.getEnabledSubtypes().map { it.locale() }
        val enabledLanguages = enabledLocales.map { it.language }
        val comparer = compareBy<Locale>(
            { it != mainLocale },
            { it !in enabledLocales },
            { it != dictLocale },
            { it.language !in enabledLanguages },
            { it.script() != dictLocale.script() }
        )
        val locales = SubtypeSettings.getAvailableSubtypeLocales()
            .filter { it.script() == dictLocale.script() || it.script() == mainLocale?.script() }
            .sortedWith(comparer)
        var locale by remember {
            mutableStateOf(mainLocale
                ?: RichInputMethodManager.getInstance().findSubtypeForHintLocale(dictLocale)?.locale()
                ?: dictLocale.takeIf { it in locales }
                ?: locales.first())
        }
        val cacheDir = DictionaryInfoUtils.getCacheDirectoryForLocale(locale, ctx)
        val type = header.mIdString.substringBefore(":")
        val dictFile = File(cacheDir, if (isLanguagePack) MainDictChoice.LEANTYPE
            else type + "_" + DictionaryInfoUtils.USER_DICTIONARY_SUFFIX)
        val info = header.info(LocalConfiguration.current.locale())
        ThreeButtonAlertDialog(
            onDismissRequest = { onDismissRequest(); cachedFile.delete() },
            onConfirmed = {
                dictFile.parentFile?.mkdirs()
                val installed = if (isLanguagePack) {
                    DictPackInstaller.installLanguagePack(cachedFile, dictFile.parentFile!!) != null
                } else {
                    cachedFile.renameTo(dictFile)
                }
                if (!installed) {
                    Toast.makeText(ctx, R.string.dictionary_load_error, Toast.LENGTH_LONG).show()
                    return@ThreeButtonAlertDialog
                }
                // the user's own emoji dictionary replaces the one of a language pack, only one can be used
                if (type == Dictionary.TYPE_EMOJI)
                    File(dictFile.parentFile, DictPackInstaller.EMOJI_DICT).delete()
                if (type == Dictionary.TYPE_MAIN) {
                    MainDictChoice.select(dictFile, ctx.prefs())
                    // an imported zip has no known version, so no update is offered for it
                    if (isLanguagePack) ctx.prefs().edit().remove(LeanTypeDictionaries.versionKey(dictFile.parentFile!!.name)).apply()
                }
                val prefs = ctx.prefs()
                val localeTag = locale.toLanguageTag().lowercase().replace("-", "_")
                prefs.edit()
                    .putBoolean("pref_dict_enabled_main:$localeTag", true)
                    .putBoolean("pref_dict_enabled_${header.mIdString}", true)
                    .putBoolean("pref_dict_enabled_main:${header.mIdString.substringAfter(":")}", true)
                    .apply()
                val newDictBroadcast = Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
                ctx.sendBroadcast(newDictBroadcast)
                Toast.makeText(ctx, ctx.getString(R.string.language_pack_installed, locale.localizedDisplayName(ctx.resources)), Toast.LENGTH_SHORT).show()
                onImported()
            },
            confirmButtonText = stringResource(if (dictFile.exists()) R.string.replace_dictionary else R.string.button_import),
            cancelButtonText = stringResource(android.R.string.cancel),
            title = { Text(stringResource(R.string.add_new_dictionary_title)) },
            content = {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                    Text(info, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp))
                    WithSmallTitle(stringResource(R.string.button_select_language)) {
                        DropDownField(
                            selectedItem = locale,
                            onSelected = { locale = it },
                            items = locales
                        ) { Text(it.localizedDisplayName(LocalResources.current)) }
                    }
                    if (locale.script() != dictLocale.script()) {
                        // whatever, still allow it if the user wants
                        HorizontalDivider()
                        Text(
                            stringResource(R.string.dictionary_file_wrong_script),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 8.dp, top = 4.dp)
                        )
                    }
                    if (dictFile.exists()) {
                        val oldInfo = DictionaryInfoUtils.getDictionaryFileHeaderOrNull(dictFile)?.info(LocalConfiguration.current.locale())
                        HorizontalDivider()
                        Text(
                            stringResource(R.string.replace_dictionary_message, type, oldInfo ?: "(no info)", info),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            },
            scrollContent = true,
        )
    }
}

private fun checkDict(file: File): Pair<Int?, DictionaryHeader?> {
    val newHeader = DictionaryInfoUtils.getDictionaryFileHeaderOrNull(file)
        ?: return R.string.dictionary_file_error to null

    val locale = newHeader.mLocaleString.constructLocale()
    val dict = ReadOnlyBinaryDictionary(file.absolutePath, 0, file.length(), false, locale, "test")
    val valid = dict.isValidDictionary
    dict.close()
    return if (valid) null to newHeader else R.string.dictionary_load_error to null
}
