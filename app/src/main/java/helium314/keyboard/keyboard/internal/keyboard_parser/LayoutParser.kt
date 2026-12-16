// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal.keyboard_parser

import android.content.Context
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.AbstractKeyData
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.AutoTextKeyData
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.CaseSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.CharWidthSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KanaSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyData
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyboardStateSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.LayoutDirectionSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.MultiTextKeyData
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.ShiftStateSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.TextKeyData
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.VariationSelector
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.toTextKey
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.ScriptUtils.script
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.sumOf
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

object LayoutParser {
    private const val TAG = "LayoutParser"
    private val layoutCache = hashMapOf<String, (KeyboardParams) -> MutableList<MutableList<KeyData>>>()
    private val hexLayoutCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val kanaGridCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    // a comment line in the layout file, so copies of the layout keep the behaviour whatever their name is
    private const val KANA_GRID_MARKER = "// kana-grid"

    fun clearCache() {
        layoutCache.clear()
        hexLayoutCache.clear()
        kanaGridCache.clear()
    }

    /** True for a main layout that is a complete kana grid, see [KANA_GRID_MARKER] */
    fun isKanaGridLayout(layoutName: String, context: Context?): Boolean {
        if (context == null) return false
        return kanaGridCache[layoutName] ?: runCatching {
            getLayoutFileContent(LayoutType.MAIN, layoutName.substringBefore("+"), context)
                .lineSequence().any { it.startsWith(KANA_GRID_MARKER) }
        }.getOrDefault(false).also { kanaGridCache[layoutName] = it }
    }

    fun isHexLayout(layoutName: String, context: Context?): Boolean {
        if (layoutName.contains("hex", ignoreCase = true)) return true
        if (context == null) return false
        val cached = hexLayoutCache[layoutName]
        if (cached != null) return cached
        val isHex = try {
            val content = getLayoutFileContent(LayoutType.MAIN, layoutName.substringBefore("+"), context)
            content.contains("hexVariant")
        } catch (_: Exception) {
            false
        }
        hexLayoutCache[layoutName] = isHex
        return isHex
    }

    fun parseLayout(layoutType: LayoutType, params: KeyboardParams, context: Context): MutableList<MutableList<KeyData>> {
        if (layoutType == LayoutType.FUNCTIONAL && !params.mId.isAlphaOrSymbolKeyboard)
            return mutableListOf(mutableListOf()) // no functional keys
        val explicit = params.mId.mSubtype.layouts[layoutType]
        val isArabicSymbols = layoutType == LayoutType.SYMBOLS && (params.mId.mSubtype.locale.script() == ScriptUtils.SCRIPT_ARABIC || explicit == "symbols_arabic")
        val isCjkSymbols = layoutType == LayoutType.SYMBOLS && (params.mId.mSubtype.locale.language == "zh" || explicit == "symbols_cjk")
        val layoutName = if (layoutType == LayoutType.MAIN) {
            params.mId.mSubtype.mainLayoutName
        } else if (isArabicSymbols) {
            if (explicit != null && explicit != "symbols_arabic") {
                explicit
            } else {
                context.prefs().getString(Settings.PREF_LAYOUT_PREFIX + "SYMBOLS_ARABIC", "symbols_arabic") ?: "symbols_arabic"
            }
        } else if (isCjkSymbols) {
            if (explicit != null && explicit != "symbols_cjk") {
                explicit
            } else {
                context.prefs().getString(Settings.PREF_LAYOUT_PREFIX + "SYMBOLS_CJK", "symbols_cjk") ?: "symbols_cjk"
            }
        } else {
            explicit ?: Settings.readDefaultLayoutName(layoutType, context.prefs())
        }
        val rows = layoutCache.getOrPut(layoutType.name + layoutName) {
            createCacheLambda(layoutType, layoutName, context)
        }(params)
        if (params.mId.isCompactLayout) {
            for (i in rows.indices) {
                val row = rows[i]
                rows[i] = when (layoutName) {
                    "thumbkey_twohands_functional" -> {
                        val keys = row.distinctBy { it.label }.map { key ->
                            if (key.label == KeyLabel.SPACE && params.mId.isAlphabetKeyboard)
                                key.copy(newWidth = key.width / 2) else key
                        }
                        fillCompactRow(keys)
                    }
                    "thumbkey_twohands_english", "thumbkey_twohands_phone", "thumbkey_twohands_number",
                    "thumbkey_twohands_numpad", "thumbkey_twohands_numpad_landscape" -> compactTwoHandsRow(row, params)
                    else -> break
                }
            }
        }
        return rows
    }

    private fun compactTwoHandsRow(row: MutableList<KeyData>, params: KeyboardParams): MutableList<KeyData> {
        val middle = row.size / 2
        val hasCenter = row.size % 2 != 0
        val left = row.take(middle)
        val right = row.drop(middle + if (hasCenter) 1 else 0)
        if (left.isEmpty() || left.map { it.label } != right.map { it.label }) return row
        val keys = left.mapIndexed { i, key ->
            val other = right[i]
            // Each alphabet pair has the same letter flicks, but only one copy carries the number flicks.
            if (other.popup.getPopupKeyLabels(params).orEmpty().size > key.popup.getPopupKeyLabels(params).orEmpty().size)
                other else key
        }.toMutableList()
        if (hasCenter) keys.add(row[middle])
        return fillCompactRow(keys)
    }

    private fun fillCompactRow(keys: List<KeyData>): MutableList<KeyData> {
        if (keys.any { it.width <= 0f }) return keys.toMutableList()
        val total = keys.sumOf { it.width }
        return keys.mapTo(mutableListOf()) { it.copy(newWidth = it.width / total) }
    }

    /**
     *  Parse for json layout files as used in FlorisBoard, see floris directory for classes taken from FlorisBoard.
     *  Some differences to the FlorisBoard keys:
     *   (currently) only normal keys supported
     *   if label or code are missing one is created from the other
     *   auto_text_key ignored (i.e. interpreted like the default TextKey)
     *   codes of multi_text_key not used, only the label
     *   (currently) popups is always read to [number, main, relevant] layoutPopupKeys, no choice of which to use or which hint is provided
     */
    fun parseJsonString(layoutText: String, strict: Boolean = true): List<List<AbstractKeyData>> =
        if (strict) checkJsonConfig.decodeFromString(layoutText.stripCommentLines())
        else florisJsonConfig.decodeFromString(layoutText.stripCommentLines())

    /** Parse simple layouts, defined only as rows of (normal) keys with popup keys. */
    fun parseSimpleString(layoutText: String): List<List<KeyData>> {
        return LayoutUtils.getSimpleRowStrings(layoutText).map { row ->
            row.split("\n").mapNotNull { parseKey(it) }
        }
    }

    private fun parseKey(key: String): KeyData? {
        if (key.isBlank()) return null
        val split = key.splitOnWhitespace()
        return if (split.size == 1) split.first().toTextKey()
        else split.first().toTextKey(split.drop(1))
    }

    private fun createCacheLambda(layoutType: LayoutType, layoutName: String, context: Context):
                (KeyboardParams) -> MutableList<MutableList<KeyData>> {
        val layoutFileContent = getLayoutFileContent(layoutType, layoutName.substringBefore("+"), context).trimStart()
        if (layoutFileContent.startsWith("[") || (LayoutUtilsCustom.isCustomLayout(layoutName) && layoutFileContent.startsWith("//"))) {
            try {
                val florisKeyData = parseJsonString(layoutFileContent, false)
                return { params ->
                    florisKeyData.mapTo(mutableListOf()) { row ->
                        row.mapNotNullTo(mutableListOf()) { it.compute(params) }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "could not parse json layout for $layoutName, falling back to simple layout parsing", e)
            }
        }
        // not a json, or invalid json
        val simpleKeyData = parseSimpleString(layoutFileContent)
        return { params ->
            simpleKeyData.mapIndexedTo(mutableListOf()) { i, row ->
                val newRow = row.toMutableList()
                if (params.mId.isAlphabetKeyboard && layoutName.endsWith("+"))
                    params.mLocaleKeyboardInfos.getExtraKeys(i+1)?.let { newRow.addAll(it) }
                newRow
            }
        }
    }

    private fun getLayoutFileContent(layoutType: LayoutType, layoutName: String, context: Context): String {
        if (LayoutUtilsCustom.isCustomLayout(layoutName))
            LayoutUtilsCustom.getLayoutFiles(layoutType, context)
                .firstOrNull { it.name.startsWith(layoutName) }?.let { return it.readText() }
        return LayoutUtils.getContent(layoutType, layoutName, context)
    }

    // allow commenting lines by starting them with "//"
    private fun String.stripCommentLines(): String =
        split("\n").filterNot { it.startsWith("//") }.joinToString("\n")

    /*
     * Copyright (C) 2021 Patrick Goldinger
     * modified
     * SPDX-License-Identifier: Apache-2.0
     */
    @OptIn(ExperimentalSerializationApi::class)
    private val florisJsonConfig = Json {
        allowTrailingComma = true
        classDiscriminator = "$"
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = true
        serializersModule = SerializersModule {
            polymorphic(AbstractKeyData::class) {
                subclass(TextKeyData::class, TextKeyData.serializer())
                subclass(AutoTextKeyData::class, AutoTextKeyData.serializer())
                subclass(MultiTextKeyData::class, MultiTextKeyData.serializer())
                subclass(CaseSelector::class, CaseSelector.serializer())
                subclass(ShiftStateSelector::class, ShiftStateSelector.serializer())
                subclass(VariationSelector::class, VariationSelector.serializer())
                subclass(KeyboardStateSelector::class, KeyboardStateSelector.serializer())
                subclass(LayoutDirectionSelector::class, LayoutDirectionSelector.serializer())
                subclass(CharWidthSelector::class, CharWidthSelector.serializer())
                subclass(KanaSelector::class, KanaSelector.serializer())
                defaultDeserializer { TextKeyData.serializer() }
            }
            polymorphic(KeyData::class) {
                subclass(TextKeyData::class, TextKeyData.serializer())
                subclass(AutoTextKeyData::class, AutoTextKeyData.serializer())
                subclass(MultiTextKeyData::class, MultiTextKeyData.serializer())
                defaultDeserializer { TextKeyData.serializer() }
            }
        }
    }

    // copy of florisJsonConfig, but with ignoreUnknownKeys = false so users get warned
    // this is not default because users may have old layouts that should not stop working on app upgrade
    @OptIn(ExperimentalSerializationApi::class)
    private val checkJsonConfig = Json {
        allowTrailingComma = true
        classDiscriminator = "$"
        encodeDefaults = true
        ignoreUnknownKeys = false
        isLenient = true
        serializersModule = SerializersModule {
            polymorphic(AbstractKeyData::class) {
                subclass(TextKeyData::class, TextKeyData.serializer())
                subclass(AutoTextKeyData::class, AutoTextKeyData.serializer())
                subclass(MultiTextKeyData::class, MultiTextKeyData.serializer())
                subclass(CaseSelector::class, CaseSelector.serializer())
                subclass(ShiftStateSelector::class, ShiftStateSelector.serializer())
                subclass(VariationSelector::class, VariationSelector.serializer())
                subclass(KeyboardStateSelector::class, KeyboardStateSelector.serializer())
                subclass(LayoutDirectionSelector::class, LayoutDirectionSelector.serializer())
                subclass(CharWidthSelector::class, CharWidthSelector.serializer())
                subclass(KanaSelector::class, KanaSelector.serializer())
                defaultDeserializer { TextKeyData.serializer() }
            }
            polymorphic(KeyData::class) {
                subclass(TextKeyData::class, TextKeyData.serializer())
                subclass(AutoTextKeyData::class, AutoTextKeyData.serializer())
                subclass(MultiTextKeyData::class, MultiTextKeyData.serializer())
                defaultDeserializer { TextKeyData.serializer() }
            }
        }
    }
}
