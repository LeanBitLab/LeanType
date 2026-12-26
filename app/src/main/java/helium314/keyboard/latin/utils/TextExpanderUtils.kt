/*
 * Copyright (C) 2026 LeanBitLab
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.utils

import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import helium314.keyboard.latin.R

object TextExpanderUtils {
    const val PREF_ENABLED = "pref_text_expander_enabled"
    const val PREF_PREFIX = "pref_text_expander_prefix"
    const val PREF_IMMEDIATE = "pref_text_expander_immediate"
    const val PREF_BACKSPACE_REVERTS = "pref_text_expander_backspace_reverts"
    const val PREF_SUGGESTIONS = "pref_text_expander_suggestions"
    const val PREF_PREFIX_AUTOCOMPLETE = "pref_text_expander_prefix_autocomplete"
    const val PREF_SUGGESTIONS_ONLY = "pref_text_expander_suggestions_only"
    const val PREF_DATA = "pref_text_expander_data"
    const val PREF_DATA_PREVIOUS = "pref_text_expander_data_previous"
    /** order of the shortcut list in settings only, a UserDictSortOrder name */
    const val PREF_SORT_ORDER = "pref_text_expander_sort_order"
    const val REGEX_PREFIX = "__regex__:"

    // Pre-compiled regexes for performance
    private val CITATION_REGEX = Regex(
        """\[(?:\s*\d+(?:\s*[,;\-–—]\s*\d+)*\s*|\s*note\s*\d+\s*|\s*citation\s+needed\s*|\s*edit\s*|\s*source\s*)\]""",
        RegexOption.IGNORE_CASE
    )
    private val SPACE_PUNCT_REGEX = Regex("""\s+([.,;:!?])""")
    private val MULTI_SPACE_REGEX = Regex("""[^\S\r\n]{2,}""")
    private val NEWLINE_REGEX = Regex("""[\r\n]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val NON_ALPHANUM_DASH_REGEX = Regex("""[^\w\s-]""")
    private val SPACE_UNDERSCORE_REGEX = Regex("""[\s_]+""")
    private val MULTI_DASH_REGEX = Regex("""-+""")
    private val NON_ALPHANUM_REGEX = Regex("""[^\w\s]""")
    private val SPACE_DASH_REGEX = Regex("""[\s-]+""")
    private val MULTI_UNDERSCORE_REGEX = Regex("""_+""")
    private val URL_REGEX = Regex("""https?://\S+""")
    private val TWO_OR_MORE_SPACES_REGEX = Regex("""\s{2,}""")
    private val DATE_REGEX = Regex("%date(?::([a-zA-Z0-9_():, ./-]+))?%")
    private val TOMORROW_REGEX = Regex("%tomorrow(?::([a-zA-Z0-9_():, ./-]+))?%")
    private val CLIPBOARD_REGEX = Regex("%clipboard(?::([a-zA-Z0-9_():, -]+))?%")
    private val BULLETS_REGEX = Regex("%bullets(?:_(\\d+))?%")
    private val LIST_REGEX = Regex("%list(?:_(\\d+))?%")
    private val SPACE_UNDERSCORE_DASH_REGEX = Regex("""[\s_-]+""")

    @Volatile private var cachedEnabled: Boolean? = null
    @Volatile private var cachedImmediateEnabled: Boolean? = null
    @Volatile private var cachedSuggestionsEnabled: Boolean? = null
    @Volatile private var cachedPrefixAutocompleteEnabled: Boolean? = null
    @Volatile private var cachedSuggestionsOnly: Boolean? = null
    @Volatile private var cachedRawJson: String? = null
    @Volatile private var cachedShortcuts: Map<String, ShortcutEntry>? = null
    @Volatile private var cachedCompiledList: List<CompiledShortcut>? = null
    @Volatile private var cachedPrefs: SharedPreferences? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null) {
            cachedEnabled = prefs.getBoolean(PREF_ENABLED, false)
            cachedImmediateEnabled = prefs.getBoolean(PREF_IMMEDIATE, false)
            cachedSuggestionsEnabled = prefs.getBoolean(PREF_SUGGESTIONS, true)
            cachedPrefixAutocompleteEnabled = prefs.getBoolean(PREF_PREFIX_AUTOCOMPLETE, false)
            cachedSuggestionsOnly = prefs.getBoolean(PREF_SUGGESTIONS_ONLY, false)
            cachedRawJson = null
            cachedShortcuts = null
            cachedCompiledList = null
            return@OnSharedPreferenceChangeListener
        }
        when (key) {
            PREF_ENABLED -> cachedEnabled = prefs.getBoolean(PREF_ENABLED, false)
            PREF_IMMEDIATE -> cachedImmediateEnabled = prefs.getBoolean(PREF_IMMEDIATE, false)
            PREF_SUGGESTIONS -> cachedSuggestionsEnabled = prefs.getBoolean(PREF_SUGGESTIONS, true)
            PREF_PREFIX_AUTOCOMPLETE -> cachedPrefixAutocompleteEnabled = prefs.getBoolean(PREF_PREFIX_AUTOCOMPLETE, false)
            PREF_SUGGESTIONS_ONLY -> cachedSuggestionsOnly = prefs.getBoolean(PREF_SUGGESTIONS_ONLY, false)
            PREF_DATA -> {
                cachedRawJson = null
                cachedShortcuts = null
                cachedCompiledList = null
            }
        }
    }

    private fun ensureListener(prefs: SharedPreferences) {
        if (cachedPrefs !== prefs) {
            synchronized(this) {
                if (cachedPrefs !== prefs) {
                    prefs.registerOnSharedPreferenceChangeListener(prefListener)
                    cachedPrefs = prefs
                    cachedEnabled = prefs.getBoolean(PREF_ENABLED, false)
                    cachedImmediateEnabled = prefs.getBoolean(PREF_IMMEDIATE, false)
                    cachedSuggestionsEnabled = prefs.getBoolean(PREF_SUGGESTIONS, true)
                    cachedPrefixAutocompleteEnabled = prefs.getBoolean(PREF_PREFIX_AUTOCOMPLETE, false)
                    cachedSuggestionsOnly = prefs.getBoolean(PREF_SUGGESTIONS_ONLY, false)
                    cachedRawJson = null
                    cachedShortcuts = null
                    cachedCompiledList = null
                }
            }
        }
    }

    fun isEnabled(context: Context): Boolean {
        val prefs = context.prefs()
        ensureListener(prefs)
        return cachedEnabled ?: prefs.getBoolean(PREF_ENABLED, false).also { cachedEnabled = it }
    }

    fun isImmediateEnabled(context: Context): Boolean {
        val prefs = context.prefs()
        ensureListener(prefs)
        return cachedImmediateEnabled ?: prefs.getBoolean(PREF_IMMEDIATE, false).also { cachedImmediateEnabled = it }
    }

    fun isSuggestionsEnabled(context: Context): Boolean {
        val prefs = context.prefs()
        ensureListener(prefs)
        return cachedSuggestionsEnabled ?: prefs.getBoolean(PREF_SUGGESTIONS, true).also { cachedSuggestionsEnabled = it }
    }

    fun isPrefixAutocompleteEnabled(context: Context): Boolean {
        val prefs = context.prefs()
        ensureListener(prefs)
        return cachedPrefixAutocompleteEnabled ?: prefs.getBoolean(PREF_PREFIX_AUTOCOMPLETE, false).also { cachedPrefixAutocompleteEnabled = it }
    }

    fun isSuggestionsOnly(context: Context): Boolean {
        val prefs = context.prefs()
        ensureListener(prefs)
        return cachedSuggestionsOnly ?: prefs.getBoolean(PREF_SUGGESTIONS_ONLY, false).also { cachedSuggestionsOnly = it }
    }

    fun isBackspaceRevertsEnabled(context: Context): Boolean {
        return context.prefs().getBoolean(PREF_BACKSPACE_REVERTS, false)
    }

    data class ShortcutEntry(
        val template: String,
        val prefix: String = "",
        val imageUri: String? = null
    )

    data class ExpandedResult(
        val expandedText: String,
        val prefixLength: Int,
        val matchedString: String,
        val imageUri: String? = null
    )

    private data class CompiledShortcut(
        val key: String,
        val cleanKey: String,
        val isRegex: Boolean,
        val regex: Regex?,
        val entry: ShortcutEntry
    )

    data class SuggestionMatch(
        val template: String,
        val previewLabel: String,
        val prefixLength: Int,
        val key: String,
        val imageUri: String? = null
    )

    private data class RankedSuggestion(
        val isExact: Boolean,
        val specificity: Int,
        val shortcutLength: Int,
        val match: SuggestionMatch
    )

    fun clearCache() {
        synchronized(this) {
            cachedEnabled = null
            cachedImmediateEnabled = null
            cachedSuggestionsEnabled = null
            cachedPrefixAutocompleteEnabled = null
            cachedSuggestionsOnly = null
            cachedRawJson = null
            cachedShortcuts = null
            cachedCompiledList = null
            cachedPrefs = null
        }
    }

    internal fun parseShortcutsJson(jsonStr: String): MutableMap<String, ShortcutEntry> {
        val map = mutableMapOf<String, ShortcutEntry>()
        try {
            val json = JSONObject(jsonStr)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val valueObj = json.get(key)
                if (valueObj is JSONObject) {
                    val template = valueObj.optString("template", "")
                    val prefix = valueObj.optString("prefix", "")
                    val imageUri = valueObj.optString("imageUri", "").takeIf { it.isNotBlank() }
                    map[key] = ShortcutEntry(template, prefix, imageUri)
                } else {
                    map[key] = ShortcutEntry(valueObj.toString(), "")
                }
            }
        } catch (_: java.lang.Exception) {
            // fallback
        }
        return map
    }

    private fun getSnapshotLocked(context: Context): Pair<Map<String, ShortcutEntry>, List<CompiledShortcut>> {
        val prefs = context.prefs()
        ensureListener(prefs)
        cachedShortcuts?.let { shortcuts ->
            cachedCompiledList?.let { compiled -> return shortcuts to compiled }
        }
        synchronized(this) {
            cachedShortcuts?.let { shortcuts ->
                cachedCompiledList?.let { compiled -> return shortcuts to compiled }
            }
            val jsonStr = prefs.getString(PREF_DATA, "{}") ?: "{}"
            val map = parseShortcutsJson(jsonStr)
            val compiled = map.map { (key, entry) ->
                val isRegex = key.startsWith(REGEX_PREFIX)
                val cleanKey = if (isRegex) key.substring(REGEX_PREFIX.length) else key
                val regex = if (isRegex) {
                    try {
                        Regex(cleanKey, RegexOption.IGNORE_CASE)
                    } catch (_: Exception) {
                        null
                    }
                } else null
                CompiledShortcut(key, cleanKey, isRegex, regex, entry)
            }
            cachedRawJson = jsonStr
            cachedShortcuts = map
            cachedCompiledList = compiled
            return map to compiled
        }
    }

    fun getShortcuts(context: Context): Map<String, ShortcutEntry> {
        return getSnapshotLocked(context).first
    }

    fun saveShortcuts(context: Context, map: Map<String, ShortcutEntry>) {
        try {
            val json = JSONObject()
            for ((key, entry) in map) {
                val obj = JSONObject()
                obj.put("template", entry.template)
                obj.put("prefix", entry.prefix)
                if (!entry.imageUri.isNullOrBlank()) {
                    obj.put("imageUri", entry.imageUri)
                }
                json.put(key, obj)
            }
            val jsonStr = json.toString()
            val prefs = context.prefs()
            ensureListener(prefs)
            prefs.edit().putString(PREF_DATA, jsonStr).commit()
            clearCache()
        } catch (e: java.lang.Exception) {
            // fail silently
        }
    }

    fun cleanCitations(text: String): String {
        var cleaned = CITATION_REGEX.replace(text, "")
        cleaned = cleaned.replace(SPACE_PUNCT_REGEX, "$1")
        cleaned = cleaned.replace(MULTI_SPACE_REGEX, " ")
        return cleaned
    }

    fun parseModifierTokens(modifiersString: String): List<String> {
        if (modifiersString.isBlank()) return emptyList()
        val modifierTokens = mutableListOf<String>()
        var currentToken = StringBuilder()
        var parenDepth = 0
        for (ch in modifiersString) {
            if (ch == '(') parenDepth++
            else if (ch == ')') parenDepth--
            if (ch == ':' && parenDepth == 0) {
                if (currentToken.isNotBlank()) modifierTokens.add(currentToken.toString().trim())
                currentToken = StringBuilder()
            } else {
                currentToken.append(ch)
            }
        }
        if (currentToken.isNotBlank()) modifierTokens.add(currentToken.toString().trim())
        return modifierTokens
    }

    fun resolveDateWithModifiers(date: Date, mods: String?): String {
        if (mods.isNullOrBlank()) {
            return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
        }
        val tokens = parseModifierTokens(mods)
        var formatPattern: String? = null
        var isNamedFormat = false
        var namedFormatType = ""
        val textModifiers = mutableListOf<String>()

        val stringModifiers = setOf(
            "clean", "nocite", "singleline", "oneline", "trim",
            "lower", "upper", "title", "slug", "kebab", "snake",
            "camel", "unquote", "nourl"
        )

        for (token in tokens) {
            when {
                token.startsWith("format(", ignoreCase = true) && token.endsWith(")") -> {
                    formatPattern = token.substring(7, token.length - 1).trim()
                }
                token.equals("short", ignoreCase = true) ||
                token.equals("medium", ignoreCase = true) ||
                token.equals("long", ignoreCase = true) ||
                token.equals("full", ignoreCase = true) ||
                token.equals("iso", ignoreCase = true) -> {
                    isNamedFormat = true
                    namedFormatType = token.lowercase(Locale.US)
                }
                stringModifiers.contains(token.lowercase(Locale.US)) ||
                token.startsWith("replace(", ignoreCase = true) -> {
                    textModifiers.add(token)
                }
                else -> {
                    val isValid = runCatching { SimpleDateFormat(token, Locale.getDefault()) }.isSuccess
                    if (isValid && formatPattern == null) {
                        formatPattern = token
                    } else {
                        textModifiers.add(token)
                    }
                }
            }
        }

        var dateString = when {
            formatPattern != null -> {
                runCatching { SimpleDateFormat(formatPattern, Locale.getDefault()).format(date) }
                    .getOrElse { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date) }
            }
            isNamedFormat -> {
                when (namedFormatType) {
                    "short" -> java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, Locale.getDefault()).format(date)
                    "medium" -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.getDefault()).format(date)
                    "long" -> java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, Locale.getDefault()).format(date)
                    "full" -> java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL, Locale.getDefault()).format(date)
                    "iso" -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
                    else -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
                }
            }
            else -> {
                SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
            }
        }

        if (textModifiers.isNotEmpty()) {
            dateString = applyModifiers(dateString, textModifiers.joinToString(":"))
        }
        return dateString
    }

    fun applyModifiers(input: String, modifiersString: String): String {
        if (modifiersString.isBlank()) return input
        var text = input
        val modifierTokens = parseModifierTokens(modifiersString)

        for (mod in modifierTokens) {
            text = when {
                mod.equals("clean", ignoreCase = true) || mod.equals("nocite", ignoreCase = true) -> cleanCitations(text)
                mod.equals("singleline", ignoreCase = true) || mod.equals("oneline", ignoreCase = true) -> text.replace(NEWLINE_REGEX, " ")
                mod.equals("trim", ignoreCase = true) -> text.trim()
                mod.equals("lower", ignoreCase = true) -> text.lowercase(Locale.getDefault())
                mod.equals("upper", ignoreCase = true) -> text.uppercase(Locale.getDefault())
                mod.equals("title", ignoreCase = true) -> text.split(WHITESPACE_REGEX).joinToString(" ") { word ->
                    word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                }
                mod.equals("slug", ignoreCase = true) || mod.equals("kebab", ignoreCase = true) -> {
                    text.trim().lowercase(Locale.getDefault())
                        .replace(NON_ALPHANUM_DASH_REGEX, "")
                        .replace(SPACE_UNDERSCORE_REGEX, "-")
                        .replace(MULTI_DASH_REGEX, "-")
                }
                mod.equals("snake", ignoreCase = true) -> {
                    text.trim().lowercase(Locale.getDefault())
                        .replace(NON_ALPHANUM_REGEX, "")
                        .replace(SPACE_DASH_REGEX, "_")
                        .replace(MULTI_UNDERSCORE_REGEX, "_")
                }
                mod.equals("camel", ignoreCase = true) -> {
                    val words = text.trim().split(SPACE_UNDERSCORE_DASH_REGEX)
                    words.mapIndexed { index, w ->
                        if (index == 0) w.lowercase(Locale.getDefault())
                        else w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                    }.joinToString("")
                }
                mod.equals("unquote", ignoreCase = true) -> {
                    var trimmed = text.trim()
                    if (trimmed.length >= 2 && trimmed.first() == trimmed.last() && trimmed.first() in "\"'") {
                        trimmed = trimmed.substring(1, trimmed.length - 1)
                    }
                    trimmed
                }
                mod.equals("nourl", ignoreCase = true) -> text.replace(URL_REGEX, "").replace(TWO_OR_MORE_SPACES_REGEX, " ")
                mod.startsWith("replace(", ignoreCase = true) && mod.endsWith(")") -> {
                    val inner = mod.substring(8, mod.length - 1)
                    val parts = inner.split(",", limit = 2)
                    if (parts.isNotEmpty()) {
                        val pattern = parts[0].trim()
                        val replacement = if (parts.size > 1) parts[1] else ""
                        try {
                            text.replace(Regex(pattern), replacement)
                        } catch (_: Exception) {
                            text
                        }
                    } else text
                }
                else -> text
            }
        }
        return text
    }

    /** like take, but does not keep half of a surrogate pair (emoji) at the end */
    internal fun takeWholeCharacters(text: String, maxLength: Int): String {
        val cutsPair = text.length > maxLength && Character.isSurrogatePair(text[maxLength - 1], text[maxLength])
        return text.take(if (cutsPair) maxLength - 1 else maxLength)
    }

    private fun getClipboardText(context: Context): String {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard?.hasPrimaryClip() == true) {
                val rawText = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                takeWholeCharacters(rawText, 5000)
            } else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun expand(template: String, context: Context): String {
        var result = template

        // tab character, e.g. for columns in a table
        if (result.contains("%tab%")) result = result.replace("%tab%", "\t")

        // Resolve %date[:modifiers]%
        if (result.contains("%date")) {
            result = DATE_REGEX.replace(result) { match ->
                val mods = match.groups[1]?.value
                resolveDateWithModifiers(Date(), mods)
            }
        }

        // Resolve %time%
        if (result.contains("%time%")) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            result = result.replace("%time%", timeStr)
        }

        // Resolve %day%
        if (result.contains("%day%")) {
            val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(Date())
            result = result.replace("%day%", dayStr)
        }

        // Resolve %time12%
        if (result.contains("%time12%")) {
            val time12Str = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            result = result.replace("%time12%", time12Str)
        }

        // Resolve %month%
        if (result.contains("%month%")) {
            val monthStr = SimpleDateFormat("MMMM", Locale.getDefault()).format(Date())
            result = result.replace("%month%", monthStr)
        }

        // Resolve %year%
        if (result.contains("%year%")) {
            val yearStr = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
            result = result.replace("%year%", yearStr)
        }

        // Resolve %week%
        if (result.contains("%week%")) {
            val weekStr = SimpleDateFormat("w", Locale.getDefault()).format(Date())
            result = result.replace("%week%", weekStr)
        }

        // Resolve %battery%
        if (result.contains("%battery%")) {
            val batteryStr = try {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
                val level = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (level != -1) "$level%" else ""
            } catch (e: Exception) {
                ""
            }
            result = result.replace("%battery%", batteryStr)
        }

        // Resolve %language%
        if (result.contains("%language%")) {
            val imeManager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            val activeSubtype = imeManager?.currentInputMethodSubtype
            val languageStr = activeSubtype?.getDisplayName(context, context.packageName, context.applicationInfo)?.toString()
                ?: Locale.getDefault().getDisplayName(Locale.getDefault())
            result = result.replace("%language%", languageStr)
        }

        // Resolve %greeting%
        if (result.contains("%greeting%")) {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val greeting = when (hour) {
                in 5..11 -> context.getString(R.string.text_expander_greeting_morning)
                in 12..16 -> context.getString(R.string.text_expander_greeting_afternoon)
                in 17..21 -> context.getString(R.string.text_expander_greeting_evening)
                else -> context.getString(R.string.text_expander_greeting_night)
            }
            result = result.replace("%greeting%", greeting)
        }

        // Resolve %tomorrow[:modifiers]%
        if (result.contains("%tomorrow")) {
            val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, 1) }
            result = TOMORROW_REGEX.replace(result) { match ->
                val mods = match.groups[1]?.value
                resolveDateWithModifiers(cal.time, mods)
            }
        }

        // Resolve %bullets% with optional count
        if (result.contains("%bullets")) {
            result = BULLETS_REGEX.replace(result) { match ->
                val count = match.groups[1]?.value?.toIntOrNull() ?: 3
                if (count <= 0) ""
                else {
                    val sb = java.lang.StringBuilder()
                    sb.append("• %cursor%")
                    for (i in 2..count) {
                        sb.append("\n• ")
                    }
                    sb.toString()
                }
            }
        }

        // Resolve %list% with optional count
        if (result.contains("%list")) {
            result = LIST_REGEX.replace(result) { match ->
                val count = match.groups[1]?.value?.toIntOrNull() ?: 3
                if (count <= 0) ""
                else {
                    val sb = java.lang.StringBuilder()
                    sb.append("1. %cursor%")
                    for (i in 2..count) {
                        sb.append("\n$i. ")
                    }
                    sb.toString()
                }
            }
        }

        // Clipboard text goes in last, so it isn't searched for placeholders
        // Resolve %clipboard_clean% / %clipboard_nocite% aliases
        if (result.contains("%clipboard_clean%") || result.contains("%clipboard_nocite%")) {
            val cleanClip = cleanCitations(getClipboardText(context))
            result = result.replace("%clipboard_clean%", cleanClip).replace("%clipboard_nocite%", cleanClip)
        }

        // Resolve %clipboard[:modifiers]%
        if (result.contains("%clipboard")) {
            result = CLIPBOARD_REGEX.replace(result) { match ->
                val mods = match.groups[1]?.value
                val rawClip = getClipboardText(context)
                if (mods != null) applyModifiers(rawClip, mods) else rawClip
            }
        }

        return result
    }

    fun isPrefixOfNonRegexShortcut(
        word: String,
        textBeforeCursor: String,
        context: Context,
    ): Boolean =
        getShortcuts(context).any { (key, entry) ->
            if (key.startsWith(REGEX_PREFIX) || key.length < entry.prefix.length) {
                false
            } else {
                val shortcut = key.substring(entry.prefix.length)
                !shortcut.equals(word, ignoreCase = true) &&
                    shortcut.startsWith(word, ignoreCase = true) &&
                    textBeforeCursor.endsWith(entry.prefix + word, ignoreCase = true)
            }
        }

    private val TEMPLATE_REFERENCE_REGEX = Regex("""\\[\s\S]?|\$[{0-9]?""")

    /** Keeps the `$1` of existing groups, and makes any other `$` (like in "$50") plain text instead of an error. */
    private fun safeTemplate(regex: Regex, template: String): String {
        val groups = regex.toPattern().matcher("").groupCount()
        return TEMPLATE_REFERENCE_REGEX.replace(template) {
            val reference = it.value
            val isValid = reference.length == 2 && (reference[0] == '\\' || (reference[1].digitToIntOrNull() ?: 0) <= groups)
            if (isValid) reference else "\\" + reference
        }
    }

    fun getExpandedWordForTyped(word: String?, textBeforeCursor: String?, context: Context): ExpandedResult? {
        if (textBeforeCursor == null || !isEnabled(context)) return null
        val compiledList = getSnapshotLocked(context).second
        val fullText = if (word != null && !textBeforeCursor.endsWith(word, ignoreCase = true)) {
            textBeforeCursor + word
        } else {
            textBeforeCursor
        }
        
        for (item in compiledList) {
            val entry = item.entry
            if (item.isRegex) {
                val regex = item.regex ?: continue
                val prefix = entry.prefix
                if (word != null) {
                    if (regex.matches(fullText)) {
                        try {
                            val replaced = regex.replace(fullText, safeTemplate(regex, entry.template))
                            val prefixLength = if (fullText.length > word.length) fullText.length - word.length else prefix.length
                            return ExpandedResult(expand(replaced, context), prefixLength, fullText, entry.imageUri?.takeIf { it.isNotBlank() })
                        } catch (e: java.lang.Exception) {
                            // ignore
                        }
                    }
                }
                try {
                    val match = regex.findAll(fullText).lastOrNull { it.range.last == fullText.length - 1 }
                    if (match != null && match.value.isNotEmpty()) {
                        val matchedString = match.value
                        val replaced = regex.replace(matchedString, safeTemplate(regex, entry.template))
                        // a match on only the end of the word keeps the start, as the whole word gets replaced
                        if (word != null && word.length > matchedString.length) {
                            val head = word.dropLast(matchedString.length)
                            return ExpandedResult(head + expand(replaced, context), 0, word, entry.imageUri?.takeIf { it.isNotBlank() })
                        }
                        val extraPrefix = if (word != null && matchedString.endsWith(word, ignoreCase = true)) {
                            matchedString.length - word.length
                        } else 0
                        val effectivePrefixLength = maxOf(prefix.length, extraPrefix)
                        return ExpandedResult(expand(replaced, context), effectivePrefixLength, matchedString, entry.imageUri?.takeIf { it.isNotBlank() })
                    }
                } catch (e: java.lang.Exception) {
                    // ignore
                }
            } else {
                val prefix = entry.prefix
                val expectedSuffix = item.cleanKey
                val matchesWord = word == null
                    || expectedSuffix.equals(prefix + word, ignoreCase = true)
                    || (expectedSuffix.endsWith(word, ignoreCase = true) && textBeforeCursor.endsWith(expectedSuffix, ignoreCase = true))
                if (matchesWord && textBeforeCursor.endsWith(expectedSuffix, ignoreCase = true)) {
                    if (word == null && prefix.isEmpty() && textBeforeCursor.length > expectedSuffix.length) {
                        val prevChar = textBeforeCursor[textBeforeCursor.length - expectedSuffix.length - 1]
                        if (Character.isLetterOrDigit(prevChar)) {
                            continue
                        }
                    }
                    val effectivePrefixLength = if (word != null && expectedSuffix.endsWith(word, ignoreCase = true)) {
                        expectedSuffix.length - word.length
                    } else {
                        prefix.length
                    }
                    return ExpandedResult(expand(entry.template, context), effectivePrefixLength, expectedSuffix, entry.imageUri?.takeIf { it.isNotBlank() })
                }
            }
        }
        return null
    }

    fun getExpandedWord(word: String?, context: Context): String? {
        if (word == null || !isEnabled(context)) return null
        val shortcuts = getShortcuts(context)
        val entry = shortcuts[word] ?: shortcuts[word.lowercase(Locale.getDefault())]
        if (entry != null && entry.prefix.isEmpty()) {
            return expand(entry.template, context)
        }
        return null
    }

    private const val MIN_SUGGESTION_MATCHES = 3

    fun getMatchingSuggestions(
        typedWord: String,
        textBeforeCursor: String,
        context: Context,
        suggestionsInStrip: Int = MIN_SUGGESTION_MATCHES
    ): List<SuggestionMatch> {
        if (!isEnabled(context) || !isSuggestionsEnabled(context) || typedWord.isEmpty()) {
            return emptyList()
        }
        val prefixAutocomplete = isPrefixAutocompleteEnabled(context)
        val compiledList = getSnapshotLocked(context).second
        val matches = mutableListOf<RankedSuggestion>()

        for (item in compiledList) {
            val entry = item.entry
            if (item.isRegex) {
                val regex = item.regex ?: continue
                try {
                    val match = regex.findAll(textBeforeCursor).lastOrNull { it.range.last == textBeforeCursor.length - 1 }
                    if (match != null && match.value.isNotEmpty()) {
                        val isImage = !entry.imageUri.isNullOrBlank()
                        val label = if (isImage) {
                            if (entry.template.isNotBlank()) formatPreview(entry.template) else ""
                        } else {
                            formatPreview(regex.replace(match.value, safeTemplate(regex, entry.template)))
                        }
                        // picking replaces the typed word: keep what's before the match, and remove what's before the word
                        val head = if (isImage) "" else typedWord.dropLast(match.value.length)
                        val template = if (isImage) entry.template else head + regex.replace(match.value, safeTemplate(regex, entry.template))
                        val prefixLength = maxOf(0, match.value.length - typedWord.length)
                        matches.add(
                            RankedSuggestion(
                                isExact = true,
                                specificity = match.value.length,
                                shortcutLength = item.cleanKey.length,
                                match = SuggestionMatch(template, label, prefixLength, item.cleanKey, entry.imageUri?.takeIf { it.isNotBlank() })
                            )
                        )
                    }
                } catch (_: Exception) {}
            } else {
                val prefix = entry.prefix
                val hasStoredPrefix = prefix.isNotEmpty() && item.cleanKey.startsWith(prefix)
                val shortcut = if (hasStoredPrefix) item.cleanKey.substring(prefix.length) else item.cleanKey
                val fullTrigger = if (hasStoredPrefix) item.cleanKey else prefix + item.cleanKey
                val matchesWithPrefix = prefix.isNotEmpty() &&
                    typedWord.startsWith(prefix, ignoreCase = true) &&
                    textBeforeCursor.endsWith(typedWord, ignoreCase = true)
                val matchesWithoutPrefix = if (prefix.isEmpty()) {
                    true
                } else {
                    textBeforeCursor.endsWith(prefix + typedWord, ignoreCase = true)
                }
                if (matchesWithPrefix || matchesWithoutPrefix) {
                    val target = if (matchesWithPrefix) fullTrigger else shortcut
                    val isImage = !entry.imageUri.isNullOrBlank()

                    val symbolPrefixLen = if (prefix.isEmpty() && shortcut.length > typedWord.length) {
                        val nonWordPrefix = shortcut.takeWhile { !Character.isLetterOrDigit(it) }
                        if (nonWordPrefix.isNotEmpty() &&
                            textBeforeCursor.endsWith(nonWordPrefix + typedWord, ignoreCase = true) &&
                            shortcut.startsWith(nonWordPrefix + typedWord, ignoreCase = true)
                        ) {
                            nonWordPrefix.length
                        } else 0
                    } else 0

                    val isExactMatch = target.equals(typedWord, ignoreCase = true) ||
                        (prefix.isEmpty() && textBeforeCursor.endsWith(shortcut, ignoreCase = true)
                            && !isEndOfLongerWord(textBeforeCursor, shortcut))

                    val isMatch = when {
                        isExactMatch -> true
                        // Explicitly prefixed text shortcuts always autocomplete; prefixed images autocomplete when enabled.
                        prefix.isNotEmpty() -> (!isImage || prefixAutocomplete) &&
                            target.length >= typedWord.length &&
                            target.startsWith(typedWord, ignoreCase = true)
                        // Symbol-prefixed unprefixed shortcuts (e.g. "@gmail" when typing "@gm")
                        symbolPrefixLen > 0 -> prefixAutocomplete &&
                            (typedWord.length + symbolPrefixLen) >= 2 &&
                            shortcut.length >= (typedWord.length + symbolPrefixLen) &&
                            shortcut.startsWith(shortcut.take(symbolPrefixLen) + typedWord, ignoreCase = true)
                        // Unprefixed text and image shortcuts autocomplete after 2+ chars only when the setting toggle is enabled.
                        else -> prefixAutocomplete && typedWord.length >= 2 && target.startsWith(typedWord, ignoreCase = true)
                    }
                    if (isMatch) {
                        val prefixLen = if (!matchesWithPrefix && prefix.isNotEmpty()) {
                            prefix.length
                        } else if (symbolPrefixLen > 0) {
                            symbolPrefixLen
                        } else {
                            0
                        }
                        val label = if (isImage) {
                            if (entry.template.isNotBlank()) formatPreview(entry.template) else ""
                        } else {
                            // a blank expansion (e.g. only a line break) would give an empty chip
                            formatPreview(entry.template).ifEmpty { shortcut }
                        }
                        matches.add(
                            RankedSuggestion(
                                isExact = isExactMatch,
                                // Prefer prefixed exact matches (e.g. ";addr") over unprefixed ones when the prefix was typed.
                                specificity = if (isExactMatch) fullTrigger.length else prefix.length,
                                shortcutLength = shortcut.length,
                                match = SuggestionMatch(entry.template, label, prefixLen, shortcut, entry.imageUri?.takeIf { it.isNotBlank() })
                            )
                        )
                    }
                }
            }
        }
        matches.sortWith(
            compareByDescending<RankedSuggestion> { it.isExact }
                .thenByDescending { it.specificity }
                .thenBy { it.shortcutLength }
        )
        // with fewer slots in the strip, the remaining matches are still reachable in more suggestions
        return matches.take(maxOf(suggestionsInStrip, MIN_SUGGESTION_MATCHES)).map { it.match }
    }

    /** Whether [shortcut] at the end of [text] is only the last part of a word, like "ok" in "book" */
    private fun isEndOfLongerWord(text: String, shortcut: String): Boolean {
        val start = text.length - shortcut.length
        if (start <= 0 || !Character.isLetterOrDigit(shortcut.codePointAt(0))) return false
        val previous = text.codePointBefore(start)
        val type = Character.getType(previous)
        if (!Character.isLetterOrDigit(previous) && type != Character.NON_SPACING_MARK.toInt()
            && type != Character.COMBINING_SPACING_MARK.toInt()) return false
        // scripts without spaces between words
        return !Character.isIdeographic(previous) && previous !in 0x3040..0x30FF // Hiragana, Katakana
            && noSpaceScripts.none { ScriptUtils.isLetterPartOfScript(previous, it) }
    }

    private val noSpaceScripts =
        listOf(ScriptUtils.SCRIPT_THAI, ScriptUtils.SCRIPT_LAO, ScriptUtils.SCRIPT_KHMER, ScriptUtils.SCRIPT_MYANMAR)

    private fun formatPreview(template: String): String {
        var preview = template.replace('\n', ' ').replace('\r', ' ').trim()
        preview = preview.replace("%cursor%", "").replace(Regex("""%cursor_\d+?%"""), "")
        if (preview.length > 28) {
            preview = takeWholeCharacters(preview, 27) + "…"
        }
        return preview
    }
}
