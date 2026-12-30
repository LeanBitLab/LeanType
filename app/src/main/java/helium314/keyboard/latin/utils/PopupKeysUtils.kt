// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.internal.KeySpecParser
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel.rtlLabel
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.PopupSet
import helium314.keyboard.latin.common.Constants.Separators

const val POPUP_KEYS_NUMBER = "number"
private const val POPUP_KEYS_LANGUAGE_PRIORITY = "language_priority"
const val POPUP_KEYS_LAYOUT = "layout"
private const val POPUP_KEYS_SYMBOLS = "symbols"
private const val POPUP_KEYS_MORE_SYMBOLS = "more_symbols" // not in the defaults, see withMoreSymbols
private const val POPUP_KEYS_LANGUAGE = "language"
const val POPUP_KEYS_LABEL_DEFAULT = POPUP_KEYS_NUMBER + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LANGUAGE_PRIORITY +
        Separators.KV + false + Separators.ENTRY + POPUP_KEYS_LAYOUT + Separators.KV + true + Separators.ENTRY +
        POPUP_KEYS_SYMBOLS + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LANGUAGE + Separators.KV + false
const val POPUP_KEYS_ORDER_DEFAULT = POPUP_KEYS_LANGUAGE_PRIORITY + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_NUMBER +
        Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LAYOUT + Separators.KV + true + Separators.ENTRY +
        POPUP_KEYS_SYMBOLS + Separators.KV + true + Separators.ENTRY + POPUP_KEYS_LANGUAGE + Separators.KV + true

private val allPopupKeyTypes = listOf(POPUP_KEYS_NUMBER, POPUP_KEYS_LAYOUT, POPUP_KEYS_SYMBOLS, POPUP_KEYS_LANGUAGE, POPUP_KEYS_LANGUAGE_PRIORITY)

fun createPopupKeysArray(popupSet: PopupSet<*>?, params: KeyboardParams, label: String,
    layoutPopups: Collection<String>?, autoPopup: Boolean): Array<String>? {
    // An automatic long press on a directional key must not pick up an unrelated accent.
    // often PopupKeys are empty, so we want to avoid unnecessarily creating sets
    val popupKeysDelegate = lazy { mutableSetOf<String>() }
    val popupKeys by popupKeysDelegate
    val baseTypes = if (params.mId.isAlphabetKeyboard) params.mPopupKeyTypes else allPopupKeyTypes
    // hex layouts and kana grids need their layout popups even if the user turned them off: the kana grid can't be typed without
    val types = if (params.isHexagonal || params.mId.isKanaGrid) {
        listOf(POPUP_KEYS_LAYOUT) + (baseTypes - POPUP_KEYS_LAYOUT)
    } else {
        baseTypes
    }
    types.forEach { type ->
        when (type) {
            POPUP_KEYS_NUMBER -> popupSet?.numberLabel?.let { popupKeys.add(it) }
            POPUP_KEYS_LAYOUT -> layoutPopups?.let { popupKeys.addAll(it) }
            POPUP_KEYS_SYMBOLS -> popupSet?.symbols?.let { popupKeys.addAll(it) }
            POPUP_KEYS_MORE_SYMBOLS -> popupSet?.moreSymbols?.let { popupKeys.addAll(it) }
            POPUP_KEYS_LANGUAGE -> if (!autoPopup) params.mLocaleKeyboardInfos.getPopupKeys(label)?.let { popupKeys.addAll(it) }
            POPUP_KEYS_LANGUAGE_PRIORITY -> if (!autoPopup) params.mLocaleKeyboardInfos.getPriorityPopupKeys(label)?.let { popupKeys.addAll(it) }
        }
    }
    if (!popupKeysDelegate.isInitialized() || popupKeys.isEmpty())
        return null
    if (params.mId.locale.language == "fa" && label == "ا") {
        popupKeys.remove("&")
    }
    val fco = popupKeys.firstOrNull { it.startsWith(Key.POPUP_KEYS_FIXED_ORDER) }
    if (fco != null) {
        val actualKeyCount = popupKeys.count { !it.startsWith("!") || !it.endsWith("!") }
        val fcoCols = fco.substringAfter(Key.POPUP_KEYS_FIXED_ORDER).toIntOrNull()
        if (fcoCols != null && fcoCols >= actualKeyCount - 1 && fcoCols != actualKeyCount) {
            val tmp = popupKeys.toList()
            popupKeys.clear()
            popupKeys.add("${Key.POPUP_KEYS_FIXED_ORDER}$actualKeyCount")
            popupKeys.addAll(tmp.filterNot { it.startsWith(Key.POPUP_KEYS_FIXED_ORDER) })
        }
    }
    if (popupKeys.size > 1 && (label == "(" || label == ")")) { // add fixed column order for that case (typically other variants of brackets / parentheses
        // not really fast, but no other way to add first in a LinkedHashSet
        val tmp = popupKeys.toList()
        popupKeys.clear()
        popupKeys.add("${Key.POPUP_KEYS_FIXED_ORDER}${tmp.size}")
        popupKeys.addAll(tmp)
    }
    // autoColumnOrder should be fine

    val array = popupKeys.toTypedArray()
    for (i in array.indices) {
        array[i] = transformLabel(array[i], params)
    }
    return array
}

fun getHintLabel(popupSet: PopupSet<*>?, params: KeyboardParams, label: String,
    layoutPopups: Collection<String>?): String? {
    if (params.mId.isAlphabetKeyboard
        && (label == "." || label == KeyLabel.PERIOD || label == params.mLocaleKeyboardInfos.labelPeriod)
        && params.mLocaleKeyboardInfos.labelPeriodHint != null
    ) {
        return params.mLocaleKeyboardInfos.labelPeriodHint
    }
    var hintLabel: String? = null
    val sources = if (params.isHexagonal) {
        listOf(POPUP_KEYS_LAYOUT) + (params.mPopupKeyLabelSources - POPUP_KEYS_LAYOUT)
    } else {
        params.mPopupKeyLabelSources
    }
    for (type in sources) {
        when (type) {
            POPUP_KEYS_NUMBER -> popupSet?.numberLabel?.let { hintLabel = it }
            POPUP_KEYS_LAYOUT -> layoutPopups?.let { hintLabel = it.firstOrNull() }
            POPUP_KEYS_SYMBOLS, POPUP_KEYS_MORE_SYMBOLS -> (if (type == POPUP_KEYS_SYMBOLS) popupSet?.symbols else popupSet?.moreSymbols)?.let {
                val filtered = if (params.mId.locale.language == "fa" && label == "ا") it.filterNot { s -> s == "&" } else it
                hintLabel = filtered.firstOrNull()
            }
            POPUP_KEYS_LANGUAGE -> params.mLocaleKeyboardInfos.getPopupKeys(label)?.let { hintLabel = it.firstOrNull() }
            POPUP_KEYS_LANGUAGE_PRIORITY -> params.mLocaleKeyboardInfos.getPriorityPopupKeys(label)?.let { hintLabel = it.firstOrNull() }
        }
        if (hintLabel != null) break
    }
    if (hintLabel in toolbarKeyStrings.values || hintLabel.isNullOrEmpty())
        return null // better show nothing instead of the toolbar key label

    return KeySpecParser.getLabel(transformLabel(hintLabel, params))
        // avoid e.g. !autoOrder! as label
        //  this will avoid having labels on comma and period keys
        ?.takeIf { label -> !label.startsWith("!") || label.count { it == '!' } != 2 } // excluding the special labels
}

fun transformLabel(label: String, params: KeyboardParams): String =
    if (label.startsWith("$$$")) { // currency keys, todo: handing is similar to textKeyData, could it be merged?
        if (label == "$$$") {
            if (params.mId.passwordInput()) "$"
            else params.mLocaleKeyboardInfos.currencyKey.first
        } else {
            val index = label.substringAfter("$$$").toIntOrNull()
            if (index != null && index in 1..5)
                params.mLocaleKeyboardInfos.currencyKey.second[index - 1]
            else label
        }
    } else if (params.mId.mSubtype.isRtlSubtype) {
        label.rtlLabel(params)
    } else label

/**
 * "Symbols" used to include the ones of the "More symbols" layout (#1124). An order without that entry gets it right
 * after "Symbols" and in the same state, so orders saved before (also per language and in backups) work as they did.
 */
fun withMoreSymbols(order: String): String {
    val entries = order.split(Separators.ENTRY)
    if (entries.any { it.startsWith(POPUP_KEYS_MORE_SYMBOLS + Separators.KV) }) return order
    return entries.flatMap {
        if (it.startsWith(POPUP_KEYS_SYMBOLS + Separators.KV))
            listOf(it, POPUP_KEYS_MORE_SYMBOLS + Separators.KV + it.substringAfter(Separators.KV))
        else listOf(it)
    }.joinToString(Separators.ENTRY)
}

/** returns a list of enabled popup keys */
fun getEnabledPopupKeys(string: String): List<String> {
    return withMoreSymbols(string).split(Separators.ENTRY).mapNotNull {
        val split = it.split(Separators.KV)
        if (split.last() == "true") split.first() else null
    }
}
