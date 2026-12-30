package helium314.keyboard.latin.utils

import android.content.Context
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.keyboard.internal.keyboard_parser.TypingMode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.SimplePopups
import helium314.keyboard.keyboard.internal.keyboard_parser.getOrCreate
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults.default
import helium314.keyboard.latin.utils.LayoutType.Companion.folder
import helium314.keyboard.latin.utils.ScriptUtils.script
import java.io.File
import java.util.Locale

// for layouts provided by the app
object LayoutUtils {
    /** Japanese 12-key kana grid, see [helium314.keyboard.keyboard.internal.keyboard_parser.KeyboardParser] */
    const val JAPANESE_12KEY = "japanese_12key"
    internal const val TWO_HANDS_PREFIX = "thumbkey_twohands_"
    internal const val TWO_HANDS = TWO_HANDS_PREFIX + "english"

    fun getAvailableLayouts(layoutType: LayoutType, context: Context, locale: Locale? = null): Collection<String> {
        if (layoutType != LayoutType.MAIN) {
            if (layoutType.name.startsWith("CUSTOM")) return emptyList()
            return context.assets.list(layoutType.folder)?.map { it.substringBefore(".") }.orEmpty()
        }
        if (locale == null)
            return SubtypeSettings.getAllAvailableSubtypes()
                .mapTo(HashSet()) { it.mainLayoutNameOrQwerty().substringBefore("+") }
                .apply {
                    addAll(context.resources.getStringArray(R.array.predefined_layouts))
                    if (!BuildConfig.FLICK) remove(TWO_HANDS)
                    add("tamil_v4")
                    add(JAPANESE_12KEY)
                }
        val layouts = SubtypeSettings.getResourceSubtypesForLocale(locale).mapNotNullTo(mutableSetOf()) { it.mainLayoutName() }
        if (locale.script() == ScriptUtils.SCRIPT_LATIN)
            layouts.addAll(context.resources.getStringArray(R.array.predefined_layouts))
        if (locale.language == "ta" || locale.script() == ScriptUtils.SCRIPT_TAMIL)
            layouts.add("tamil_v4")
        if (locale.language == "ja")
            layouts.add(JAPANESE_12KEY)
        if (!BuildConfig.FLICK) layouts.remove(TWO_HANDS)
        return layouts
    }

    fun getLMainLayoutsForLocales(locales: List<Locale>, context: Context): Collection<String> =
        locales.flatMapTo(HashSet()) { getAvailableLayouts(LayoutType.MAIN, context, it) }.sorted()

    /** gets content for built-in (non-custom) layout [layoutName], with fallback to qwerty */
    fun getContent(layoutType: LayoutType, layoutName: String, context: Context): String {
        if (layoutType.name.startsWith("CUSTOM")) {
            return getContent(LayoutType.SYMBOLS, "symbols", context)
        }
        val layouts = context.assets.list(layoutType.folder) ?: emptyArray()
        val prefix = "$layoutName."
        val file = layouts.firstOrNull { it.startsWith(prefix) }
            ?: layouts.first { it.startsWith(layoutType.default) }
        return context.assets.open(layoutType.folder + File.separator + file).reader().use { it.readText() }
    }

    fun getContentWithPlus(mainLayoutName: String, locale: Locale, context: Context): String {
        val content = getContent(LayoutType.MAIN, mainLayoutName.substringBefore("+"), context)
        if (!mainLayoutName.endsWith("+"))
            return content
        // the stuff below will not work if we add "+" layouts in json format
        // ideally we should serialize keyData to json to solve this
        val body = TypingMode.body(content)
        val header = content.dropLast(body.length)
        val rows = getSimpleRowStrings(body)
        val localeKeyboardInfos = getOrCreate(context, locale)
        return header + rows.mapIndexed { i, row ->
            val extraKeys = localeKeyboardInfos.getExtraKeys(i + 1) ?: return@mapIndexed row
            val rowList = row.split("\n").filterNot { it.isEmpty() }.toMutableList()
            extraKeys.forEach { key ->
                val popups = (key.popup as? SimplePopups)?.popupKeys?.joinToString(" ")
                    ?.takeIf { it.isNotEmpty() }?.let { " $it" } ?: ""
                rowList.add(key.label + popups)
            }
            rowList.joinToString("\n")
        }.joinToString("\n\n")
    }

    fun getSimpleRowStrings(layoutContent: String): List<String> =
        layoutContent.replace("\r\n", "\n").split(doubleNewlineRegex).filter { it.isNotBlank() }
}

private val doubleNewlineRegex = "\\n\\s*\\n".toRegex()
