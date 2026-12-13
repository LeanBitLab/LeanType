// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Fixed corrections of a language ("dont" -> "don't", "nao" -> "não"), one "typed<TAB>correction" per line in
 * assets/correction_rules/<language>.tsv. A typed form in there is never a real word of that language.
 */
object CorrectionRules {
    private const val FOLDER = "correction_rules"
    private val cache = ConcurrentHashMap<String, Map<String, String>>()

    fun forLanguage(context: Context, language: String): Map<String, String> = cache.getOrPut(language) {
        val file = "$language.tsv"
        if (context.assets.list(FOLDER)?.contains(file) != true) emptyMap()
        else context.assets.open("$FOLDER/$file").bufferedReader().useLines { lines ->
            lines.map { it.split('\t') }.filter { it.size == 2 }.associate { it[0] to it[1] }
        }
    }

    /** The correction of [typed] with the same capitals ("Dont" -> "Don't"), or null */
    fun correct(typed: String, rules: Map<String, String>, locale: Locale): String? {
        val lower = typed.lowercase(locale)
        val rule = rules[lower] ?: return null
        val result = when (typed) {
            lower -> rule
            lower.replaceFirstChar { it.titlecase(locale) } -> rule.replaceFirstChar { it.titlecase(locale) }
            typed.uppercase(locale) -> rule.uppercase(locale)
            else -> return null // mixed capitals are meant as typed
        }
        return result.takeIf { it != typed }
    }
}
