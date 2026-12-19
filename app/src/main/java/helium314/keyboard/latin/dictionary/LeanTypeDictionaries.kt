// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.downloadFile
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import org.json.JSONObject

/** The dictionaries published at github.com/LeanBitLab/LeanType-Dictionaries, as listed in its manifest. */
object LeanTypeDictionaries {
    private const val REPO = "LeanBitLab/LeanType-Dictionaries"
    private const val MANIFEST_URL = "https://raw.githubusercontent.com/$REPO/main/manifest.json"
    const val RELEASES_URL = "https://github.com/$REPO/releases/latest"

    class Download(val url: String, val sha256: String, val bytes: Long)
    class Language(val version: Int, val isBeta: Boolean, val lite: Download, val full: Download)

    /** Preference holding "version:tier" of the dictionary installed in the folder [dirName]. */
    fun versionKey(dirName: String) = "pref_dict_leantype_$dirName"

    /** The entry for [locale] in the manifest: the same region if there is one, else the same language.
     *  Not for English: another region's dictionary has the wrong spellings, only US and no region fall back. */
    fun find(manifest: String, locale: Locale): Language? {
        val languages = JSONObject(manifest).getJSONObject("languages")
        val matches = languages.keys().asSequence().map { languages.getJSONObject(it) }
            .map { Locale.forLanguageTag(it.getString("locale")) to it }
            .filter { it.first.language == Locale(locale.language).language }
            .toList()
        val fallback = matches.firstOrNull().takeIf { locale.language != "en" || locale.country in listOf("US", "") }
        val entry = (matches.firstOrNull { it.first.country == locale.country } ?: fallback)?.second ?: return null
        fun download(tier: String) = entry.getJSONObject("files").getJSONObject(tier)
            .let { Download(it.getString("url"), it.getString("sha256"), it.getLong("bytes")) }
        return Language(entry.getInt("version"), entry.optString("status") == "beta", download("lite"), download("full"))
    }

    // the last manifest read, shown while the current one is fetched
    private fun cacheFile(context: Context) = File(context.cacheDir, "leantype_manifest.json")

    fun hasCache(context: Context) = cacheFile(context).isFile

    /** From the last fetch, so it can be shown at once. */
    fun cached(context: Context, locale: Locale): Language? =
        runCatching { find(cacheFile(context).readText(), locale) }.getOrNull()

    /** Blocking. Falls back to [cached] if the manifest can't be read. */
    fun fetch(context: Context, locale: Locale): Language? = runCatching {
        val connection = URL(MANIFEST_URL).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", Links.USER_AGENT)
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        try {
            val manifest = connection.inputStream.use { it.reader().readText() }
            find(manifest, locale).also { cacheFile(context).writeText(manifest) } // not saved if it can't be parsed
        } finally {
            connection.disconnect()
        }
    }.getOrElse {
        Log.w("LeanTypeDictionaries", "could not read the manifest", it)
        cached(context, locale)
    }

    /** Deletes the LeanType dictionary in [localeDir] with its next-word and emoji data and forgets the installed version. */
    fun uninstall(context: Context, localeDir: File) {
        File(localeDir, MainDictChoice.LEANTYPE).deleteRecursively()
        File(localeDir, DictPackInstaller.NGRAM_DICT).deleteRecursively()
        File(localeDir, DictPackInstaller.EMOJI_DICT).delete()
        context.prefs().edit { remove(versionKey(localeDir.name)) }
        context.sendBroadcast(Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION))
    }

    /**
     * Blocking. Downloads, checks and installs the [tier] ("lite" or "full") dictionary for [locale], records its version
     * and reloads the dictionaries, so closing the settings dialog meanwhile loses nothing. [use] switches to it.
     */
    @Synchronized
    fun install(context: Context, locale: Locale, language: Language, tier: String, use: Boolean, onProgress: (Float) -> Unit): Boolean {
        val download = if (tier == "full") language.full else language.lite
        val localeDir = DictionaryInfoUtils.getCacheDirectoryForLocale(locale, context)?.let { File(it) } ?: return false
        val zip = File(context.cacheDir, "leantype_dict.zip")
        val staging = File(context.cacheDir, "leantype_dict")
        try {
            if (!downloadFile(download.url, zip, onProgress)) return false
            if (!ChecksumCalculator.checksum(zip).equals(download.sha256, ignoreCase = true)) {
                Log.e("LeanTypeDictionaries", "checksum mismatch for ${download.url}")
                return false
            }
            val main = DictPackInstaller.unpackLanguagePack(zip, staging) ?: return false
            if (DictionaryInfoUtils.getDictionaryFileHeaderOrNull(main) == null) return false
            val installed = DictPackInstaller.installLanguagePack(main, localeDir) ?: return false
            if (use) MainDictChoice.select(installed, context.prefs())
            context.prefs().edit { putString(versionKey(localeDir.name), "${language.version}:$tier") }
            context.sendBroadcast(Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION))
            return true
        } finally {
            zip.delete()
            staging.deleteRecursively()
        }
    }
}
