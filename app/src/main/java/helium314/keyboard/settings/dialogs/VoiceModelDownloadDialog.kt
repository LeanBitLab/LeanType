// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.leanbitlab.leantype.voice.ModelState
import com.leanbitlab.leantype.voice.VoiceConstants
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.voice.VoiceDownloadDispatcher
import helium314.keyboard.latin.voice.VoiceModelItem
import helium314.keyboard.latin.voice.VoiceModelRegistry
import helium314.keyboard.latin.voice.VoicePluginManager
import helium314.keyboard.settings.preferences.PreferenceCategory

@Composable
fun VoiceModelDownloadDialog(
    onDismissRequest: () -> Unit,
    pluginManager: VoicePluginManager,
    voskState: ModelState? = null,
    whisperState: ModelState?,
    onRefresh: () -> Unit,
    onImportLocalFile: (String) -> Unit
) {
    val context = LocalContext.current
    val prefs = context.prefs()

    val installedWhisperId = prefs.getString(VoiceModelRegistry.installedModelKey(VoiceConstants.ENGINE_WHISPER), null)
    val activeDownloadingId = VoiceDownloadDispatcher.downloadingModelId.value
    val currentProgress = VoiceDownloadDispatcher.downloadProgress.floatValue

    var changes by remember { mutableIntStateOf(0) }
    // the name the plugin has for each installed model; without a connection the preferences have to do
    val (isWhisperInstalled, slots, contractVersion) = remember(whisperState, activeDownloadingId, changes) {
        fun isReady(slot: String) = pluginManager.getModelState(slot).let { it == null || it.state == ModelState.STATE_READY }
        val mainState = pluginManager.getModelState(VoiceConstants.ENGINE_WHISPER)
        val hasMain = if (mainState == null) installedWhisperId != null else mainState.state == ModelState.STATE_READY
        val slots = VoiceModelRegistry.installedPacks(prefs).map { it.id }.filter(::isReady).associateWith { it }
        val main = if (hasMain && installedWhisperId != null) mapOf(installedWhisperId to VoiceConstants.ENGINE_WHISPER) else emptyMap()
        Triple(hasMain, main + slots, pluginManager.getInfo()?.contractVersion)
    }
    fun delete(slot: String, message: String) {
        prefs.edit().remove(VoiceModelRegistry.installedModelKey(slot)).apply()
        pluginManager.deleteModel(slot)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        changes++
        onRefresh()
    }
    val recommended = remember {
        val voiceLanguage = prefs.getString(VoiceConstants.PREF_VOICE_LANGUAGE, null)
        VoiceModelRegistry.recommendedFor(listOfNotNull(voiceLanguage) + SubtypeSettings.getEnabledSubtypes(true).map { it.locale().language })
    }
    val matchedPredefinedModel = VoiceModelRegistry.models.any { it.id == installedWhisperId }

    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = {},
        confirmButtonText = null,
        cancelButtonText = null,
        scrollContent = true,
        title = { Text(stringResource(R.string.voice_model_title)) },
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                val showModel: @Composable (VoiceModelItem) -> Unit = { model ->
                    val slot = slots[model.id]
                    val isThisModelDownloading = activeDownloadingId == model.id

                    ModelDownloadRow(
                        model = model,
                        isThisModelInstalled = slot != null,
                        isThisModelDownloading = isThisModelDownloading,
                        isAnyModelDownloading = activeDownloadingId != null,
                        downloadProgress = currentProgress,
                        replacesModel = isWhisperInstalled && VoiceModelRegistry.slotOf(model, contractVersion) == VoiceConstants.ENGINE_WHISPER,
                        onDownload = {
                            VoiceDownloadDispatcher.start(context, model, onSuccess = onRefresh)
                        },
                        onCancel = VoiceDownloadDispatcher::cancel,
                        onDelete = { if (slot != null) delete(slot, context.getString(R.string.voice_model_removed, model.displayName)) }
                    )
                }

                // folded lists still show the models for the enabled languages, and the one that is installed or downloading
                val isInUse = { model: VoiceModelItem ->
                    activeDownloadingId == model.id || model.id in slots
                }

                var showTinyAsr by rememberSaveable { mutableStateOf(false) }
                FoldableCategory("TinyASR (${stringResource(R.string.button_default)})", showTinyAsr) { showTinyAsr = !showTinyAsr }
                (recommended + (VoiceModelRegistry.tinyAsrModels - recommended)).filter { showTinyAsr || it in recommended || isInUse(it) }.forEach { showModel(it) }

                var showWhisper by rememberSaveable { mutableStateOf(false) }
                FoldableCategory("Whisper", showWhisper) { showWhisper = !showWhisper }
                (VoiceModelRegistry.models - VoiceModelRegistry.tinyAsrModels).filter { showWhisper || isInUse(it) }.forEach { showModel(it) }

                // FUTO Voice Models Link
                if (showWhisper) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.voice_futo_models_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Links.VOICE_PLUGIN_MODELS_URL)).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(stringResource(R.string.button_browse))
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )

                // Custom Local Model Option
                val isCustomWhisperInstalled = isWhisperInstalled && (installedWhisperId == "custom" || !matchedPredefinedModel)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isCustomWhisperInstalled && installedWhisperId == null)
                                stringResource(R.string.voice_loaded_external_model)
                            else
                                stringResource(R.string.voice_custom_model_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isCustomWhisperInstalled) stringResource(R.string.voice_imported_and_ready) else stringResource(R.string.voice_load_external_bin),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCustomWhisperInstalled)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (isCustomWhisperInstalled) {
                        ListButton(stringResource(R.string.delete), enabled = activeDownloadingId == null, destructive = true) {
                            delete(VoiceConstants.ENGINE_WHISPER, context.getString(R.string.voice_custom_model_removed))
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onImportLocalFile(VoiceConstants.ENGINE_WHISPER) },
                            enabled = activeDownloadingId == null,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(stringResource(R.string.button_import))
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun FoldableCategory(title: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(expanded, role = Role.Button) { onClick() }
            .padding(end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) { PreferenceCategory(title) }
        Icon(
            painter = painterResource(R.drawable.ic_arrow_left),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 12.dp)
                .size(20.dp)
                .rotate(if (expanded) 90f else -90f)
        )
    }
}

@Composable
private fun ModelDownloadRow(
    model: VoiceModelItem,
    isThisModelInstalled: Boolean,
    isThisModelDownloading: Boolean,
    isAnyModelDownloading: Boolean,
    downloadProgress: Float,
    replacesModel: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.voice_model_name_format, model.displayName),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (isThisModelDownloading) {
                        "${stringResource(R.string.downloading)} ${(downloadProgress * 100).toInt()}% (${model.sizeMb})"
                    } else if (isThisModelInstalled) {
                        stringResource(R.string.voice_model_downloaded_format, model.sizeMb)
                    } else {
                        val langText = if (model.language.equals("multilingual", ignoreCase = true)) stringResource(R.string.voice_model_multilingual) else model.language
                        "$langText • ${model.sizeMb}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isThisModelInstalled || isThisModelDownloading)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isThisModelDownloading) {
                ListButton(stringResource(android.R.string.cancel), onClick = onCancel)
            } else if (isThisModelInstalled) {
                ListButton(stringResource(R.string.delete), enabled = !isAnyModelDownloading, destructive = true, onClick = onDelete)
            } else {
                ListButton(if (replacesModel) stringResource(R.string.voice_model_replace) else stringResource(R.string.download), enabled = !isAnyModelDownloading, onClick = onDownload)
            }
        }

        if (isThisModelDownloading) {
            LinearProgressIndicator(
                progress = { downloadProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }
    }
}
