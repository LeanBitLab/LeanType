// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal.keyboard_parser

import android.content.Context
import android.content.res.Configuration
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Key.KeyParams
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.internal.KeyboardBottomRowGeometry
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyData
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyType
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.SimplePopups
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.TextKeyData
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.isEmoji
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.POPUP_KEYS_LAYOUT
import helium314.keyboard.latin.utils.POPUP_KEYS_NUMBER
import helium314.keyboard.latin.utils.replaceFirst
import helium314.keyboard.latin.utils.splitAt
import helium314.keyboard.latin.utils.sumOf
import kotlin.math.roundToInt

/**
 * Abstract parser class that handles creation of keyboard from [KeyData] arranged in rows,
 * provided by the extending class.
 *
 * Functional keys are pre-defined and can't be changed, with exception of comma, period and similar
 * keys in symbol layouts.
 * By default, all normal keys have the same width and flags, which may cause issues with the
 * requirements of certain non-latin languages.
 */
class KeyboardParser(private val params: KeyboardParams, private val context: Context) {
    private val defaultLabelFlags = when {
        params.mId.isAlphabetKeyboard -> params.mLocaleKeyboardInfos.labelFlags
        // reproduce the no-hints in symbol layouts
        // todo: add setting? or put it in TextKeyData to happen only if no label flags specified explicitly?
        params.mId.isAlphaOrSymbolKeyboard -> Key.LABEL_FLAGS_DISABLE_HINT_LABEL
        else -> 0
    }

    fun parseLayout(): ArrayList<ArrayList<KeyParams>> {
        params.readAttributes(context, null)

        // todo: maybe determine layoutType earlier, and to less stuff based on elementId
        val layoutType = when (params.mId.mElementId) {
            KeyboardId.ELEMENT_SYMBOLS -> LayoutType.SYMBOLS
            KeyboardId.ELEMENT_SYMBOLS_SHIFTED -> LayoutType.MORE_SYMBOLS
            KeyboardId.ELEMENT_PHONE -> LayoutType.PHONE
            KeyboardId.ELEMENT_PHONE_SYMBOLS -> LayoutType.PHONE_SYMBOLS
            KeyboardId.ELEMENT_NUMBER -> LayoutType.NUMBER
            KeyboardId.ELEMENT_NUMPAD -> if (Settings.getValues().mDisplayOrientation == Configuration.ORIENTATION_LANDSCAPE)
                LayoutType.NUMPAD_LANDSCAPE else LayoutType.NUMPAD
            KeyboardId.ELEMENT_EMOJI_BOTTOM_ROW -> LayoutType.EMOJI_BOTTOM
            KeyboardId.ELEMENT_CLIPBOARD_BOTTOM_ROW -> LayoutType.CLIPBOARD_BOTTOM
            KeyboardId.ELEMENT_HANDWRITING_BOTTOM_ROW -> LayoutType.HANDWRITING_BOTTOM
            KeyboardId.ELEMENT_TEXT_EDIT -> LayoutType.EDITING
            KeyboardId.ELEMENT_CUSTOM1 -> LayoutType.CUSTOM1
            KeyboardId.ELEMENT_CUSTOM2 -> LayoutType.CUSTOM2
            KeyboardId.ELEMENT_CUSTOM3 -> LayoutType.CUSTOM3
            KeyboardId.ELEMENT_CUSTOM4 -> LayoutType.CUSTOM4
            KeyboardId.ELEMENT_CUSTOM5 -> LayoutType.CUSTOM5
            else -> LayoutType.MAIN
        }
        val baseKeys = LayoutParser.parseLayout(layoutType, params, context)
        val keysInRows = createRows(baseKeys)
        val heightRescale: Float
        if (params.mId.isEmojiClipBottomRow) {
            val dims = KeyboardBottomRowGeometry.getDimensions(context, Settings.getValues())
            params.mOccupiedHeight = dims.bottomRowAreaHeight
            params.mTopPadding = 0
            params.mBottomPadding = dims.bottomPadding
            params.mBaseHeight = dims.bottomRowKeyHeight + params.mVerticalGap
            heightRescale = 4f
        } else if (params.isHexagonal) {
            // Hex rows keep FULL height (1/4 of mBaseHeight each).
            // The interlocking 0.75-pitch is handled in KeyboardBuilder.
            // 5 rows × 0.75 pitch + 1 full row = 4.0 × rowHeight = mBaseHeight
            heightRescale = 1f
        } else {
            // rescale height if we have anything but the usual 4 rows
            heightRescale = if (keysInRows.size != 4) 4f / keysInRows.size else 1f
        }
        if (heightRescale != 1f) {
            keysInRows.forEach { row -> row.forEach { it.mHeight *= heightRescale } }
        }

        return keysInRows
    }

    private fun createRows(baseKeys: MutableList<MutableList<KeyData>>): ArrayList<ArrayList<KeyParams>> {
        // add padding for number layouts in landscape mode (maybe do it some other way later)
        if (params.mId.isNumberLayout && params.mId.mElementId != KeyboardId.ELEMENT_NUMPAD
                && context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            params.mLeftPadding = (params.mOccupiedWidth * 0.1f).toInt()
            params.mRightPadding = (params.mOccupiedWidth * 0.1f).toInt()
            params.mBaseWidth = params.mOccupiedWidth - params.mLeftPadding - params.mRightPadding
        }

        if (params.isHexagonal) {
            params.mDefaultKeyWidth = 1f / 7f
            if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                val totalPad = (params.mOccupiedWidth * 0.40f).toInt()
                params.mBaseWidth = params.mOccupiedWidth - params.mLeftPadding - params.mRightPadding - totalPad
            }
            params.mDefaultAbsoluteKeyWidth = (params.mDefaultKeyWidth * params.mBaseWidth).toInt()
            params.mAbsolutePopupKeyWidth = (params.mDefaultKeyWidth * params.mBaseWidth).toInt()
        }

        // Ethiopic rows have at most 9 letters, so keys made for 10 columns would leave gaps at both sides
        val layoutName = params.mId.mSubtype.mainLayoutName
        if (params.mId.isAlphabetKeyboard && (layoutName == "amharic" || layoutName == "tigrinya")) {
            params.mDefaultKeyWidth *= 10f / 9f
            params.mDefaultAbsoluteKeyWidth = (params.mDefaultKeyWidth * params.mBaseWidth).toInt()
        }

        // the kana grid is complete as written: 4 rows with its own side keys, and popups holding only kana
        val isKanaGrid = params.mId.isKanaGrid
        val isCompleteGrid = params.isHexagonal || isKanaGrid

        // Two-Hands already assigns digits and symbols to flicks. Keep an explicitly enabled number row.
        val addPopups = !isCompleteGrid && (params.mId.mElementId == KeyboardId.ELEMENT_SYMBOLS ||
            params.mId.isAlphabetKeyboard && layoutName != LayoutUtils.TWO_HANDS)
        val addNumberRow = !isCompleteGrid && params.mId.isAlphaOrSymbolKeyboard && (params.mId.mNumberRowEnabled
            || (params.mId.mElementId == KeyboardId.ELEMENT_SYMBOLS && params.mId.mNumberRowInSymbols && !params.mId.mCompactNumberRowInSymbols))
        val numberRows = if (addPopups || addNumberRow) getNumberRows() else emptyList()
        if (addPopups) {
            addNumberRowOrPopupKeys(baseKeys, numberRows.first())
            if (params.mId.isAlphabetKeyboard) addSymbolPopupKeys(baseKeys)
        }
        if (addNumberRow) {
            val newLabelFlags = defaultLabelFlags or
                    if (Settings.getValues().mShowNumberRowHints) 0 else Key.LABEL_FLAGS_DISABLE_HINT_LABEL
            numberRows.forEachIndexed { rowIndex, row ->
                baseKeys.add(rowIndex, row.mapTo(mutableListOf()) { it.copy(newLabelFlags = newLabelFlags) })
            }
        }
        if (!params.mAllowRedundantPopupKeys)
            params.baseKeys = baseKeys.flatMap { row -> row.map { it.toKeyParams(params) } }

        val allFunctionalKeys = if (isKanaGrid || (params.isHexagonal && baseKeys.size >= 5)) mutableListOf()
            else LayoutParser.parseLayout(LayoutType.FUNCTIONAL, params, context)
        adjustBottomFunctionalRowAndBaseKeys(allFunctionalKeys, baseKeys)

        if (allFunctionalKeys.none { it.singleOrNull()?.isKeyPlaceholder() == true })
            // add a placeholder so splitAt does what we really want
            allFunctionalKeys.add(0, mutableListOf(TextKeyData(type = KeyType.PLACEHOLDER)))

        val (functionalKeysTop, functionalKeysBottom) = allFunctionalKeys.splitAt { it.singleOrNull()?.isKeyPlaceholder() == true }

        // offset for bottom, relevant for getting correct functional key rows
        val bottomIndexOffset = baseKeys.size - functionalKeysBottom.size

        val functionalKeys = mutableListOf<Pair<List<KeyParams>, List<KeyParams>>>()
        val baseKeyParams = baseKeys.mapIndexed { i, it ->
            val row: List<KeyData> = if (params.mId.isAlphaOrSymbolKeyboard && i == baseKeys.lastIndex - 1 && params.setTabletExtraKeys && !isKanaGrid) {
                // add bottom row extra keys
                val tabletExtraKeys = params.mLocaleKeyboardInfos.getTabletExtraKeys(params.mId.mElementId)
                tabletExtraKeys.first + it + tabletExtraKeys.second
            } else {
                it
            }

            // build list of functional keys of same size as baseKeys
            val functionalKeysFromTop = functionalKeysTop.getOrNull(i) ?: emptyList()
            val functionalKeysFromBottom = functionalKeysBottom.getOrNull(i - bottomIndexOffset) ?: emptyList()
            functionalKeys.add(getFunctionalKeysBySide(functionalKeysFromTop, functionalKeysFromBottom))

            row.map { key ->
                val extraFlags = if (key.label.length > 2 && key.label.codePointCount(0, key.label.length) > 2 && !isEmoji(key.label))
                        Key.LABEL_FLAGS_AUTO_X_SCALE
                    else 0
                key.toKeyParams(params, defaultLabelFlags or extraFlags)
            }
        }
        return setReasonableWidths(baseKeyParams, functionalKeys)
    }

    /** interprets key width -1, adjusts row size to nicely fit on screen, adds spacers if necessary */
    private fun setReasonableWidths(bassKeyParams: List<List<KeyParams>>, functionalKeys: List<Pair<List<KeyParams>, List<KeyParams>>>): ArrayList<ArrayList<KeyParams>> {
        val keysInRows = ArrayList<ArrayList<KeyParams>>()
        // expand width = -1 keys and make sure rows fit on screen, insert spacers if necessary
        bassKeyParams.forEachIndexed { i, keys ->
            val (functionalKeysLeft, functionalKeysRight) = functionalKeys[i]
            // sum up width, excluding -1 elements (put those in a separate list)
            val varWidthKeys = mutableListOf<KeyParams>()
            var totalWidth = 0f
            val allKeys = (functionalKeysLeft + keys + functionalKeysRight)
            allKeys.forEach {
                if (it.mWidth == -1f) varWidthKeys.add(it)
                else totalWidth += it.mWidth
            }

            // set width for varWidthKeys
            if (varWidthKeys.isNotEmpty()) {
                val width = if (totalWidth + varWidthKeys.size * params.mDefaultKeyWidth > 1)
                    params.mDefaultKeyWidth // never go below default width
                else (1f - totalWidth) / varWidthKeys.size // split remaining space evenly
                varWidthKeys.forEach { it.mWidth = width }

                // re-calculate total width
                totalWidth = allKeys.sumOf { it.mWidth }
            }

            // re-scale total width, or add spacers (or do nothing if totalWidth is near 1)
            if (totalWidth < 0.9999f) { // add spacers
                val spacerWidth = (1f - totalWidth) / 2
                val paramsRow = ArrayList<KeyParams>(functionalKeysLeft + KeyParams.newSpacer(params, spacerWidth) + keys +
                        KeyParams.newSpacer(params, spacerWidth) + functionalKeysRight)
                keysInRows.add(paramsRow)
            } else {
                if (totalWidth > 1.0001f) { // re-scale total width
                    val normalKeysWith = keys.sumOf { it.mWidth }
                    val functionalKeysWidth = totalWidth - normalKeysWith
                    val scaleFactor = (1f - functionalKeysWidth) / normalKeysWith
                    // re-scale normal  keys if factor is > 0.82, otherwise re-scale all keys
                    if (scaleFactor > 0.82f) keys.forEach { it.mWidth *= scaleFactor }
                    else allKeys.forEach { it.mWidth /= totalWidth }
                }
                keysInRows.add(ArrayList(allKeys))
            }
        }

        // adjust last normal row key widths to be aligned with row above, assuming a reasonably close-to-default alpha / symbol layout
        // like in original layouts, e.g. for nordic and swiss layouts
        if (params.isHexagonal || !params.mId.isAlphaOrSymbolKeyboard || bassKeyParams.size < 3 || bassKeyParams.last().isNotEmpty())
            return keysInRows
        val lastNormalRow = bassKeyParams[bassKeyParams.lastIndex - 1]
        val rowAboveLast = bassKeyParams[bassKeyParams.lastIndex - 2]
        val lastNormalRowKeyWidth = lastNormalRow.first().mWidth
        val rowAboveLastNormalRowKeyWidth = rowAboveLast.first().mWidth
        if (lastNormalRowKeyWidth <= rowAboveLastNormalRowKeyWidth + 0.0001f // no need
            || lastNormalRowKeyWidth / rowAboveLastNormalRowKeyWidth > 1.1f // don't resize on large size difference
            || lastNormalRow.any { it.isSpacer } || rowAboveLast.any { it.isSpacer } // annoying to deal with, and probably no resize wanted anyway
            || lastNormalRow.any { it.mWidth != lastNormalRowKeyWidth } || rowAboveLast.any { it.mWidth != rowAboveLastNormalRowKeyWidth })
            return keysInRows
        val numberOfKeysInLast = lastNormalRow.count { it.mBackgroundType == Key.BACKGROUND_TYPE_NORMAL }
        val widthBefore = numberOfKeysInLast * lastNormalRowKeyWidth
        val widthAfter = numberOfKeysInLast * rowAboveLastNormalRowKeyWidth
        val spacerWidth = (widthBefore - widthAfter) / 2
        // resize keys
        lastNormalRow.forEach { if (it.mBackgroundType == Key.BACKGROUND_TYPE_NORMAL) it.mWidth = rowAboveLastNormalRowKeyWidth }
        // add spacers
        val lastNormalFullRow = keysInRows[keysInRows.lastIndex - 1]
        lastNormalFullRow.add(lastNormalFullRow.indexOfFirst { it == lastNormalRow.first() }, KeyParams.newSpacer(params, spacerWidth))
        lastNormalFullRow.add(lastNormalFullRow.indexOfLast { it == lastNormalRow.last() } + 1, KeyParams.newSpacer(params, spacerWidth))

        return keysInRows
    }

    /**
     *  adds / removes keys to the bottom row
     *  assumes a close-to-default bottom row consisting only of functional keys
     *  does nothing if not isAlphaOrSymbolKeyboard or assumptions not met
     *  adds an empty row to baseKeys, to have a baseKey row for the bottom functional row
     */
    private fun adjustBottomFunctionalRowAndBaseKeys(allFunctionalKeys: MutableList<MutableList<KeyData>>, baseKeys: MutableList<MutableList<KeyData>>) {
        val functionalKeysBottom = allFunctionalKeys.lastOrNull() ?: return
        if (!params.mId.isAlphaOrSymbolKeyboard || functionalKeysBottom.isEmpty() || functionalKeysBottom.any { it.isKeyPlaceholder() })
            return
        // replace comma / period if 2 keys in normal bottom row
        if (baseKeys.last().size == 2) {
            val newComma = baseKeys.last()[0]
            functionalKeysBottom.replaceFirst(
                { it.label == KeyLabel.COMMA || it.groupId == KeyData.GROUP_COMMA},
                { newComma.copy(newGroupId = 1, newType = newComma.type, newLabelFlags = it.labelFlags or newComma.labelFlags) }
            )
            val newPeriod = baseKeys.last()[1]
            functionalKeysBottom.replaceFirst(
                { it.label == KeyLabel.PERIOD || it.groupId == KeyData.GROUP_PERIOD},
                { newPeriod.copy(newGroupId = 2, newType = newPeriod.type, newLabelFlags = it.labelFlags or newPeriod.labelFlags) }
            )
            baseKeys.removeAt(baseKeys.lastIndex)
        }
        // add zwnj key next to space if necessary
        val spaceIndex = functionalKeysBottom.indexOfFirst { it.label == KeyLabel.SPACE && it.width <= 0 } // width could be 0 or -1
        if (spaceIndex >= 0) {
            if (params.mLocaleKeyboardInfos.hasZwnjKey && params.mId.isAlphabetKeyboard) {
                functionalKeysBottom.add(spaceIndex + 1, TextKeyData(label = KeyLabel.ZWNJ))
            }
        }
        baseKeys.add(mutableListOf())
    }

    // ideally we would get all functional keys in a nice list of pairs from the start, but at least it works...
    private fun getFunctionalKeysBySide(functionalKeysFromTop: List<KeyData>, functionalKeysFromBottom: List<KeyData>): Pair<List<KeyParams>, List<KeyParams>> {
        val (functionalKeysFromTopLeft, functionalKeysFromTopRight) = functionalKeysFromTop.splitAt { it.isKeyPlaceholder() }
        val (functionalKeysFromBottomLeft, functionalKeysFromBottomRight) = functionalKeysFromBottom.splitAt { it.isKeyPlaceholder() }
        // functional keys from top rows are the outermost, if there are some in the same row
        functionalKeysFromTopLeft.addAll(functionalKeysFromBottomLeft)
        functionalKeysFromBottomRight.addAll(functionalKeysFromTopRight)
        val functionalKeysLeft = functionalKeysFromTopLeft.map { it.toKeyParams(params) }
        val functionalKeysRight = functionalKeysFromBottomRight.map { it.toKeyParams(params) }
        return functionalKeysLeft to functionalKeysRight
    }

    private fun addNumberRowOrPopupKeys(baseKeys: MutableList<MutableList<KeyData>>, numberRow: MutableList<KeyData>) {
        if (!params.mId.mNumberRowEnabled && params.mId.mNumberRowInSymbols && params.mId.mCompactNumberRowInSymbols && params.mId.mElementId == KeyboardId.ELEMENT_SYMBOLS) {
            // replace first symbols row with number row, but use the labels as popupKeys
            val symbolsRow = baseKeys.getOrNull(0) ?: return
            val numberRowCopy = numberRow.toMutableList()
            numberRowCopy.forEachIndexed { index, keyData ->
                val symbolKey = symbolsRow.getOrNull(index) ?: return@forEachIndexed
                val symbols = mutableListOf<String>()
                symbolKey.label.takeIf { it.isNotEmpty() }?.let { symbols.add(it) }
                symbolKey.popup.getPopupKeyLabels(params)?.let { symbols.addAll(it.filterNot(::isPopupKeysDirective)) }
                if (symbols.isNotEmpty()) numberRowCopy[index] = keyData.copy(newPopup = keyData.popup.withExtraLabels(newSymbols = symbols))
            }
            if (symbolsRow.size > numberRowCopy.size) {
                numberRowCopy.addAll(symbolsRow.subList(numberRowCopy.size, symbolsRow.size))
            }
            baseKeys[0] = numberRowCopy
        } else if (!params.mId.mNumberRowEnabled && params.mId.isAlphabetKeyboard && !hasBuiltInNumbers()) {
            val hideNumberHintsOnTopRow = baseKeys[0].any { it.popup.main != null || !it.popup.relevant.isNullOrEmpty() } // first row of baseKeys has any layout popup key
                && params.mPopupKeyLabelSources.let {
                    val layout = it.indexOf(POPUP_KEYS_LAYOUT)
                    val number = it.indexOf(POPUP_KEYS_NUMBER)
                    layout != -1 && layout < number // layout before number label
                }
            if (!hideNumberHintsOnTopRow) {
                // add number to the first row
                val firstRow = baseKeys.first()
                firstRow.forEachIndexed { index, keyData ->
                    val number = numberRow.getOrNull(index)?.label ?: return@forEachIndexed
                    firstRow[index] = keyData.copy(newPopup = keyData.popup.withExtraLabels(newNumberLabel = number))
                }
            }
        }
    }

    /** directives like !fixedOrder!3 are only for the popup keys they are defined with */
    private fun isPopupKeysDirective(label: String) = label.startsWith(helium314.keyboard.keyboard.KeyFlick.PREFIX) ||
        label.startsWith(Key.POPUP_KEYS_AUTO_ORDER) || label.startsWith(Key.POPUP_KEYS_FIXED_ORDER)
        || (label.length > 2 && label.startsWith("!") && label.endsWith("!"))

    private fun addSymbolPopupKeys(baseKeys: MutableList<MutableList<KeyData>>) {
        val symbolsLayout = LayoutParser.parseLayout(LayoutType.SYMBOLS, params, context)
        val moreSymbolsLayout = LayoutParser.parseLayout(LayoutType.MORE_SYMBOLS, params, context)
        val nonSymbolLabels = setOf(KeyLabel.SHIFT, KeyLabel.DELETE, KeyLabel.ACTION, KeyLabel.SYMBOL_ALPHA, KeyLabel.ALPHA, KeyLabel.NUMPAD, KeyLabel.LANGUAGE_SWITCH)
        baseKeys.forEachIndexed { i, baseRow ->
            val symbolsRow = symbolsLayout.getOrNull(i)
            val moreSymbolsRow = moreSymbolsLayout.getOrNull(i)
            baseRow.forEachIndexed { j, baseKey ->
                if (baseKey.code == Constants.CODE_SPACE || baseKey.label == KeyLabel.SPACE || baseKey.label == " ") return@forEachIndexed
                if (baseKey.label in nonSymbolLabels) return@forEachIndexed
                if (!baseKey.popup.isEmpty()) return@forEachIndexed
                val symbols = mutableListOf<String>()
                val symbolKey = symbolsRow?.getOrNull(j)
                if (symbolKey != null && symbolKey.code != Constants.CODE_SPACE && symbolKey.label != KeyLabel.SPACE && symbolKey.label != " " && symbolKey.label !in nonSymbolLabels) {
                    symbolKey.label.takeIf { it.isNotEmpty() }?.let { symbols.add(it) }
                    symbolKey.popup.getPopupKeyLabels(params)?.let { symbols.addAll(it.filterNot(::isPopupKeysDirective)) }
                }
                val moreSymbolKey = moreSymbolsRow?.getOrNull(j)
                if (moreSymbolKey != null && moreSymbolKey.code != Constants.CODE_SPACE && moreSymbolKey.label != KeyLabel.SPACE && moreSymbolKey.label != " " && moreSymbolKey.label !in nonSymbolLabels) {
                    moreSymbolKey.label.takeIf { it.isNotEmpty() && it !in symbols }?.let { symbols.add(it) }
                    moreSymbolKey.popup.getPopupKeyLabels(params)?.let { morePopups ->
                        morePopups.filterNot(::isPopupKeysDirective).forEach {
                            if (it !in symbols) symbols.add(it)
                        }
                    }
                }
                if (symbols.isNotEmpty()) baseRow[j] = baseKey.copy(newPopup = baseKey.popup.withExtraLabels(newSymbols = symbols))
            }
        }
    }

    private fun getNumberRows(): MutableList<MutableList<KeyData>> {
        val rows = LayoutParser.parseLayout(LayoutType.NUMBER_ROW, params, context)
        if (rows.isEmpty()) {
            rows.add(mutableListOf())
        }
        val localizedNumbers = params.mLocaleKeyboardInfos.localizedNumberKeys
        if (localizedNumbers?.size == 10) {
            for (row in rows) {
                if (Settings.getValues().mLocalizedNumberRow) {
                    // replace 0-9 with localized numbers, and move latin number into popup
                    for (i in row.indices) {
                        val key = row[i]
                        val number = key.label.toIntOrNull() ?: continue
                        when (number) {
                            0 -> row[i] = key.copy(newLabel = localizedNumbers[9], newCode = KeyCode.UNSPECIFIED, newPopup = SimplePopups(listOf(key.label)).merge(key.popup))
                            in 1..9 -> row[i] = key.copy(newLabel = localizedNumbers[number - 1], newCode = KeyCode.UNSPECIFIED, newPopup = SimplePopups(listOf(key.label)).merge(key.popup))
                        }
                    }
                } else if (Settings.getValues().mLocalizedNumbersInPopups) {
                    // add localized numbers to popups on 0-9 after symbols
                    for (i in row.indices) {
                        val key = row[i]
                        val number = key.label.toIntOrNull() ?: continue
                        when (number) {
                            0 -> row[i] = key.copy(newPopup = key.popup.merge(SimplePopups(listOf(localizedNumbers[9]))))
                            in 1..9 -> row[i] = key.copy(newPopup = key.popup.merge(SimplePopups(listOf(localizedNumbers[number - 1]))))
                        }
                    }
                }
            }
        }
        return rows
    }

    private fun getNumberRow(): MutableList<KeyData> {
        return getNumberRows().first()
    }

    // some layouts have numbers hardcoded in the main layout (pcqwerty as keys, and others as popups)
    private fun hasBuiltInNumbers() = params.isHexagonal
            || params.mId.mSubtype.mainLayoutName == "pcqwerty"
            || (Settings.getValues().mPopupKeyTypes.contains(POPUP_KEYS_LAYOUT)
                && params.mId.mSubtype.mainLayoutName in listOf("lao", "thai", "korean_sebeolsik_390", "korean_sebeolsik_final")
            )

    companion object {
        private const val TAG = "KeyboardParser"
    }

}
