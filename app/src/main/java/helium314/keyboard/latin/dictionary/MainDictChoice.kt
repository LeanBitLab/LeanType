// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.content.SharedPreferences
import androidx.core.content.edit
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import java.io.File

/**
 * A language folder can hold several main dictionaries: the one downloaded from the HeliBoard repository, the LeanType
 * one and an imported file. Only one of them is used; the choice is saved per folder.
 */
object MainDictChoice {
    const val LEANTYPE = "${DictionaryInfoUtils.MAIN_DICT_PREFIX}leantype_${DictionaryInfoUtils.USER_DICTIONARY_SUFFIX}"
    const val IMPORTED = DictionaryInfoUtils.MAIN_DICT_PREFIX + DictionaryInfoUtils.USER_DICTIONARY_SUFFIX

    fun isMain(file: File) =
        file.name == DictionaryInfoUtils.MAIN_DICT_FILE_NAME || file.name.startsWith(DictionaryInfoUtils.MAIN_DICT_PREFIX)

    /** The saved choice, or without one: an imported file before the LeanType one before the downloaded one. */
    fun selected(files: Array<out File>, prefs: SharedPreferences): File? {
        val mains = files.filter { isMain(it) }
        return mains.firstOrNull { prefs.getString(key(it), null) == it.name }
            ?: mains.minByOrNull {
                when {
                    it.name == IMPORTED -> 0
                    it.name.endsWith(DictionaryInfoUtils.USER_DICTIONARY_SUFFIX) -> 1
                    else -> 2
                }
            }
    }

    fun select(file: File, prefs: SharedPreferences) {
        prefs.edit { putString(key(file), file.name) }
        file.parentFile?.setLastModified(System.currentTimeMillis()) // the swipe word list is rebuilt from the new choice
    }

    private fun key(file: File) = "pref_dict_main_choice_${file.parentFile?.name}"
}
