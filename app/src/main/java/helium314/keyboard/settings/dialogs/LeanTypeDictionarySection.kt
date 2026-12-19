// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import android.content.Intent
import helium314.keyboard.settings.ExpandButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.dictionary.LeanTypeDictionaries
import helium314.keyboard.latin.dictionary.MainDictChoice
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Name of a dictionary source in the list of downloads, not translated. */
@Composable
fun DictionarySourceName(name: String) {
    Text(name, Modifier.padding(top = 8.dp, start = 4.dp), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge)
}

/** Name of the HeliBoard source; with [foldable] a tap folds or unfolds the list below it. */
@Composable
fun HeliBoardSourceHeader(foldable: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(enabled = foldable) { onToggle() }
    ) {
        Box(Modifier.weight(1f)) { DictionarySourceName("HeliBoard") }
        if (foldable) ExpandButton { onToggle() }
    }
}

/** Download row for the LeanType dictionary of [locale]. Returns false if there is nothing to show. */
@Composable
fun LeanTypeDictionarySection(locale: Locale, refreshTrigger: Int, onRefresh: () -> Unit): Boolean {
    val ctx = LocalContext.current
    // the offline flavor can't read the manifest, it sends the browser to the release page
    val isOffline = BuildConfig.FLAVOR == "offline"
    var language by remember { mutableStateOf(if (isOffline) null else LeanTypeDictionaries.cached(ctx, locale)) }
    // only without a saved list there is nothing to show yet
    var loading by remember { mutableStateOf(!isOffline && !LeanTypeDictionaries.hasCache(ctx)) }
    LaunchedEffect(locale) {
        if (isOffline) return@LaunchedEffect
        language = withContext(Dispatchers.IO) { LeanTypeDictionaries.fetch(ctx.applicationContext, locale) }
        loading = false
    }
    val published = language
    if (published == null && !isOffline && !loading) return false

    val dir = remember { DictionaryInfoUtils.getCacheDirectoryForLocale(locale, ctx)?.let { File(it) } } ?: return false
    val installed = remember(refreshTrigger) {
        if (!File(dir, MainDictChoice.LEANTYPE).exists()) null
        else ctx.prefs().getString(LeanTypeDictionaries.versionKey(dir.name), "")
    }
    val installedVersion = installed?.substringBefore(':')?.toIntOrNull()
    val hasUpdate = published != null && installedVersion != null && published.version > installedVersion
    var choosing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun install(tier: String) {
        val chosen = published ?: return
        progress = 0f
        // an update of a dictionary that is not in use should not switch to it
        val use = !hasUpdate || MainDictChoice.selected(dir.listFiles().orEmpty(), ctx.prefs())?.name == MainDictChoice.LEANTYPE
        downloadJob = scope.launch {
            val success = withContext(Dispatchers.IO) {
                LeanTypeDictionaries.install(ctx.applicationContext, locale, chosen, tier, use) {
                    ensureActive() // stops the download after Cancel
                    progress = it
                }
            }
            progress = null
            if (success) {
                onRefresh()
            } else {
                Toast.makeText(ctx, R.string.download_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    DictionarySourceName("LeanType")
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                locale.localizedDisplayName(LocalResources.current) + if (published?.isBeta == true) " (beta)" else "",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                stringResource(when {
                    loading -> R.string.voice_badge_loading
                    progress != null -> R.string.downloading
                    hasUpdate -> R.string.dictionary_update_available
                    installed != null -> R.string.installed
                    else -> R.string.dictionary_available_in_repo
                }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
        }
        if (progress != null)
            ListButton(stringResource(android.R.string.cancel)) {
                downloadJob?.cancel()
                progress = null
            }
        else if (installed != null && !hasUpdate)
            ListButton(stringResource(R.string.delete)) {
                LeanTypeDictionaries.uninstall(ctx, dir)
                onRefresh()
            }
        else if (!loading)
            ListButton(stringResource(if (hasUpdate) R.string.upgrade else R.string.download)) {
                if (isOffline) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, LeanTypeDictionaries.RELEASES_URL.toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    Toast.makeText(ctx, R.string.downloading_in_browser_import, Toast.LENGTH_LONG).show()
                } else if (hasUpdate) {
                    install(installed!!.substringAfter(':'))
                } else {
                    choosing = true
                }
            }
    }
    if (choosing && published != null)
        ThreeButtonAlertDialog(
            onDismissRequest = { choosing = false },
            onConfirmed = {},
            confirmButtonText = null,
            title = { Text(stringResource(R.string.download_dictionary_for_language, locale.localizedDisplayName(LocalResources.current))) },
            content = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("lite" to published.lite, "full" to published.full).forEach { (tier, download) ->
                        Button(onClick = { choosing = false; install(tier) }, modifier = Modifier.weight(1f)) {
                            val name = if (tier == "full") "Full" else "Lite"
                            Text("$name (${"%.1f".format(download.bytes / 1_000_000f)} MB)", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        )
    return true
}
