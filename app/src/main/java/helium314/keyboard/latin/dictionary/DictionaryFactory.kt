/*
* Copyright (C) 2011 The Android Open Source Project
* modified
* SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
*/
package helium314.keyboard.latin.dictionary

import android.content.Context
import helium314.keyboard.latin.common.LocaleUtils
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.Log
import java.io.File
import java.util.LinkedList
import java.util.Locale

object DictionaryFactory {
    /**
     * Initializes a main dictionary collection for a locale.
     * Uses all dictionaries in cache folder for locale, and adds built-in
     * dictionaries of matching locales if type is not already in cache folder.
     *
     * @return an initialized instance of DictionaryCollection
     */
    // todo:
    //  expose the weight so users can adjust dictionary "importance" (useful for addons like emoji dict)
    //  allow users to block certain dictionaries (not sure how this should work exactly)
    // one at a time: a second thread would take the first one's load guard or half extracted file for a broken dictionary,
    // and delete it
    @Synchronized
    fun createMainDictionaryCollection(context: Context, locale: Locale, useEmojiDict: Boolean): DictionaryCollection {
        val dictList = LinkedList<Dictionary>()
        val (extracted, nonExtracted) = getAvailableDictsForLocale(locale, context, useEmojiDict)
        val main = MainDictChoice.selected(extracted, context.prefs())
        // the next-word data belongs to the LeanType dictionary, it is not used with another one
        val usable = extracted.filter { it.name != DictPackInstaller.NGRAM_DICT || main?.name == MainDictChoice.LEANTYPE }
        usable.sortedBy { if (it == main) 0 else if (it.name.endsWith(DictionaryInfoUtils.USER_DICTIONARY_SUFFIX)) 1 else 2 }.forEach {
            // the chosen main dictionary comes first, then user dicts, so they have priority over others of the same type
            checkAndAddDictionaryToListIfNewType(it, dictList, locale, context)
        }
        nonExtracted.forEach { filename ->
            val type = filename.substringBefore("_")
            if (dictList.any { it.mDictType == type }) return@forEach
            val extractedFile = DictionaryInfoUtils.extractAssetsDictionary(filename, locale, context) ?: return@forEach
            checkAndAddDictionaryToListIfNewType(extractedFile, dictList, locale, context)
        }
        return DictionaryCollection(Dictionary.TYPE_MAIN, locale, dictList, FloatArray(dictList.size) { 1f })
    }

    fun getAvailableDictsForLocale(locale: Locale, context: Context, useEmojiDict: Boolean): Pair<Array<out File>, List<String>> {
        var cachedDicts = DictionaryInfoUtils.getCachedDictsForLocale(locale, context)
        if (!useEmojiDict) cachedDicts = cachedDicts.filter { it.name.substringBefore("_") != Dictionary.TYPE_EMOJI }.toTypedArray()

        val nonExtractedDicts = mutableListOf<String>()
        DictionaryInfoUtils.getAssetsDictionaryList(context)
            // file name is <type>_<language tag>.dict
            ?.groupBy { it.substringBefore("_") }
            ?.forEach { (dictType, dicts) ->
                if (!useEmojiDict && dictType == Dictionary.TYPE_EMOJI) return@forEach
                if (cachedDicts.any { it.name == "$dictType.dict" })
                    return@forEach // dictionary is already extracted (can't be old because of cleanup on upgrade)
                val bestMatch = LocaleUtils.getBestMatch(locale, dicts) {
                    DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(it)
                } ?: return@forEach
                nonExtractedDicts.add(bestMatch)
            }
        return cachedDicts to nonExtractedDicts
    }

    /**
     * add dictionary created from [file] to [dicts]
     * if [file] cannot be loaded it is deleted
     * if the dictionary type already exists in [dicts], the [file] is skipped
     */
    private fun checkAndAddDictionaryToListIfNewType(file: File, dicts: MutableList<Dictionary>, locale: Locale, context: Context) {
        val header = DictionaryInfoUtils.getDictionaryFileHeaderOrNull(file)
        if (header != null) {
            val prefs = context.prefs()
            val dictType = header.mIdString.split(":").first()
            if (dicts.any { it.mDictType == dictType }) return // don't load what would be closed right away
            if (dictType == Dictionary.TYPE_MAIN) {
                val localeTag = locale.toLanguageTag().lowercase().replace("-", "_")
                val mainPrefKey = "pref_dict_enabled_main:$localeTag"
                if (!prefs.getBoolean(mainPrefKey, true)) {
                    Log.i("DictionaryFactory", "skipping disabled main dictionary for locale $locale")
                    return
                }
            } else {
                if (!prefs.getBoolean("pref_dict_enabled_${header.mIdString}", true)) {
                    Log.i("DictionaryFactory", "skipping disabled addon dictionary ${header.mIdString}")
                    return
                }
            }
        }
        val dictionary = getDictionary(file, locale) ?: return
        if (dicts.any { it.mDictType == dictionary.mDictType }) {
            dictionary.close()
            return
        }
        dicts.add(dictionary)
    }

    fun getDictionary(
        file: File,
        locale: Locale
    ): Dictionary? {
        // a directory is a v403 dictionary (<name>/<name>.header + .body), the native side picks the format by path type
        if (!file.isFile && !file.isDirectory) return null
        if (file.isFile && file.length() < 1024) {
            killDictionary(file)
            return null
        }
        // directory packs are native-loaded third-party data: if the process died while loading one last time, drop it instead of crash-looping
        val guard = if (file.isDirectory) File(file.parentFile?.parentFile?.parentFile, "dict_load_guard/${file.parentFile?.name}_${file.name}") else null
        if (guard != null) {
            if (guard.exists()) {
                guard.delete()
                killDictionary(file)
                return null
            }
            guard.parentFile?.mkdirs()
            guard.createNewFile()
        }
        try {
            return loadDictionary(file, locale)
        } finally {
            guard?.delete()
        }
    }

    private fun loadDictionary(file: File, locale: Locale): Dictionary? {
        val header = DictionaryInfoUtils.getDictionaryFileHeaderOrNull(file)
        if (header == null) {
            killDictionary(file)
            return null
        }
        val dictType = header.mIdString.split(":").first()
        val dictLocale = header.mLocaleString.constructLocale()
        val readOnlyBinaryDictionary = ReadOnlyBinaryDictionary(
            file.absolutePath, 0, if (file.isFile) file.length() else 0L, false, dictLocale, dictType
        )
        if (readOnlyBinaryDictionary.isValidDictionary) {
            if (locale.language == "ko") {
                // Use KoreanDictionary for Korean locale
                return KoreanDictionary(readOnlyBinaryDictionary)
            }
            return readOnlyBinaryDictionary
        }
        readOnlyBinaryDictionary.close()
        killDictionary(file)
        return null
    }

    private fun killDictionary(file: File) {
        Log.e("DictionaryFactory", "could not load dictionary ${file.parentFile?.name}/${file.name}, deleting")
        file.deleteRecursively()
    }
}
