// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import java.util.Locale

/** Per-dictionary exceptions to automatic saving. Manual additions and suggestions stay available. */
internal object PersonalDictionaryExclusions {
    private fun store(context: Context) = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
        context.createDeviceProtectedStorageContext() else context)
        .getSharedPreferences("personal_dictionary_exclusions", Context.MODE_PRIVATE)

    private fun key(locale: Locale?) = locale?.toLanguageTag() ?: "*"

    private fun spelling(word: String, locale: Locale?) =
        word.trim().lowercase(locale ?: Locale.ROOT).replace('’', '\'')

    private fun SharedPreferences.words(locale: Locale?) = getStringSet(key(locale), null).orEmpty()

    fun words(context: Context, locale: Locale?): Set<String> = store(context).words(locale)

    private fun SharedPreferences.excludes(word: String, locale: Locale?): Boolean {
        val entries = words(locale)
        return entries.isNotEmpty() && spelling(word, locale) in entries
    }

    // Serialize with the queued write. Persist the choice before deleting the selected rows.
    @Synchronized
    fun exclude(context: Context, locale: Locale?, entries: Collection<String>) {
        if (entries.isEmpty()) return
        val prefs = store(context)
        val updated = entries.mapTo(prefs.words(locale).toMutableSet()) { spelling(it, locale) }
        check(prefs.edit().putStringSet(key(locale), updated).commit())
    }

    @Synchronized
    fun allow(context: Context, locale: Locale?, word: String): Set<String> {
        val prefs = store(context)
        val entries = prefs.words(locale)
        val normalized = spelling(word, locale)
        if (normalized !in entries) return entries
        val updated = entries - normalized
        prefs.edit().putStringSet(key(locale), updated).apply()
        return updated
    }

    @Synchronized
    fun addIfAllowed(context: Context, locale: Locale?, word: String, add: () -> Unit) {
        val prefs = store(context)
        if (prefs.excludes(word, locale) || locale != null && prefs.excludes(word, null)) return
        add()
    }
}
