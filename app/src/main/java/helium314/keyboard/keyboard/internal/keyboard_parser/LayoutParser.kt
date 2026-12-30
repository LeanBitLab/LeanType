// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal.keyboard_parser

import android.content.Context
import helium314.keyboard.keyboard.KeyFlick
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
import java.util.concurrent.ConcurrentHashMap

object LayoutParser {
    private const val TAG = "LayoutParser"
    private val layoutCache = hashMapOf<String, (KeyboardParams) -> MutableList<MutableList<KeyData>>>()
    private val mainLayouts = ConcurrentHashMap<String, MainLayout>()

    // KeyboardId needs the mode before the parser needs the keys. Read the file once and
    // release the source text as soon as the row factory has been built.
    private class MainLayout(name: String, content: String) {
        val rows by lazy { parseRows(name, content) }
        val hexagonal = "hexVariant" in content
        val kanaGrid = "// kana-grid" in content && content.lineSequence().any { it.startsWith("// kana-grid") }
        // Keep older custom layouts usable even if they put letters only on directional keys.
        val typingMode = if (kanaGrid) TypingMode.NONE else
            TypingMode.declared(content)?.takeUnless { it == TypingMode.INHERIT }
                ?: if (content.lineSequence().any { !it.trimStart().startsWith("//") && KeyFlick.PREFIX in it })
                    TypingMode.FLICK else TypingMode.GLIDE
    }

    fun clearCache() {
        layoutCache.clear()
        mainLayouts.clear()
    }

    private fun mainLayout(name: String, context: Context) = mainLayouts.getOrPut(name) {
        MainLayout(name, getLayoutFileContent(LayoutType.MAIN, name.substringBefore("+"), context))
    }

    private fun flags(layoutName: String, context: Context?): MainLayout? =
        context?.let { runCatching { mainLayout(layoutName, it) }.getOrNull() }

    fun isKanaGridLayout(layoutName: String, context: Context?): Boolean =
        flags(layoutName, context)?.kanaGrid == true

    fun typingMode(layoutName: String, context: Context?): TypingMode =
        flags(layoutName, context)?.typingMode ?: TypingMode.GLIDE

    fun isHexLayout(layoutName: String, context: Context?): Boolean =
        layoutName.contains("hex", ignoreCase = true) || flags(layoutName, context)?.hexagonal == true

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
        val factory = if (layoutType == LayoutType.MAIN) mainLayout(layoutName, context).rows
        else layoutCache.getOrPut(layoutType.name + layoutName) {
            parseRows(layoutName, getLayoutFileContent(layoutType, layoutName.substringBefore("+"), context))
        }
        val rows = factory(params)
        if (params.mId.isCompactLayout && layoutName.startsWith(LayoutUtils.TWO_HANDS_PREFIX)) {
            val sharedSpace = layoutType == LayoutType.FUNCTIONAL && params.mId.isAlphabetKeyboard
            for (i in rows.indices) rows[i] = compactTwoHandsRow(rows[i], sharedSpace)
        }
        return rows
    }

    private fun compactTwoHandsRow(row: MutableList<KeyData>, sharedSpace: Boolean): MutableList<KeyData> {
        val keys = ArrayList<KeyData>()
        for (key in row) {
            // A missing layout can resolve to a default keyboard with automatic key widths.
            if (key.width <= 0f) return row
            val index = keys.indexOfFirst { it.label == key.label }
            // The two copies have identical actions except for extra digit flicks on one side.
            if (index < 0) keys.add(key)
            else if (key.popup.relevant.orEmpty().size > keys[index].popup.relevant.orEmpty().size)
                keys[index] = key
        }
        // The alphabet's single space bar spans both halves. Each numeric half has its own.
        fun width(key: KeyData) = if (sharedSpace && key.label == KeyLabel.SPACE) key.width / 2 else key.width
        val total = keys.sumOf { width(it) }
        for (i in keys.indices) keys[i] = keys[i].copy(newWidth = width(keys[i]) / total)
        return keys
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
    fun parseJsonString(layoutText: String, strict: Boolean = true): List<List<AbstractKeyData>> {
        val json = if (strict) checkJsonConfig else florisJsonConfig
        return json.decodeFromString(TypingMode.body(layoutText).stripCommentLines())
    }

    /** Parse simple layouts, defined only as rows of (normal) keys with popup keys. */
    fun parseSimpleString(layoutText: String): List<List<KeyData>> {
        return LayoutUtils.getSimpleRowStrings(TypingMode.body(layoutText)).map { row ->
            row.split("\n").mapNotNull { parseKey(it) }
        }
    }

    private fun parseKey(key: String): KeyData? {
        if (key.isBlank()) return null
        val split = key.splitOnWhitespace()
        return if (split.size == 1) split.first().toTextKey()
        else split.first().toTextKey(split.drop(1))
    }

    private fun parseRows(layoutName: String, content: String):
                (KeyboardParams) -> MutableList<MutableList<KeyData>> {
        // Companion layers inherit the main layout's mode. Strip metadata before detecting the format.
        val layoutFileContent = TypingMode.body(content).trimStart()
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
        if (!startsWith("//") && "\n//" !in this) this
        else split("\n").filterNot { it.startsWith("//") }.joinToString("\n")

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
