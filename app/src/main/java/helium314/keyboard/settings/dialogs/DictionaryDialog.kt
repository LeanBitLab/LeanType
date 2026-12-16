// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import helium314.keyboard.latin.BuildConfig
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import helium314.keyboard.latin.dictionary.LeanTypeDictionaries
import helium314.keyboard.latin.dictionary.MainDictChoice
import helium314.keyboard.latin.dictionary.DictPackInstaller
import androidx.compose.runtime.key
import androidx.compose.material3.RadioButton
import android.content.Intent
import android.content.Context
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import helium314.keyboard.compat.locale
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.createDictionaryTextAnnotated
import helium314.keyboard.latin.utils.DownloadableDictionaryRow
import helium314.keyboard.settings.DeleteButton
import helium314.keyboard.settings.ExpandButton
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.dictionaryFilePicker
import helium314.keyboard.settings.dictionaryPickerIntent
import helium314.keyboard.settings.previewDark
import helium314.keyboard.settings.screens.getUserAndInternalDictionaries
import java.io.File
import java.util.Locale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DictionaryDialog(
    onDismissRequest: () -> Unit,
    locale: Locale,
) {
    val ctx = LocalContext.current
    var refreshTrigger by remember { mutableStateOf(0) }
    val (dictionaries, hasInternal) = remember(refreshTrigger) { getUserAndInternalDictionaries(ctx, locale) }
    val mains = remember(refreshTrigger) {
        DictionaryInfoUtils.getCachedDictsForLocale(locale, ctx).filter { MainDictChoice.isMain(it) }.sortedBy { it.name }
    }
    val chosen = remember(refreshTrigger) { MainDictChoice.selected(mains.toTypedArray(), ctx.prefs()) }
    // next-word data belongs to the LeanType dictionary and is deleted with it
    val addonDicts = dictionaries.filterNot { MainDictChoice.isMain(it) || it.name == DictPackInstaller.NGRAM_DICT }
    val picker = dictionaryFilePicker(locale)
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = {},
        confirmButtonText = null,
        cancelButtonText = null,
        title = { Text(locale.localizedDisplayName(LocalResources.current)) },
        content = {
            Column {
                val internalDicts = DictionaryInfoUtils.getAssetsDictionaryList(ctx)
                val best = internalDicts?.let {
                    LocaleUtils.getBestMatch(locale, it.toList()) { dict ->
                        DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(dict)
                    }
                }
                // ponytail: normalize key to match format used by DictionaryFactory (lowercase, replace - with _)
                val internalId = best?.let { "main:" + it.substringAfter("_").substringBefore(".").lowercase().replace("-", "_") }
                val mainPrefKey = "pref_dict_enabled_" + (internalId ?: "main:${locale.toLanguageTag().lowercase().replace("-", "_")}")

                val prefs = ctx.prefs()
                var enabled by remember { mutableStateOf(prefs.getBoolean(mainPrefKey, true)) }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { isChecked ->
                            enabled = isChecked
                            prefs.edit().putBoolean(mainPrefKey, isChecked).apply()
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = stringResource(R.string.main_dictionary),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                mains.forEach { dict ->
                    key(dict.path) {
                        val select = if (mains.size < 2) null else { {
                            MainDictChoice.select(dict, ctx.prefs())
                            ctx.sendBroadcast(Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION))
                            refreshTrigger++
                            Unit
                        } }
                        DictionaryDetails(dict, dict == chosen, select) { refreshTrigger++ }
                    }
                }
                if (addonDicts.isNotEmpty()) {
                    HorizontalDivider()
                    Text(stringResource(R.string.dictionary_category_title),
                        modifier = Modifier.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.titleSmall
                    )
                    addonDicts.forEach { DictionaryDetails(it) { refreshTrigger++ } }
                }
                val knownDicts = remember {
                    helium314.keyboard.latin.utils.getKnownDictionariesForLocale(locale, ctx)
                }
                OutlinedButton(
                    onClick = {
                        picker.launch(dictionaryPickerIntent)
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) { Text(stringResource(R.string.button_import)) }
                val dictString = if (knownDicts.isEmpty()) createDictionaryTextAnnotated(locale) else null
                HorizontalDivider()
                Text(stringResource(R.string.dictionary_available),
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall
                )
                val hasLeanType = LeanTypeDictionarySection(locale, refreshTrigger) { refreshTrigger++ }
                // folded when there is a LeanType dictionary. The offline flavor can't tell, so it shows the list
                val foldable = hasLeanType && BuildConfig.FLAVOR != "offline"
                var showHeliBoard by remember { mutableStateOf(false) }
                if (hasLeanType && (knownDicts.isNotEmpty() || !dictString.isNullOrEmpty()))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = foldable) { showHeliBoard = !showHeliBoard }
                    ) {
                        Box(Modifier.weight(1f)) { DictionarySourceName("HeliBoard") }
                        if (foldable) ExpandButton { showHeliBoard = !showHeliBoard }
                    }
                if (!foldable || showHeliBoard) {
                    knownDicts.forEach { (desc, link) ->
                        DownloadableDictionaryRow(locale, desc, link, refreshTrigger) {
                            refreshTrigger++
                        }
                    }
                    if (!dictString.isNullOrEmpty())
                        Text(dictString, style = LocalTextStyle.current.merge(lineHeight = 1.8.em))
                }
            }
        },
        scrollContent = true
    )
}

@Composable
private fun DictionaryDetails(
    dict: File,
    selected: Boolean = false,
    onSelect: (() -> Unit)? = null, // set if there are several main dictionaries to choose from
    onDelete: () -> Unit
) {
    val ctx = LocalContext.current
    val header = DictionaryInfoUtils.getDictionaryFileHeaderOrNull(dict) ?: return
    val type = header.mIdString.substringBefore(":")
    var showDetails by remember { mutableStateOf(false) }
    val title = when (type) {
        DictionaryInfoUtils.DEFAULT_MAIN_DICT -> when (dict.name) {
            MainDictChoice.LEANTYPE -> "LeanType"
            DictionaryInfoUtils.MAIN_DICT_FILE_NAME -> "HeliBoard"
            else -> stringResource(R.string.main_dictionary)
        }
        Dictionary.TYPE_EMOJI -> stringResource(R.string.subtype_emoji)
        else -> type
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 4.dp)
        ) {
            if (onSelect != null)
                RadioButton(selected = selected, onClick = onSelect)
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DeleteButton(
                    tint = MaterialTheme.colorScheme.error
                ) {
                    dict.deleteRecursively() // the next-word dictionary is a directory
                    val dirName = dict.parentFile?.name ?: ""
                    if (dict.name == MainDictChoice.LEANTYPE) {
                        File(dict.parentFile, DictPackInstaller.NGRAM_DICT).deleteRecursively()
                        File(dict.parentFile, DictPackInstaller.EMOJI_DICT).delete()
                        ctx.prefs().edit().remove(LeanTypeDictionaries.versionKey(dirName)).apply()
                    } else if (dict.name != MainDictChoice.IMPORTED) {
                        ctx.prefs().edit().remove("pref_dict_download_link_${type}_${dirName.constructLocale()}").apply()
                    }
                    ctx.sendBroadcast(Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION))
                    onDelete()
                }
                ExpandButton { showDetails = !showDetails }
            }
        }
        AnimatedVisibility(showDetails, enter = fadeIn(), exit = fadeOut()) {
            Text(
                text = header.info(LocalConfiguration.current.locale()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp, end = 6.dp, bottom = 8.dp)
            )
        }
    }
}


@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        DictionaryDialog({}, Locale.ENGLISH)
    }
}
