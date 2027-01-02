// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import kotlin.test.assertNotEquals
import org.robolectric.annotation.GraphicsMode
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import android.view.ContextThemeWrapper
import android.graphics.Canvas
import android.graphics.Bitmap
import android.os.Vibrator
import helium314.keyboard.accessibility.MainKeyboardAccessibilityDelegate
import android.view.inputmethod.CompletionInfo
import helium314.keyboard.event.Event
import helium314.keyboard.event.InputTransaction
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.inputlogic.SpaceState
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodSubtype
import androidx.core.content.edit
import com.android.inputmethod.keyboard.ProximityInfo
import helium314.keyboard.accessibility.KeyboardAccessibilityDelegate
import helium314.keyboard.keyboard.KeyboardView
import helium314.keyboard.keyboard.FlickDirection
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyFlick
import helium314.keyboard.keyboard.Key.KeyParams
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.internal.KeySpecParser.KeySpecParserError
import helium314.keyboard.keyboard.internal.KeyboardBottomRowGeometry
import helium314.keyboard.keyboard.internal.KeyboardBuilder
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.TouchPositionCorrection
import helium314.keyboard.keyboard.internal.UniqueKeysCache
import helium314.keyboard.keyboard.internal.keyboard_parser.LayoutParser
import helium314.keyboard.keyboard.internal.keyboard_parser.POPUP_KEYS_NORMAL
import helium314.keyboard.keyboard.internal.keyboard_parser.addLocaleKeyTextsToParams
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.PhysicalKeyChoices
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.RichInputMethodSubtype
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutType.Companion.toExtraValue
import helium314.keyboard.latin.utils.LayoutUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.POPUP_KEYS_LAYOUT
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.clearCustomToolbarKeyCodes
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.withMoreSymbols
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.util.Locale
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import helium314.keyboard.latin.utils.POPUP_KEYS_ORDER_DEFAULT
import helium314.keyboard.latin.common.Constants.Separators
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import android.view.MotionEvent
import helium314.keyboard.keyboard.KeyDetector
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.DrawingProxy
import helium314.keyboard.latin.R
import org.mockito.Mockito.mock

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowInputMethodManager2::class,
    ShadowProximityInfo::class,
])
class ParserTest {
    private lateinit var latinIME: LatinIME
    private lateinit var params: KeyboardParams

    @BeforeTest fun setUp() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            "${BuildConfig.APPLICATION_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        )
        latinIME = Robolectric.setupService(LatinIME::class.java)
        ShadowLog.setupLogging()
        ShadowLog.stream = System.out
        params = KeyboardParams()
        params.mId = KeyboardLayoutSet.getFakeKeyboardId(KeyboardId.ELEMENT_ALPHABET)
        params.mPopupKeyTypes.add(POPUP_KEYS_LAYOUT)
        addLocaleKeyTextsToParams(latinIME, params, POPUP_KEYS_NORMAL)
    }

    @Test fun backgroundType() {
        // CHARACTER -> NORMAL
        assertIsExpected("""[[{ "label": "a", "type": "character" }]]""", Expected('a'.code, "a", background = Key.BACKGROUND_TYPE_NORMAL))
        // NUMERIC -> NORMAL
        assertIsExpected("""[[{ "label": "1", "type": "numeric" }]]""", Expected('1'.code, "1", background = Key.BACKGROUND_TYPE_NORMAL))
        // FUNCTION -> FUNCTIONAL
        assertIsExpected("""[[{ "label": "f1", "type": "function" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "f1", text = "f1", background = Key.BACKGROUND_TYPE_FUNCTIONAL))
        // ENTER_EDITING -> ACTION
        assertIsExpected("""[[{ "label": "ent", "type": "enter_editing" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "ent", background = Key.BACKGROUND_TYPE_ACTION))
        // NAVIGATION -> SPACEBAR
        assertIsExpected("""[[{ "label": "tab", "type": "navigation" }]]""", Expected(KeyCode.TAB, background = Key.BACKGROUND_TYPE_SPACEBAR))

        // default backgrounds (type is null)
        // emoji -> FUNCTIONAL
        assertIsExpected("""[[{ "label": "emoji" }]]""", Expected(KeyCode.EMOJI, background = Key.BACKGROUND_TYPE_FUNCTIONAL))
        // space -> SPACEBAR
        assertIsExpected("""[[{ "label": "space" }]]""", Expected(32, background = Key.BACKGROUND_TYPE_SPACEBAR))
        // action -> ACTION
        assertIsExpected("""[[{ "label": "action" }]]""", Expected(10, background = Key.BACKGROUND_TYPE_ACTION))
    }

    @Test fun simpleParser() {
        val layoutStrings = listOf(
"""
a
b
c

d
e
f
""", // normal
"""
a
b
c

d
e
f
""", // spaces in the empty line
"""
a
b
c

d
e
f
""".replace("\n", "\r\n"), // windows file endings
"""
a
b
c


d
e
f

""", // too many newlines
"""
a
b x
c v

d
e
f
""", // spaces in the end
"""
a
b
c

d
e
f""", // no newline at the end
        )
        val wantedKeyLabels = listOf(listOf("a", "b", "c"), listOf("d", "e", "f"))
        layoutStrings.forEachIndexed { i, layout ->
            println(i)
            val keyLabels = LayoutParser.parseSimpleString(layout)
                .map { row -> row.map { it.toKeyParams(params).mLabel } }
            assertEquals(wantedKeyLabels, keyLabels)
        }
    }

    @Test fun simpleKey() {
        assertIsExpected("""[[{ "$": "auto_text_key" "label": "a" }]]""", Expected('a'.code, "a"))
        assertIsExpected("""[[{ "$": "text_key" "label": "a" }]]""", Expected('a'.code, "a"))
        assertIsExpected("""[[{ "label": "a" }]]""", Expected('a'.code, "a"))
    }

    @Test fun inputMethodPickerCodeWorksOnKeyAndPopup() { // #1388
        assertIsExpected("""[[{"label":"x","code":-221}]]""", Expected(-221, "x"))
        assertIsExpected("""[[{"label":"x","popup":{"main":{"label":"p","code":-221}}}]]""",
            Expected('x'.code, "x", popups = listOf("p" to -221)))
    }

    @Test @Config(sdk = [32, 35])
    fun capsControlsHaveKeywordNumericAndPopupActions() {
        for ((label, code) in listOf("auto_cap" to -10079, "force_auto_caps" to -10080)) {
            assertEquals(1, KeyCode::class.java.fields.count {
                it.type == Int::class.javaPrimitiveType && it.getInt(null) == code
            }, "$label must have a unique keycode")
            assertIsExpected("""[[{"label":"$label"}]]""", Expected(code, icon = label))
            assertIsExpected("""[[{"label":"caps","code":$code}]]""", Expected(code, "caps"))
            assertIsExpected("""[[{"label":"x","popup":{"main":{"label":"$label"}}}]]""",
                Expected('x'.code, "x", popups = listOf(null to code)))
            val keyword = LayoutParser.parseJsonString("""[[{"label":"$label"}]]""")
                .single().single().compute(params)!!.toKeyParams(params)
            assertEquals(null, keyword.outputText)
            val popup = LayoutParser.parseJsonString("""[[{"label":"x","popup":{"main":{"label":"$label"}}}]]""")
                .single().single().compute(params)!!.toKeyParams(params).mPopupKeys!!.single()
            assertEquals(label, popup.mIconName)
            assertEquals(null, popup.mOutputText)
        }
        assertIsExpected("""[[{"label":"force_auto_cap"}]]""",
            Expected(KeyCode.MULTIPLE_CODE_POINTS, "force_auto_cap", text = "force_auto_cap"))
    }

    @Test @Config(sdk = [32, 35])
    fun capsControlKeywordsRespectToolbarRemapsButNumericCodesStayFixed() {
        val prefs = latinIME.prefs()
        val original = prefs.getString(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES, null)
        try {
            prefs.edit { putString(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES, "AUTO_CAP,-7,null;FORCE_AUTO_CAPS,-8,null") }
            clearCustomToolbarKeyCodes()
            for ((label, code, remapped) in listOf(
                Triple("auto_cap", -10079, KeyCode.DELETE),
                Triple("force_auto_caps", -10080, KeyCode.DELETE_WORD)
            )) {
                assertIsExpected("""[[{"label":"$label"}]]""", Expected(remapped, icon = label))
                assertIsExpected("""[[{"label":"caps","code":$code}]]""", Expected(code, "caps"))
                assertIsExpected("""[[{"label":"x","popup":{"main":{"label":"$label"}}}]]""",
                    Expected('x'.code, "x", popups = listOf(null to remapped)))
            }
        } finally {
            prefs.edit { putString(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES, original) }
            clearCustomToolbarKeyCodes()
        }
    }

    @Test fun labelAndExplicitCode() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a", "code": 98 }]]""", Expected('b'.code, "a"))
    }

    @Test fun labelAndImplicitCode() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a|b" }]]""", Expected('b'.code, "a"))
    }

    @Test fun labelAndImplicitText() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a|bb" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "a", text = "bb"))
        // todo: should this actually work?
        assertIsExpected("""[[{ "$": "text_key" "label": "a|" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "a", text = ""))
    }

    @Test fun labelAndImplicitAndExplicitCode() { // explicit code overrides implicit code
        assertIsExpected("""[[{ "code": 32, "label": "a|b" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": 32, "label": "a|!code/key_delete" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": 32, "label": "a|!code/-1" }]]""", Expected(' '.code, "a"))
        assertIsExpected("""[[{ "code": -1, "label": "a|!code/key_delete" }]]""", Expected(KeyCode.CTRL, "a"))
        // todo: should text be null? it's not used at all (it could be, but it really should not)
        assertIsExpected("""[[{ "code": 32, "label": "a|bb" }]]""", Expected(' '.code, "a", text = "bb"))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": 32, "label": "!icon/undo|!code/key_delete" } } }]]""", Expected(' '.code, "a", text = "bb", popups = listOf(null to ' '.code)))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": -1, "label": "!icon/undo|!code/key_delete" } } }]]""", Expected(' '.code, "a", text = "bb", popups = listOf(null to KeyCode.CTRL)))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": 32, "label": "a|!code/key_delete" } } }]]""", Expected(' '.code, "a", text = "bb", popups = listOf("a" to ' '.code)))
        assertIsExpected("""[[{ "code": 32, "label": "a|bb", "popup": { "main": { "code": -1, "label": "a|!code/key_delete" } } }]]""", Expected(' '.code, "a", text = "bb", popups = listOf("a" to KeyCode.CTRL)))
    }

    @Test fun keyWithIconAndExplicitCode() {
        assertIsExpected("""[[{ "label": "!icon/clipboard", "code": 55 }]]""", Expected(55, icon = "clipboard"))
        assertIsExpected("""[[{ "label": "!icon/clipboard", "code": -1 }]]""", Expected(KeyCode.CTRL, icon = "clipboard"))
    }

    @Test fun keyWithIconAndImplicitCode() {
        assertIsExpected("""[[{ "label": "!icon/clipboard_action_key|!code/key_clipboard" }]]""", Expected(KeyCode.CLIPBOARD, icon = "clipboard_action_key"))
        assertIsExpected("""[[{ "label": "!icon/clipboard_action_key|!code/key_clipboard", "popup": { "main": { "label": "!icon/undo|!code/key_delete" } } }]]""", Expected(KeyCode.CLIPBOARD, icon = "clipboard_action_key", popups = listOf(null to KeyCode.DELETE)))
    }

    @Test fun popupKeyWithIconAndExplicitCode() {
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key", "code": 32 }
      ]
    } }]]""", Expected('a'.code, "a", popups = listOf(null to ' '.code)))
    }

    @Test fun popupKeyWithIconAndExplicitAndImplicitCode() {
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|", "code": 32 }
      ]
    } }]]""", Expected('a'.code, "a", popups = listOf(null to ' '.code)))
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|abc", "code": 32 }
      ]
    } }]]""", Expected('a'.code, "a", popups = listOf(null to ' '.code)))
    }

    @Test fun labelAndImplicitCodeForPopup() {
        assertIsExpected("""[[{ "$": "text_key" "label": "a|b", "popup": { "main": { "label": "b|a" } } }]]""", Expected('b'.code, "a", popups = listOf("b" to 'a'.code)))
        assertIsExpected("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|" }
      ]
    } }]]""", Expected('a'.code, "a",
            popups = listOf(null to KeyCode.MULTIPLE_CODE_POINTS))
        )
    }

    @Test fun `| works`() {
        assertIsExpected("""[[{ "label": "|", "popup": { "main": { "label": "|" } } }]]""", Expected('|'.code, "|", popups = listOf("|" to '|'.code)))
    }

    @Test fun currencyKey() {
        assertIsExpected("""[[{ "label": "$$$" }]]""", Expected('$'.code, "$", popups = listOf("£", "€", "¢", "¥", "₱").map { it to it.first().code }))
    }

    @Test fun currencyKeyWithOtherCurrencyCode() {
        assertIsExpected("""[[{ "label": "$$$", code: -805 }]]""", Expected('¥'.code, "$", popups = listOf("£", "€", "¢", "¥", "₱").map { it to it.first().code }))
    }

    @Test fun currencyPopup() {
        assertIsExpected("""[[{ "label": "p", "popup": { "main": { "label": "$$$" } } }]]""", Expected('p'.code, "p", null, null, listOf("$" to '$'.code)))
        assertIsExpected("""[[{ "label": "p", "popup": { "main": { "label": "a", "code": -804 } } }]]""", Expected('p'.code, "p", null, null, listOf("a" to '€'.code)))
        assertIsExpected("""[[{ "label": "p", "popup": { "main": { "label": "!icon/clipboard_action_key", "code": -804 } } }]]""", Expected('p'.code, "p", null, null, listOf(null to '€'.code)))
    }

    @Test fun weirdCurrencyKey() {
        assertIsExpected("""[[{ "code": -801, "label": "currency_slot_1", "popup": {
      "main": { "code": -802, "label": "currency_slot_2" },
      "relevant": [
        { "code": -806, "label": "currency_slot_6" },
        { "code": -803, "label": "currency_slot_3" },
        { "code": -804, "label": "currency_slot_4" },
        { "code": -805, "label": "currency_slot_5" },
        { "code": -804, "label": "$$$4" }
      ]
    } }]]""", Expected('$'.code, "$", popups = listOf("£" to '£'.code, "₱" to '₱'.code, "€" to '€'.code, "¢" to '¢'.code, "¥" to '¥'.code, "¥" to '€'.code)))
    }

    @Test fun caseSelector() {
        assertIsExpected("""[[{ "$": "case_selector",
      "lower": { "code":  105, "label": "i" },
      "upper": { "code":  304, "label": "İ" }
    }]]""", Expected(105, "i"))
    }

    @Test fun caseSelectorWithPopup() {
        assertIsExpected("""[[{ "$": "case_selector",
      "lower": { "code":   59, "label": ";", "popup": {
        "relevant": [
          { "code":   58, "label": ":" }
        ]
      } },
      "upper": { "code":   58, "label": ":", "popup": {
        "relevant": [
          { "code":   59, "label": ";" }
        ]
      } }
    }]]""", Expected(';'.code, ";", popups = listOf(":").map { it to it.first().code }))
    }

    @Test fun shiftSelector() {
        assertIsExpected("""[[{ "$": "shift_state_selector",
      "shiftedManual": { "code":   62, "label": ">", "popup": {
        "relevant": [
          { "code":   46, "label": "." }
        ]
      } },
      "default": { "code":   46, "label": ".", "popup": {
        "relevant": [
          { "code":   62, "label": ">" }
        ]
      } }
    }]]""", Expected('.'.code, ".", popups = listOf(">").map { it to it.first().code }))
    }

    @Test fun numberRowKeepsDigitsWhenShifted() {
        val numberRowKey = """[[{ "label": "1", "popup": {
        "relevant": [
          { "label": "!" },
          { "label": "¹" },
          { "label": "½" },
          { "label": "⅓" },
          { "label": "¼" },
          { "label": "⅛" }
        ]
      } }]]"""
        val expected = Expected('1'.code, "1", popups = listOf("!", "¹", "½", "⅓", "¼", "⅛").map { it to it.first().code })
        listOf(
            KeyboardId.ELEMENT_ALPHABET,
            KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED,
            KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED,
            KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCK_SHIFTED
        ).forEach { elementId ->
            params.mId = KeyboardLayoutSet.getFakeKeyboardId(elementId)
            assertIsExpected(numberRowKey, expected)
        }
    }

    @Test fun nestedSelectors() {
        assertIsExpected("""[[{ "$": "shift_state_selector",
      "shiftedManual": { "code":   34, "label": "\"", "popup": {
        "relevant": [
          { "code":   33, "label": "!" },
          { "code":   39, "label": "'"}
        ]
      } },
      "default": { "$": "variation_selector",
        "email":   { "code":   64, "label": "@" },
        "uri":     { "code":   47, "label": "/" },
        "default": { "code":   39, "label": "'", "popup": {
          "relevant": [
            { "code":   33, "label": "!" },
            { "code":   34, "label": "\"" }
          ]
        } }
      }
    }]]""", Expected('\''.code, "'", popups = listOf("!", "\"").map { it to it.first().code }))
    }

    @Test fun keyboardStateSelectorSplit() {
        val json = """[[
      { "label": "c" },
      { "$": "keyboard_state_selector", "split": { "label": "v" } },
      { "$": "keyboard_state_selector", "split": { "label": "delete", "width": 0.1 }, "default": { "label": "delete", "width": 0.2 } }
    ]]"""
        fun parse() = LayoutParser.parseJsonString(json).flatten().mapNotNull { it.compute(params) }

        val notSplit = parse()
        assertEquals(listOf("c", "delete"), notSplit.map { it.label })
        assertEquals(0.2f, notSplit[1].width)

        params.mId = KeyboardId(KeyboardId.ELEMENT_ALPHABET, KeyboardLayoutSet.Params().apply {
            mEditorInfo = EditorInfo()
            mSubtype = RichInputMethodSubtype.emojiSubtype
            mIsSplitLayoutEnabled = true
        })
        val split = parse()
        assertEquals(listOf("c", "v", "delete"), split.map { it.label })
        assertEquals(0.1f, split[2].width)

        // number layouts are never split, also not in split mode
        params.mId = KeyboardId(KeyboardId.ELEMENT_NUMPAD, KeyboardLayoutSet.Params().apply {
            mEditorInfo = EditorInfo()
            mSubtype = RichInputMethodSubtype.emojiSubtype
            mIsSplitLayoutEnabled = true
        })
        assertEquals(listOf("c", "delete"), parse().map { it.label })
    }

    @Test fun layoutDirectionSelector() {
        assertIsExpected("""[[{ "$": "layout_direction_selector",
      "ltr": { "code":   40, "label": "(", "popup": {
        "main": { "code":   60, "label": "<" },
        "relevant": [
          { "code":   91, "label": "[" },
          { "code":  123, "label": "{" }
        ]
      } },
      "rtl": { "code":   41, "label": "(", "popup": {
        "main": { "code":   62, "label": "<" },
        "relevant": [
          { "code":   93, "label": "[" },
          { "code":  125, "label": "{" }
        ]
      } }
    }]]""", Expected('('.code, "(", popups = listOf("<", "[", "{").map { it to it.first().code }))
    }

    @Test fun autoMultiTextKey() {
        assertIsExpected("""[[{ "label": "্র" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "্র", text = "্র"))
    }

    @Test fun multiTextKey() { // pointless without codepoints!
        assertIsExpected("""[[{ "$": "multi_text_key", "codePoints": [2509, 2480], "label": "্র" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "্র", text = "্র"))
        assertIsExpected("""[[{ "$": "multi_text_key", "codePoints": [2509, 2480], "label": "x" }]]""", Expected(KeyCode.MULTIPLE_CODE_POINTS, "x", text = "্র"))
    }

    @Test fun negativeCode() {
        assertIsExpected("""[[{ "code":   -7, "label": "delete" }]]""", Expected(-7, icon = "delete_key"))
    }

    @Test fun keyWithType() {
        assertIsExpected("""[[{ "code":   57, "label": "9", "type": "numeric" }]]""", Expected(57, "9"))
        assertIsExpected("""[[{ "code":   -7, "label": "delete", "type": "enter_editing" }]]""", Expected(-7, icon = "delete_key"))
        // -207 gets translated to -202 in Int.toKeyEventCode
        assertIsExpected("""[[{ "code": -207, "label": "view_phone2", "type": "system_gui" }]]""", Expected(-202, "?123"))
    }

    @Test fun spaceKey() {
        assertIsExpected("""[[{ "code":   32, "label": "space" }]]""", Expected(32, icon = "space_key"))
    }

    @Test fun invalidKeys() {
        assertFailsWith<KeySpecParserError> {
            LayoutParser.parseJsonString("""[[{ "label": "!icon/clipboard_action_key" }]]""")
                .map { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }
        }
    }

    @Test fun popupWithCodeAndLabel() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "w", "popup": {
          "main": { "code":   55, "label": "!" }
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals("!", key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals('7'.code, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
    }

    @Test fun popupWithCodeAndIcon() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "w", "popup": {
          "main": { "code":   55, "label": "!icon/clipboard_action_key" }
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("clipboard_action_key", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals('7'.code, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
    }

    @Test fun popupToolbarKey() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "x", "popup": {
          "main": { "label": "undo" }
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("undo", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.UNDO, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
    }

    @Test fun popupKeyWithIconAndImplicitText() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|aa" }
      ]
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals("aa", key.toKeyParams(params).mPopupKeys?.first()?.mOutputText)

        val key2 = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|" }
      ]
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key2.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key2.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, key2.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals("", key2.toKeyParams(params).mPopupKeys?.first()?.mOutputText)
    }

    // output text is null here, maybe should be changed?
    @Test fun popupKeyWithIconAndCodeAndImplicitText() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|", "code": 55 }
      ]
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(55, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals(null, key.toKeyParams(params).mPopupKeys?.first()?.mOutputText)

        val key2 = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|a", "code": 55 }
      ]
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key2.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key2.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(55, key2.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals(null, key2.toKeyParams(params).mPopupKeys?.first()?.mOutputText)

        val key3 = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
       { "label": "!icon/go_key|aa", "code": 55 }
      ]
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals(null, key3.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals("go_key", key3.toKeyParams(params).mPopupKeys?.first()?.mIconName)
        assertEquals(55, key3.toKeyParams(params).mPopupKeys?.first()?.mCode)
        assertEquals(null, key3.toKeyParams(params).mPopupKeys?.first()?.mOutputText)
    }

    @Test fun invalidPopupKeys() {
        assertFailsWith<KeySpecParserError> {
            LayoutParser.parseJsonString("""[[{ "label": "a", "popup": {
          "main": { "label": "!icon/clipboard_action_key" }
    } }]]""").map { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }
        }
    }

    private fun mixedFlickKeyboard(): Keyboard {
        val name = LayoutUtilsCustom.getLayoutName("mixed", LayoutType.MAIN, Locale.ENGLISH)
        val file = LayoutUtilsCustom.getLayoutFile(name, LayoutType.MAIN, latinIME)
        try {
            file.writeText("q\nw\ne\n\na\nh !swipe_n!abc !swipe_e!p !swipe_w!\nd\n\nz\nx\nc")
            LayoutUtilsCustom.onLayoutFileChanged()
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, name, true)
            return buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, flickTyping = true).first
        } finally {
            file.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
        }
    }

    @Test fun flicksUseTheReleasePositionAndCancelWithoutOutput() {
        val board = mixedFlickKeyboard()
        val key = board.sortedKeys.first { it.code == 'h'.code }
        val detector = object : KeyDetector(0f, 0f) {
            var hits = 0
            override fun detectHitKey(x: Int, y: Int): Key? {
                hits++
                return super.detectHitKey(x, y)
            }
        }.apply { setKeyboard(board, 0f, 0f) }
        val attrs = latinIME.obtainStyledAttributes(null, R.styleable.MainKeyboardView, 0, R.style.MainKeyboardView)
        PointerTracker.init(attrs, null, mock(DrawingProxy::class.java))
        attrs.recycle()
        val output = mutableListOf<String?>()
        PointerTracker.setKeyboardActionListener(object : KeyboardActionListener.Adapter() {
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
                output.add(Character.toChars(primaryCode).concatToString())
            }
            override fun onTextInput(text: String?) { output.add(text) }
        })
        val tracker = PointerTracker.getPointerTracker(0)
        var start = 1000L
        fun send(action: Int, dx: Int = 0, dy: Int = 0) {
            if (action == MotionEvent.ACTION_DOWN) start += 300
            val event = MotionEvent.obtain(start, start + if (action == MotionEvent.ACTION_DOWN) 0 else 30,
                action, key.x + key.width / 2f + dx, key.y + key.height / 2f + dy, 0)
            tracker.processMotionEvent(event, detector)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN)
        assertEquals(1, detector.hits)
        send(MotionEvent.ACTION_UP, 80)
        send(MotionEvent.ACTION_DOWN)
        send(MotionEvent.ACTION_MOVE, 80)
        send(MotionEvent.ACTION_UP, 0, -80)
        send(MotionEvent.ACTION_DOWN)
        send(MotionEvent.ACTION_UP, -80)
        send(MotionEvent.ACTION_DOWN)
        send(MotionEvent.ACTION_MOVE, 80)
        send(MotionEvent.ACTION_CANCEL)
        send(MotionEvent.ACTION_DOWN)
        send(MotionEvent.ACTION_UP)
        assertEquals(listOf<String?>("p", "abc", "h"), output)
    }

    @Test fun fixedFlickShortcutsKeepTheirActionAndRespectExplicitLabels() {
        val prefs = latinIME.prefs()
        val original = prefs.getString(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES, null)
        try {
            prefs.edit { putString(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES, "COPY,${KeyCode.CLIPBOARD_CUT},null") }
            clearCustomToolbarKeyCodes()
            val labels = listOf("!swipe_n!_|!code/key_clipboard_copy", "!swipe_e!copy",
                "!swipe_s!_", "!swipe_w!←|!code/key_word_left", "!swipe_ne!")
            val flicks = checkNotNull(KeyFlick.parse(labels, params, false, Locale.ENGLISH))
            val fixed = checkNotNull(flicks[FlickDirection.N.ordinal])
            assertEquals(KeyCode.CLIPBOARD_COPY, fixed.code)
            assertEquals("copy", fixed.icon)
            assertEquals(latinIME.getString(R.string.copy), fixed.description(latinIME))
            assertEquals(KeyCode.CLIPBOARD_CUT, flicks[FlickDirection.E.ordinal]?.code)
            assertEquals("_", flicks[FlickDirection.S.ordinal]?.label)
            assertEquals("←", flicks[FlickDirection.W.ordinal]?.label)
            assertEquals(KeyCode.WORD_LEFT, flicks[FlickDirection.W.ordinal]?.code)
            assertEquals(KeyCode.NOT_SPECIFIED, flicks[FlickDirection.NE.ordinal]?.code)
        } finally {
            prefs.edit { putString(Settings.PREF_TOOLBAR_CUSTOM_KEY_CODES, original) }
            clearCustomToolbarKeyCodes()
        }
    }

    @Test fun generatedFlicksAreSharedByPreviewAndTouch() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val board = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, flickTyping = true).first
        val key = checkNotNull(board.getKey('q'.code))
        val actions = checkNotNull(KeyFlick.allOf(key, board))
        assertEquals('Q'.code, actions[FlickDirection.S.ordinal]?.code)
        assertTrue(actions === KeyFlick.allOf(key, board))
    }

    @Test fun `flicks in a layout are parsed, and never become popups or hints`() {
        val labels = listOf("!swipe_n!\u00e4", "x", "!swipe_NE!undo", "!swipe_w!", "!swipe_q!z", "!swipe_s!a|!code/-10017")
        val flicks = KeyFlick.parse(labels, params, true, Locale.GERMAN)!!
        assertEquals(KeyFlick("\u00c4", null, 0xc4, "\u00c4"), flicks[FlickDirection.N.ordinal]!!.copy(outputText = "\u00c4"))
        assertEquals("undo", flicks[FlickDirection.NE.ordinal]!!.icon)
        assertEquals(KeyCode.UNDO, flicks[FlickDirection.NE.ordinal]!!.code)
        assertEquals(KeyCode.NOT_SPECIFIED, flicks[FlickDirection.W.ordinal]!!.code)
        assertEquals(KeyCode.ESCAPE, flicks[FlickDirection.S.ordinal]!!.code)
        assertEquals(4, flicks.count { it != null })
        assertEquals(null, KeyFlick.parse(listOf("x"), params, false, Locale.GERMAN))

        params.mPopupKeyLabelSources.add(POPUP_KEYS_LAYOUT)
        val key = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "relevant": [
            { "label": "!swipe_n!b" }, { "label": "x" } ] } }]]""")[0][0].compute(params)!!.toKeyParams(params)
        assertEquals(listOf("x"), key.mPopupKeys?.map { it.mLabel })
        assertEquals("x", key.mHintLabel)
        assertEquals(null, key.flicks) // only used with flick typing
        val onlyFlicks = LayoutParser.parseJsonString("""[[{ "label": "a", "popup": { "main": { "label": "!swipe_n!b" } } }]]""")
        assertEquals(null, onlyFlicks[0][0].compute(params)!!.toKeyParams(params).mPopupKeys)
    }

    @Test fun `all flick actions exist and have an icon or label`() {
        val actions = listOf(KeyFlick.actionsFor(",", true, false), KeyFlick.actionsFor(".", false, true),
            KeyFlick.actionsFor("action", false, false), KeyFlick.actionsFor("delete", false, false), KeyFlick.actionsFor("emoji", false, false))
        for (action in actions) {
            val flicks = KeyFlick.parse(action!!, params, false, Locale.ENGLISH)!!.filterNotNull()
            assertEquals(action.size, flicks.size)
            flicks.forEach { assertTrue(it.code < 0 && it.code != KeyCode.MULTIPLE_CODE_POINTS && it.code != KeyCode.NOT_SPECIFIED, "$it") }
        }
        assertEquals(null, KeyFlick.actionsFor("a", false, false))
    }

    @Test fun accessibilityDispatchesOnlyAvailableFlicks() {
        val name = LayoutUtilsCustom.getLayoutName("accessible", LayoutType.MAIN, Locale.ENGLISH)
        val file = LayoutUtilsCustom.getLayoutFile(name, LayoutType.MAIN, latinIME)
        val board = try {
            file.writeText("q\nw\ne\n\na\nh !swipe_e!p !swipe_w!\nd\n\nz\nx\nc")
            LayoutUtilsCustom.onLayoutFileChanged()
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, name, true)
            buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, flickTyping = true).first
        } finally {
            file.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
        }
        val events = mutableListOf<Int>()
        val view = object : KeyboardView(ContextThemeWrapper(latinIME, KeyboardTheme.getKeyboardTheme(latinIME).mStyleId)) {
            override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
                events.add(event.action)
                return true
            }
        }
        view.setKeyboard(board)
        val provider = KeyboardAccessibilityDelegate(view, helium314.keyboard.keyboard.KeyDetector()).getAccessibilityNodeProvider(view)
        val index = board.sortedKeys.indexOfFirst { it.code == 'h'.code }
        val key = board.sortedKeys[index]
        fun actions() = checkNotNull(provider.createAccessibilityNodeInfo(index)).actionList
        val east = 0x01000000 + FlickDirection.E.ordinal
        val blank = 0x01000000 + FlickDirection.W.ordinal
        assertEquals("p", actions().single { it.id == east }.label.toString())
        assertFalse(actions().any { it.id == blank })
        assertFalse(provider.performAction(index, blank, null))
        assertTrue(provider.performAction(index, east, null))
        key.isEnabled = false
        val disabledActions = actions().map { it.id }
        for (action in listOf(east, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,
            android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            assertFalse(action in disabledActions)
            assertFalse(provider.performAction(index, action, null))
        }
        assertTrue(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS in disabledActions)
        key.isEnabled = true
        board.mId.mEditorInfo.inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse(actions().any { it.id == east })
        assertFalse(provider.performAction(index, east, null))
        assertEquals(listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP), events)
    }

    @Test fun popupSymbolAlpha() {
        val key = LayoutParser.parseJsonString("""[[{ "label": "c", "popup": {
          "main": { "code":   -10001, "label": "x" }
    } }]]""").map { row -> row.mapNotNull { it.compute(params) } }.flatten().single()
        assertEquals("x", key.toKeyParams(params).mPopupKeys?.first()?.mLabel)
        assertEquals(-10001, key.toKeyParams(params).mPopupKeys?.first()?.mCode)
    }

    @Test fun canLoadKeyboard() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kb, keys) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET)
        assertEquals(kb.sortedKeys.size, keys.sumOf { it.size })
    }

    @Test fun `held physical key offers what the popup of the on-screen key inserts`() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.GERMAN, "qwerty", true)
        for (element in listOf(KeyboardId.ELEMENT_ALPHABET, KeyboardId.ELEMENT_ALPHABET_AUTOMATIC_SHIFTED)) {
            val (kb, _) = buildKeyboard(EditorInfo(), subtype, element)
            fun choices(typed: Char) = PhysicalKeyChoices.find(kb.sortedKeys, typed.code, Locale.GERMAN)
            val a = choices('a')
            assertTrue(a.containsAll(listOf("@", "ä")), a.toString()) // symbols too
            assertTrue(a.first() == "ä", a.toString()) // in popup order: the main language comes first
            assertTrue("a" !in a && "A" !in a, a.toString())
            assertTrue("ß" in choices('s'))
            assertTrue("Ä" in choices('A') && "ä" !in choices('A'), choices('A').toString())
            assertTrue("ẞ" in choices('S'))
            assertTrue("1" in choices('q'), choices('q').toString())
            assertEquals(emptyList(), choices(' '))
        }
    }

    @Test fun `alt typing a digit picks a held key choice on keyboards without number keys`() {
        fun pos(mode: String, alt: Boolean, ctrl: Boolean, char: Char) =
            PhysicalKeyChoices.altDigitPosition(mode, alt, ctrl, char.code)
        assertEquals(0, pos("alt", true, false, '1'))
        assertEquals(8, pos("number", true, false, '9'))
        assertEquals(null, pos("alt", true, false, '0'))
        assertEquals(null, pos("alt", true, false, '@'))
        assertEquals(null, pos("alt", false, false, '1'))
        assertEquals(null, pos("alt", true, true, '1'))
        assertEquals(null, pos("ctrl", true, false, '1'))
        assertEquals(null, pos("disabled", true, false, '1'))
    }

    @Test fun `dvorak has 4 rows`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "dvorak", true)
        val (_, keys) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET)
        assertEquals(keys.size, 4)
    }

    @Test fun `de_DE has extra keys`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.GERMANY, "qwertz+", true)
        val (_, keys) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET)
        assertEquals(11, keys[0].size)
        assertEquals(11, keys[1].size)
        assertEquals(10, keys[2].size)
        val (_, keys2) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET_AUTOMATIC_SHIFTED)
        assertEquals(11, keys2[0].size)
        assertEquals(11, keys2[1].size)
        assertEquals(10, keys2[2].size)
    }

    @Test fun `popup key count does not depend on shift for (for simple layout)`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kb, keys) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET)
        val (kb2, keys2) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET_AUTOMATIC_SHIFTED)
        assertEquals(kb.sortedKeys.size, kb2.sortedKeys.size)
        keys.forEachIndexed { i, kpList -> kpList.forEachIndexed { j, kp ->
            assertEquals(kp.mPopupKeys?.size, keys2[i][j].mPopupKeys?.size)
        } }
        kb.sortedKeys.forEachIndexed { index, key ->
            assertEquals(key.popupKeys?.size, kb2.sortedKeys[index].popupKeys?.size)
        }
    }

    @Test fun `tamil_v4 layout builds successfully`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.forLanguageTag("ta-IN"), "tamil_v4", false)
        val (kb, keys) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET)
        assertEquals(5, keys.size)
        assertTrue(kb.sortedKeys.isNotEmpty())
        val (kbShifted, keysShifted) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED)
        assertEquals(5, keysShifted.size)
        assertTrue(kbShifted.sortedKeys.isNotEmpty())
    }

    @Test fun parseExistingLayouts() {
        val dir = File("src/main/assets/layouts")
        dir.walk().forEach {
            if (it.isDirectory) return@forEach
            val content = it.readText()
            if (it.endsWith(".json"))
                LayoutParser.parseJsonString(content)
            else LayoutParser.parseSimpleString(content)
        }
    }

    @Test fun simpleWithLabelPopupHasCode() {
        val keys = LayoutParser.parseSimpleString("""
            a symbol
            b esc
            c undo

            d $$$
            e $$$1
            f blah
            tab timestamp
    """).map { row -> row.mapNotNull { it.compute(params)?.toKeyParams(params) } }.flatten()
        assertEquals("?123", keys[0].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.SYMBOL, keys[0].mPopupKeys?.first()?.mCode)
        assertEquals("ESC", keys[1].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.ESCAPE, keys[1].mPopupKeys?.first()?.mCode)
        assertEquals(null, keys[2].mPopupKeys?.first()?.mLabel)
        assertEquals("undo", keys[2].mPopupKeys?.first()?.mIconName)
        assertEquals(KeyCode.UNDO, keys[2].mPopupKeys?.first()?.mCode)
        assertEquals("$", keys[3].mPopupKeys?.first()?.mLabel)
        assertEquals('$'.code, keys[3].mPopupKeys?.first()?.mCode)
        assertEquals("£", keys[4].mPopupKeys?.first()?.mLabel)
        assertEquals('£'.code, keys[4].mPopupKeys?.first()?.mCode)
        assertEquals("blah", keys[5].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, keys[5].mPopupKeys?.first()?.mCode)
        assertEquals("tab_key", keys[6].mIconName)
        assertEquals(KeyCode.TAB, keys[6].mCode)
        assertEquals("⌚", keys[6].mPopupKeys?.first()?.mLabel)
        assertEquals(KeyCode.TIMESTAMP, keys[6].mPopupKeys?.first()?.mCode)
    }

    private data class Expected(val code: Int, val label: String? = null, val icon: String? = null, val text: String? = null, val popups: List<Pair<String?, Int>>? = null, val background: Int? = null)

    private fun assertIsExpected(json: String, expected: Expected) {
        assertAreExpected(json, listOf(expected))
    }

    private fun assertAreExpected(json: String, expected: List<Expected>) {
        val keys = LayoutParser.parseJsonString(json)
            .map { row -> row.mapNotNull { it.compute(params) } }.flatten()
        keys.forEachIndexed { index, keyData ->
            println("data: key ${keyData.label}: code ${keyData.code}, popups: ${keyData.popup.getPopupKeyLabels(params)}")
            val keyParams = keyData.toKeyParams(params)
            println("params: key ${keyParams.mLabel}: code ${keyParams.mCode}, popups: ${keyParams.mPopupKeys?.toList()}")
            assertEquals(expected[index].label, keyParams.mLabel)
            expected[index].icon?.let { assertEquals(it, keyParams.mIconName) }
            assertEquals(expected[index].code, keyParams.mCode)
            // todo (later): what's wrong with popup order?
            expected[index].popups?.let { assertEquals(it.sortedBy { p -> p.first }, keyParams.mPopupKeys?.mapNotNull { k -> k.mLabel to k.mCode }?.sortedBy { p -> p.first }) }
            expected[index].text?.let { assertEquals(it, keyParams.outputText) }
            expected[index].background?.let { assertEquals(it, keyParams.mBackgroundType) }
            assertTrue(LayoutUtilsCustom.checkKeys(listOf(listOf(keyParams))))
        }
    }

    @Test fun editingCustomLayoutRefreshesGeometryAndProximity() {
        val name = LayoutUtilsCustom.getLayoutName("geometry", LayoutType.MAIN, Locale.ENGLISH)
        val file = LayoutUtilsCustom.getLayoutFile(name, LayoutType.MAIN, latinIME)
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, name, true)
        fun load(layout: String): Keyboard {
            file.writeText(LayoutUtils.getContent(LayoutType.MAIN, layout, latinIME))
            LayoutUtilsCustom.onLayoutFileChanged()
            KeyboardLayoutSet.clearKeyboardCache()
            return buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET).first
        }

        try {
            val hex = load("hex_typewise")
            assertTrue(hex.isHexagonal)
            assertFalse(hex.hasProximityCharsCorrection('e'.code))
            val rectangular = load("qwerty")
            assertFalse(rectangular.isHexagonal)
            assertTrue(rectangular.hasProximityCharsCorrection('e'.code))
            assertTrue(hex.isHexagonal) // A new layout cannot change the geometry of existing keys.
        } finally {
            file.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
            KeyboardLayoutSet.clearKeyboardCache()
        }
    }

    @Test fun hexTypewisePopupKeys() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "hex_typewise", true)
        val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val allKeys = keys.flatten()
        val eKey = allKeys.first { it.mLabel == "e" }
        assertEquals("1", eKey.mPopupKeys?.first()?.mLabel)
        assertEquals("1", eKey.mHintLabel)

        val tKey = allKeys.first { it.mLabel == "t" }
        assertEquals("2", tKey.mPopupKeys?.first()?.mLabel)
        assertEquals("2", tKey.mHintLabel)

        val rKey = allKeys.first { it.mLabel == "r" }
        assertEquals("5", rKey.mPopupKeys?.first()?.mLabel)
        assertEquals("5", rKey.mHintLabel)

        val nKey = allKeys.first { it.mLabel == "n" }
        assertEquals("0", nKey.mPopupKeys?.first()?.mLabel)
        assertEquals("0", nKey.mHintLabel)

        val commaKey = allKeys.first { it.mLabel == "," }
        assertEquals("'", commaKey.mPopupKeys?.first()?.mLabel)
        assertEquals("'", commaKey.mHintLabel)

        val periodKey = allKeys.first { it.mLabel == "." }
        assertEquals("!", periodKey.mPopupKeys?.first()?.mLabel)
        assertEquals("!", periodKey.mHintLabel)
    }

    @Test fun turkishLayoutWithMoreSymbolsPopupKeys() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale("tr"), "turkish", true)
        val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val allKeys = keys.flatten()

        // 'q' has '1' as number hint on top row, and has '%' from symbols, and '~' from more_symbols in its popup keys
        val qKey = allKeys.first { it.mLabel == "q" }
        assertEquals("1", qKey.mHintLabel)
        val qPopupLabels = qKey.mPopupKeys?.mapNotNull { it.mLabel } ?: emptyList()
        assertTrue(qPopupLabels.contains("%"))
        assertTrue(qPopupLabels.contains("~"))
    }

    @Test fun bengaliUnijoyPopupKeysPrioritizeLayoutOverSymbols() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale("bn"), "bengali_unijoy", true)
        val (_, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val allKeys = keys.flatten()

        val kKey = allKeys.first { it.mLabel == "ক" }
        assertEquals("খ", kKey.mHintLabel)
        val kPopupLabels = kKey.mPopupKeys?.mapNotNull { it.mLabel } ?: emptyList()
        assertEquals("খ", kPopupLabels.firstOrNull(), "Layout popup key 'খ' must precede symbols in popup keys")
        // a key with popups of its own gets no symbols by position (#801)
        assertTrue("+" !in kPopupLabels, "No positional symbols expected: $kPopupLabels")
    }

    @Test fun turkishLayoutCustomMoreSymbolsAffectsButtons() {
        val customName = LayoutUtilsCustom.getLayoutName("custom_more_tr", LayoutType.MORE_SYMBOLS)
        // 12 keys in row 0 (with '[' on 11th and ']' on 12th), 11 keys in row 1, 9 keys in row 2 (with '<' on 8th and '>' on 9th)
        val row0 = "q\nw\ne\nr\nt\ny\nu\ni\no\np\n[\n]\n\n"
        val row1 = "a\ns\nd\nf\ng\nh\nj\nk\nl\n;\n'\n\n"
        val row2 = "z\nx\nc\nv\nb\nn\nm\n<\n>\n"
        LayoutUtilsCustom.getLayoutFile(customName + "txt", LayoutType.MORE_SYMBOLS, latinIME).writeText(row0 + row1 + row2)
        LayoutUtilsCustom.onLayoutFileChanged()

        val layouts = LayoutType.getLayoutMap(null).apply {
            put(LayoutType.MAIN, "turkish")
            put(LayoutType.MORE_SYMBOLS, customName)
        }
        val subtype = RichInputMethodSubtype.get(SubtypeUtilsAdditional.createAdditionalSubtype(
            Locale("tr"), "${Constants.Subtype.ExtraValue.KEYBOARD_LAYOUT_SET}=${layouts.toExtraValue()}", true, true
        ))

        val (_, keys) = buildKeyboard(EditorInfo(), subtype.rawSubtype, KeyboardId.ELEMENT_ALPHABET)
        val allKeys = keys.flatten()

        val gKey = allKeys.first { it.mLabel == "ğ" }
        val uKey = allKeys.first { it.mLabel == "ü" }
        val oKey = allKeys.first { it.mLabel == "ö" }
        val cKey = allKeys.first { it.mLabel == "ç" }

        assertEquals("[", gKey.mHintLabel)
        assertEquals("]", uKey.mHintLabel)
        assertEquals("<", oKey.mHintLabel)
        assertEquals(">", cKey.mHintLabel)

        assertTrue(gKey.mPopupKeys?.any { it.mLabel == "[" } == true)
        assertTrue(uKey.mPopupKeys?.any { it.mLabel == "]" } == true)
        assertTrue(oKey.mPopupKeys?.any { it.mLabel == "<" } == true)
        assertTrue(cKey.mPopupKeys?.any { it.mLabel == ">" } == true)
    }

    @Test fun `popups added for one keyboard do not stay in the cached layout`() {
        for (layout in listOf("qwerty", "bengali_unijoy")) { // simple and json
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, layout, true)
            val (kb, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
            assertTrue(keys.flatten().any { key -> key.mPopupKeys?.any { it.mLabel == "1" } == true }) // it was added
            params.mId = kb.mId
            val cached = LayoutParser.parseLayout(LayoutType.MAIN, params, latinIME).flatten()
            assertTrue(cached.isNotEmpty())
            assertTrue(cached.all { it.popup.numberLabel == null && it.popup.symbols == null }, layout)
        }
    }

    @Test fun `the popup order of a symbols key is not used for letters`() {
        val customName = LayoutUtilsCustom.getLayoutName("custom_more_order", LayoutType.MORE_SYMBOLS)
        LayoutUtilsCustom.getLayoutFile(customName + "txt", LayoutType.MORE_SYMBOLS, latinIME).writeText("< !fixedOrder!3 ‹ ≤ «\n> !\n")
        LayoutUtilsCustom.onLayoutFileChanged()
        val layouts = LayoutType.getLayoutMap(null).apply {
            put(LayoutType.MAIN, "turkish")
            put(LayoutType.MORE_SYMBOLS, customName)
        }
        val subtype = SubtypeUtilsAdditional.createAdditionalSubtype(
            Locale("tr"), "${Constants.Subtype.ExtraValue.KEYBOARD_LAYOUT_SET}=${layouts.toExtraValue()}", true, true
        )
        val (kb, _) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val q = kb.sortedKeys.first { it.label == "q" }
        assertTrue(q.popupKeys!!.map { it.mLabel }.containsAll(listOf("<", "‹", "≤", "«")))
        assertEquals(kb.sortedKeys.first { it.label == "e" }.mPopupKeysColumnAndFlags, q.mPopupKeysColumnAndFlags)
        assertTrue(kb.sortedKeys.first { it.label == "w" }.popupKeys!!.any { it.mLabel == "!" }) // not a directive
    }

    @Test fun `the content of a layout with extra keys is the one of the layout`() {
        val content = LayoutUtils.getContentWithPlus("qwertz+", Locale.GERMANY, latinIME)
        assertTrue(content.startsWith("q\nw\ne\nr\nt\nz\n"), content.take(30))
        assertTrue("ü" in content)
    }

    @Test fun `broken json is not accepted as a simple layout`() {
        for (json in listOf(
            """[[{ "label": "a", "bad": 1 }]]""",
            """[ [ { "label": "a" } , { "label": "b" """,
            "// comment\n[[\n{\n\"label\": \"a\"\n}",
            "[[{ label: a, bad: 1 }]]",
        )) assertFalse(LayoutUtilsCustom.checkLayout(json, latinIME), json)
        for (layout in listOf("[\n]\n{\n}\n:", "[ { \" :\n]", "// a\nb", """[[{ "label": "a" }]]"""))
            assertTrue(LayoutUtilsCustom.checkLayout(layout, latinIME), layout)
    }

    @Test fun customLayoutBuildsSuccessfully() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kb, keys) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_CUSTOM1)
        assertEquals(KeyboardId.ELEMENT_CUSTOM1, kb.mId.mElementId)
        assertTrue(keys.isNotEmpty())
    }

    private fun trainingView(): MainKeyboardView {
        latinIME.prefs().edit { putBoolean(Settings.PREF_THUMBKEY_TRAINING_MODE, true) }
        Settings.getInstance().loadSettings(latinIME)
        val context = ContextThemeWrapper(latinIME, KeyboardTheme.getKeyboardTheme(latinIME).mStyleId)
        return MainKeyboardView(context).apply { id = R.id.keyboard_view }
    }

    private fun accepted(event: Event, space: Int = SpaceState.NONE) =
        InputTransaction(Settings.getValues(), event, 0, space, 0).apply { setDidAffectContents() }

    @Test fun trainingAlternatesAndIgnoresOutputFromPreviousEditor() {
        val view = trainingView()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, LayoutUtils.TWO_HANDS, true)
        for (split in listOf(false, true)) {
            val keyboard = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, split).first
            view.setKeyboard(keyboard)
            val session = checkNotNull(view.training)
            val (left, right) = keyboard.sortedKeys.filter { it.code == 'h'.code }.sortedBy { it.x }
            val tap = accepted(Event.createSoftwareKeypressEvent(left.code, 0, left.x, left.y, false))
            session.dispatch(left, left.code) { } // no editor output
            assertFalse(session.isDisabled(left))
            session.dispatch(left, left.code) { session.onInput(tap) }
            assertTrue(session.isDisabled(left))
            assertFalse(session.isDisabled(right))
            val pick = Event.createSuggestionPickedEvent(SuggestedWordInfo(CompletionInfo(1, 0, "hello")))
            session.onInput(accepted(pick))
            assertTrue(session.isDisabled(right))
            session.dispatch(left, left.code) {
                session.reset()
                session.onInput(tap)
            }
            assertFalse(session.isDisabled(left))
            assertFalse(session.isDisabled(right))
        }
    }

    @Test fun repeatedKeysOnTheSameHalfDoNotActivateTraining() {
        val view = trainingView()
        val full = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET).first
        view.setKeyboard(full)
        assertTrue(view.training != null)
        // Preserve every duplicate and its actions, but put all the keys left of center.
        val oneSide = object : Keyboard(full) { init { mOccupiedWidth *= 2 } }
        view.setKeyboard(oneSide)
        assertEquals(null, view.training)
    }

    @Test fun trainingWithdrawsFlickActionsOnTheDimmedSide() {
        val view = trainingView()
        val board = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET).first
        view.setKeyboard(board)
        val provider = MainKeyboardAccessibilityDelegate(view, KeyDetector()).getAccessibilityNodeProvider(view)
        val (left, right) = board.sortedKeys.filter { it.code == 'h'.code }.sortedBy { it.x }
        fun node(key: Key) = checkNotNull(provider.createAccessibilityNodeInfo(board.sortedKeys.indexOf(key)))
        val action = node(left).actionList.first { it.id in 0x01000000..0x01000007 }.id
        val session = checkNotNull(view.training)
        val tap = accepted(Event.createSoftwareKeypressEvent(left.code, 0, left.x, left.y, false))
        session.dispatch(left, left.code) { session.onInput(tap) }
        assertFalse(node(left).isEnabled)
        assertFalse(node(left).actionList.any { it.id == action })
        assertFalse(provider.performActionForKey(left, action))
        assertTrue(node(right).isEnabled)
        session.reset()
        assertTrue(node(left).actionList.any { it.id == action })
    }

    @Test fun trainingRechecksOverlappingTouchesAndAttributesPopupToParent() {
        val view = trainingView()
        val subtype = twoHandsSubtype()
        val board = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, split = true).first
        view.setKeyboard(board)
        val session = checkNotNull(view.training)
        val (left, right) = board.sortedKeys.filter { it.code == 'h'.code }.sortedBy { it.x }
        val otherLeft = board.sortedKeys.filter { it.code == 'i'.code }.minBy { it.x }
        assertTrue(session.accepts(left))
        assertTrue(session.accepts(otherLeft))
        val popup = session.popupListener(left, object : KeyboardActionListener.Adapter() {
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
                session.onInput(accepted(Event.createSoftwareKeypressEvent(primaryCode, 0, x, y, isKeyRepeat)))
            }
        })
        popup.onCodeInput('p'.code, right.x, right.y, false)
        assertTrue(session.isDisabled(left))
        session.dispatch(otherLeft, otherLeft.code) { error("same-side touch reached the editor") }
        assertFalse(session.accepts(right))
        session.reset()
        assertTrue(session.accepts(right))
        val delete = board.sortedKeys.filter { it.code == KeyCode.DELETE }.minBy { it.x }
        val deleted = accepted(Event.createSoftwareKeypressEvent(KeyCode.DELETE, 0, delete.x, delete.y, true))
        repeat(3) { session.dispatch(delete, KeyCode.DELETE) { session.onInput(deleted) } }
        assertTrue(session.isDisabled(left))
        assertTrue(session.accepts(delete))
        val enter = board.sortedKeys.first { it.code == Constants.CODE_ENTER && it.x > board.mOccupiedWidth / 2 }
        repeat(2) {
            session.dispatch(enter, Constants.CODE_ENTER) {
                session.onInput(accepted(Event.createSoftwareKeypressEvent(Constants.CODE_ENTER, 0, enter.x, enter.y, false)))
            }
        }
        assertTrue(session.accepts(enter))
    }

    @Test fun trainingWaitsForCutAndPasteButCountsShiftImmediately() {
        val view = trainingView()
        val board = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET, split = true).first
        view.setKeyboard(board)
        val session = checkNotNull(view.training)
        val shift = board.sortedKeys.filter { it.code == KeyCode.SHIFT }.minBy { it.x }
        for (code in listOf(KeyCode.CLIPBOARD_CUT, KeyCode.CLIPBOARD_PASTE)) {
            session.dispatch(shift, code) {}
            assertFalse(session.isDisabled(shift))
            session.dispatch(shift, code) {
                session.onInput(accepted(Event.createSoftwareKeypressEvent(code, 0, shift.x, shift.y, false)))
            }
            assertTrue(session.isDisabled(shift))
            session.reset()
        }
        session.dispatch(shift, KeyCode.SHIFT) {}
        assertTrue(session.isDisabled(shift))
        view.closing()
    }

    @Test fun trainingCountsSharedSpaceOnceAndFlagsRedundantSpace() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        val view = trainingView()
        val board = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET).first
        view.setKeyboard(board)
        val session = checkNotNull(view.training)
        val (left, right) = board.sortedKeys.filter { it.code == 'h'.code }.sortedBy { it.x }
        val space = board.sortedKeys.single { it.code == Constants.CODE_SPACE }
        val spaceEvent = Event.createSoftwareKeypressEvent(space.code, 0, space.x, space.y, false)
        session.dispatch(left, left.code) {
            session.onInput(accepted(Event.createSoftwareKeypressEvent(left.code, 0, left.x, left.y, false)))
        }
        assertTrue(session.isDisabled(left))
        repeat(2) {
            session.dispatch(space, space.code) { session.onInput(accepted(spaceEvent)) }
            assertTrue(session.isDisabled(right))
        }
        val vibrator = shadowOf(checkNotNull(latinIME.getSystemService(Vibrator::class.java)))
        assertFalse(vibrator.isVibrating)
        session.dispatch(space, space.code) { session.onInput(accepted(spaceEvent, SpaceState.PHANTOM)) }
        assertEquals(40L, vibrator.milliseconds)
        assertTrue(session.isDisabled(right))
        assertFalse(session.accepts(left))
        view.closing()
    }

    @Test fun trainingCountsOnlyDeleteSwipesThatDeleteText() {
        val view = trainingView()
        val board = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET, split = true).first
        view.setKeyboard(board)
        val session = checkNotNull(view.training)
        val delete = board.sortedKeys.filter { it.code == KeyCode.DELETE }.minBy { it.x }
        val left = board.sortedKeys.filter { it.code == 'h'.code }.minBy { it.x }
        var releases = 0
        view.setKeyboardActionListener(object : KeyboardActionListener.Adapter() {
            override fun onUpWithDeletePointerActive() {
                releases++
                if (releases == 2) {
                    val event = Event.createSoftwareKeypressEvent(KeyCode.DELETE, 0, delete.x, delete.y, false)
                    session.onInput(accepted(event))
                }
            }
        })
        fun swipe(time: Long) {
            fun send(action: Int, dt: Long, dx: Float) {
                val event = MotionEvent.obtain(time, time + dt, action,
                    delete.x + delete.width / 2f + dx, delete.y + delete.height / 2f, 0)
                view.processMotionEvent(event)
                event.recycle()
            }
            send(MotionEvent.ACTION_DOWN, 0, 0f)
            send(MotionEvent.ACTION_MOVE, 30, -100f)
            send(MotionEvent.ACTION_UP, 60, -100f)
        }
        swipe(1000)
        assertFalse(session.isDisabled(left))
        swipe(1300)
        assertEquals(2, releases)
        assertTrue(session.isDisabled(left))
        assertTrue(session.accepts(delete))
        view.closing()
    }

    @Test fun trainingAcceptsOverlappingAlternatingThumbsAndRejectsTheNextSameSideTap() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_VIBRATE_ON, false) }
        val vibrator = shadowOf(checkNotNull(latinIME.getSystemService(Vibrator::class.java)))
        val view = trainingView()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, LayoutUtils.TWO_HANDS, true)
        val board = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET).first
        view.setKeyboard(board)
        view.setKeyPreviewPopupEnabled(false)
        val sent = mutableListOf<Int>()
        view.setKeyboardActionListener(object : KeyboardActionListener.Adapter() {
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
                sent.add(primaryCode)
                val event = Event.createSoftwareKeypressEvent(primaryCode, 0, x, y, isKeyRepeat)
                view.training?.onInput(accepted(event))
            }
        })
        val (left, right) = board.sortedKeys.filter { it.code == 'h'.code }.sortedBy { it.x }
        fun send(key: Key, action: Int, time: Long, dx: Float = 0f) {
            val tracker = PointerTracker.getPointerTracker(if (key === left) 0 else 1)
            val x = key.x + key.width / 2f
            val y = key.y + key.height / 2f
            val event = MotionEvent.obtain(1000L, time, action, x + dx, y, 0)
            tracker.processMotionEvent(event, view.keyDetector)
            event.recycle()
        }
        send(left, MotionEvent.ACTION_DOWN, 1000)
        send(left, MotionEvent.ACTION_MOVE, 1040, 60f)
        send(left, MotionEvent.ACTION_UP, 1070, 60f)
        send(right, MotionEvent.ACTION_DOWN, 1200)
        send(left, MotionEvent.ACTION_POINTER_DOWN, 1210)
        send(right, MotionEvent.ACTION_POINTER_UP, 1240)
        send(left, MotionEvent.ACTION_UP, 1270)
        assertFalse(vibrator.isVibrating)
        send(left, MotionEvent.ACTION_DOWN, 1400)
        send(left, MotionEvent.ACTION_UP, 1450)
        assertEquals(40L, vibrator.milliseconds)
        assertEquals(listOf('p'.code, 'h'.code, 'h'.code), sent)
        view.closing()
    }

    @Test fun twoHandsTrainingPausesInBothCompactModes() {
        val view = trainingView()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, LayoutUtils.TWO_HANDS, true)
        val full = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET).first
        for (floating in listOf(false, true)) {
            view.setKeyboard(full)
            val session = checkNotNull(view.training)
            view.setKeyboard(buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED).first)
            assertTrue(view.training === session)
            view.setKeyboard(buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET,
                oneHanded = !floating, floating = floating).first)
            assertEquals(null, view.training)
            view.setKeyboard(full)
            assertTrue(view.training != null && view.training !== session)
        }
        view.setKeyboard(buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_NUMPAD).first)
        assertEquals(null, view.training) // the ordinary numpad has no matching keys on the opposite side
        assertTrue(latinIME.prefs().getBoolean(Settings.PREF_THUMBKEY_TRAINING_MODE, false))
    }

    @Test fun japanese12KeyGrid() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
        val (_, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val keys = rows.map { row -> row.filter { !it.isSpacer } }

        // four rows of five keys: the grid brings its own side keys, nothing is added by the functional layout
        assertEquals(listOf(5, 5, 5, 5), keys.map { it.size })
        assertEquals(listOf("あ", "か", "さ"), keys[0].subList(1, 4).map { it.mLabel })
        assertEquals(listOf("た", "な", "は"), keys[1].subList(1, 4).map { it.mLabel })
        assertEquals(listOf("ま", "や", "ら"), keys[2].subList(1, 4).map { it.mLabel })
        assertEquals(listOf("、", "わ", "。"), keys[3].subList(1, 4).map { it.mLabel })
        assertEquals(KeyCode.DELETE, keys[0][4].mCode)
        assertEquals(KeyCode.ARROW_LEFT, keys[1][0].mCode)
        assertEquals(KeyCode.ARROW_RIGHT, keys[1][4].mCode)
        assertEquals(KeyCode.LANGUAGE_SWITCH, keys[2][0].mCode)
        assertEquals(Constants.CODE_SPACE, keys[2][4].mCode)
        assertEquals(KeyCode.SYMBOL_ALPHA, keys[3][0].mCode)

        // popups keep the order of the kana table and hold nothing else (no number or symbol hints added)
        val popups = keys.flatten().associate { it.mLabel to it.mPopupKeys?.map { p -> p.mLabel }.orEmpty() }
        assertEquals("あいうえおぁぃぅぇぉ", popups.getValue("あ").joinToString(""))
        assertEquals("はひふへほばびぶべぼぱぴぷぺぽ", popups.getValue("は").joinToString(""))
        assertEquals("たちつてとだぢづでどっ", popups.getValue("た").joinToString(""))
        assertEquals("やゆよゃゅょ", popups.getValue("や").joinToString(""))

        // every popup is typed as exactly its own kana
        keys.flatten().filter { it.mLabel != null && popups.getValue(it.mLabel).isNotEmpty() }.forEach { key ->
            key.mPopupKeys!!.forEach { assertEquals(it.mLabel!!.single().code, it.mCode, "popup ${it.mLabel}") }
        }
    }

    @Test fun japanese12KeyFlicksAreTheStandardOnes() {
        val content = latinIME.assets.open("layouts/main/${LayoutUtils.JAPANESE_12KEY}.json").reader().use { it.readText() }
        val directions = listOf(FlickDirection.W, FlickDirection.N, FlickDirection.E, FlickDirection.S)
        val flicks = LayoutParser.parseJsonString(content).flatten().map { it.compute(params)!! }.mapNotNull { key ->
            val parsed = KeyFlick.parse(key.popup.getPopupKeyLabels(params)?.toList() ?: return@mapNotNull null, params, false, Locale.JAPANESE)
                ?: return@mapNotNull null
            parsed.filterNotNull().forEach { assertEquals(it.label!!.single().code, it.code) }
            key.label to directions.joinToString("") { parsed[it.ordinal]?.label ?: "_" }
        }.toMap()
        assertEquals(mapOf(
            "あ" to "いうえお", "か" to "きくけこ", "さ" to "しすせそ", "た" to "ちつてと", "な" to "にぬねの", "は" to "ひふへほ",
            "ま" to "みむめも", "や" to "「ゆ」よ", "ら" to "りるれろ", "、" to "。？！…", "わ" to "をんー〜", "。" to "「_」_"
        ), flicks)
    }

    @Test fun swipesOnLettersAreGesturesFlicksOrNothing() {
        val latin = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val kana = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
        fun flickCount(subtype: InputMethodSubtype, flickTyping: Boolean, fullSwipe: Boolean = false) =
            buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, false, flickTyping, fullSwipe).first
                .let { kb -> kb.sortedKeys.count { KeyFlick.allOf(it, kb) != null } }
        assertEquals(0, flickCount(latin, false))
        assertTrue(flickCount(latin, true) > 26)
        assertTrue(flickCount(kana, false) >= 12) // no words to swipe there, so always flicks
        assertEquals(0, flickCount(kana, false, fullSwipe = true))

        val hadGestureLib = JniUtils.sHaveGestureLib
        JniUtils.sHaveGestureLib = true
        fun gestureAndFlick(gesture: Boolean, flick: Boolean, fullSwipe: String = "none"): Pair<Boolean, Boolean> {
            latinIME.prefs().edit {
                putBoolean(Settings.PREF_GESTURE_INPUT, gesture)
                putBoolean(Settings.PREF_FLICK_TYPING, flick)
                putString(Settings.PREF_FULL_KEYBOARD_SWIPE, fullSwipe)
            }
            Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH, Settings.getValues().mInputAttributes, "Latn")
            return Settings.getValues().mGestureInputEnabled to Settings.getValues().mFlickTyping
        }
        try {
            assertEquals(true to false, gestureAndFlick(true, false))
            assertEquals(false to true, gestureAndFlick(false, true))
            assertEquals(false to false, gestureAndFlick(false, false))
            assertEquals(false to true, gestureAndFlick(true, true)) // never both
            assertEquals(false to false, gestureAndFlick(true, true, "switch_language"))
        } finally {
            JniUtils.sHaveGestureLib = hadGestureLib
            latinIME.prefs().edit {
                remove(Settings.PREF_GESTURE_INPUT)
                remove(Settings.PREF_FLICK_TYPING)
                remove(Settings.PREF_FULL_KEYBOARD_SWIPE)
            }
        }
    }

    @Test fun japanese12KeyBottomRowIsNotTheSpaceRow() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
        val (kb, _) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val bottom = KeyboardBottomRowGeometry.findBottomRowKey(kb.sortedKeys)!!
        // the emoji and clipboard bottom rows line up with the symbols / enter row, not with the space bar above it
        assertEquals(kb.sortedKeys.first { it.code == KeyCode.SYMBOL_ALPHA }.y, bottom.y)
        assertTrue(kb.sortedKeys.first { it.code == Constants.CODE_SPACE }.y < bottom.y)
    }

    @Test fun qwertyBottomRowIsTheSpaceRow() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kb, _) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
        val space = kb.sortedKeys.first { it.code == Constants.CODE_SPACE }
        val bottom = KeyboardBottomRowGeometry.findBottomRowKey(kb.sortedKeys)!!
        assertEquals(space.y, bottom.y)
        assertEquals(space.height, bottom.height)
    }

    // #1124
    @Test fun moreSymbolsCanBeTurnedOffInPopups() {
        val prefs = latinIME.prefs()
        val original = prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null)
        fun popupsOfA(order: String): List<String> {
            prefs.edit { putString(Settings.PREF_POPUP_KEYS_ORDER, order) }
            Settings.getInstance().loadSettings(latinIME)
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
            val (_, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
            return rows.flatten().first { it.mLabel == "a" }.mPopupKeys.orEmpty().map { it.mLabel!! }
        }
        try {
            // an order saved before "more_symbols" existed keeps the symbols of both layouts
            val both = popupsOfA("symbols:true")
            val symbols = popupsOfA("symbols:true|more_symbols:false")
            val more = popupsOfA("symbols:false|more_symbols:true")
            assertTrue(symbols.isNotEmpty())
            assertTrue(more.isNotEmpty())
            assertEquals((symbols + more).distinct(), both)
            assertTrue(symbols.size < both.size)
            assertEquals((more + symbols).distinct(), popupsOfA("more_symbols:true|symbols:true"))
            assertEquals(emptyList(), popupsOfA("symbols:false"))
        } finally {
            prefs.edit { if (original == null) remove(Settings.PREF_POPUP_KEYS_ORDER) else putString(Settings.PREF_POPUP_KEYS_ORDER, original) }
            Settings.getInstance().loadSettings(latinIME)
        }
    }

    @Test fun ordersWithoutMoreSymbolsGetItNextToSymbols() {
        assertEquals("number:true|symbols:false|more_symbols:false|layout:true", withMoreSymbols("number:true|symbols:false|layout:true"))
        val complete = "more_symbols:false|number:true|symbols:true"
        assertEquals(complete, withMoreSymbols(complete))
        assertEquals("", withMoreSymbols(""))
    }

    @Test fun japanese12KeyPopupsStayWhenLayoutPopupsAreTurnedOff() {
        val prefs = latinIME.prefs()
        val original = prefs.getString(Settings.PREF_POPUP_KEYS_ORDER, null)
        try {
            prefs.edit { putString(Settings.PREF_POPUP_KEYS_ORDER,
                POPUP_KEYS_ORDER_DEFAULT.replace(POPUP_KEYS_LAYOUT + Separators.KV + true, POPUP_KEYS_LAYOUT + Separators.KV + false)) }
            Settings.getInstance().loadSettings(latinIME)
            assertTrue(POPUP_KEYS_LAYOUT !in Settings.getValues().mPopupKeyTypes)
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
            val (_, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET)
            val na = rows.flatten().first { it.mLabel == "な" }
            assertEquals("なにぬねの", na.mPopupKeys.orEmpty().joinToString("") { it.mLabel!! })
        } finally {
            prefs.edit { if (original == null) remove(Settings.PREF_POPUP_KEYS_ORDER) else putString(Settings.PREF_POPUP_KEYS_ORDER, original) }
            Settings.getInstance().loadSettings(latinIME)
        }
    }

    @Test fun transparentTrainingKeepsTheDimmedKeyAndInputDelay() {
        val prefs = latinIME.prefs()
        KeyboardTheme.writeUserColors(prefs, "Clear", listOf(
            ColorSetting(KeyboardTheme.COLOR_TRAINING_FEEDBACK, false, 0x00ff3399)
        ))
        prefs.edit {
            putBoolean(Settings.PREF_THEME_DAY_NIGHT, false)
            putString(Settings.PREF_THEME_COLORS, "Clear")
        }
        val view = trainingView()
        val board = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET).first
        view.setKeyboard(board)
        val session = checkNotNull(view.training)
        val (left, right) = board.sortedKeys.filter { it.code == 'h'.code }.sortedBy { it.x }
        session.dispatch(left, left.code) {
            session.onInput(accepted(Event.createSoftwareKeypressEvent(left.code, 0, left.x, left.y, false)))
        }
        val drawn = mutableListOf<Pair<Int, Int>>()
        val canvas = object : Canvas() {
            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, p: android.graphics.Paint) {
                drawn.add(p.color to p.alpha)
            }
        }
        session.drawFeedback(left, canvas)
        assertTrue(session.accepts(right))
        assertFalse(session.accepts(left))
        assertFalse(session.accepts(right))
        session.drawFeedback(left, canvas)
        assertEquals(2, drawn.size)
        assertEquals(drawn[0], drawn[1])
        session.reset()
        assertTrue(session.accepts(right))
        view.closing()
    }

    @Test fun japanese12KeyIsNotSplit() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
        val (kb, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, split = true)
        assertTrue(kb.mId.mIsSplitLayout && kb.mId.isKanaGrid)
        assertEquals(listOf(5, 5, 5, 5), rows.map { it.size }) // no spacers either
    }

    @Test fun copyOfJapanese12KeyIsStillAKanaGrid() {
        val content = latinIME.assets.open("layouts/main/${LayoutUtils.JAPANESE_12KEY}.json").reader().use { it.readText() }
        assertTrue(LayoutUtilsCustom.checkLayout(content, latinIME))
        val name = LayoutUtilsCustom.getLayoutName("my kana", LayoutType.MAIN, Locale.JAPANESE)
        val file = LayoutUtilsCustom.getLayoutFile(name, LayoutType.MAIN, latinIME)
        try {
            file.writeText(content)
            LayoutUtilsCustom.onLayoutFileChanged()
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, name, true)
            val (kb, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, split = true)
            assertTrue(kb.mId.isKanaGrid)
            assertEquals(listOf(5, 5, 5, 5), rows.map { it.size })
        } finally {
            file.delete()
            LayoutUtilsCustom.onLayoutFileChanged()
        }
    }

    @Test fun otherLayoutsAndTheSymbolsKeyboardAreNotKanaGrids() {
        val japanese = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
        assertFalse(buildKeyboard(EditorInfo(), japanese, KeyboardId.ELEMENT_SYMBOLS).first.mId.isKanaGrid)
        val qwerty = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        assertFalse(buildKeyboard(EditorInfo(), qwerty, KeyboardId.ELEMENT_ALPHABET).first.mId.isKanaGrid)
    }

    @Test fun trainingFlashUsesTheCurrentThemeAccent() {
        val view = trainingView()
        val board = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET).first
        view.setKeyboard(board)
        val session = checkNotNull(view.training)
        val key = board.sortedKeys.first { it.code == 'h'.code }
        var previous: Int? = null
        for (theme in listOf(KeyboardTheme.THEME_WARM_NIGHT, KeyboardTheme.THEME_FOREST)) {
            latinIME.prefs().edit {
                putBoolean(Settings.PREF_THEME_DAY_NIGHT, false)
                putString(Settings.PREF_THEME_COLORS, theme)
            }
            Settings.getInstance().loadSettings(latinIME)
            session.dispatch(key, key.code) {
                session.onInput(accepted(Event.createSoftwareKeypressEvent(key.code, 0, key.x, key.y, false)))
            }
            assertFalse(session.accepts(key))
            val paint = android.graphics.Paint()
            session.drawFeedback(key, object : Canvas() {
                override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, p: android.graphics.Paint) {
                    paint.color = p.color
                }
            })
            val accent = Settings.getValues().mColors.get(ColorType.ACTION_KEY_BACKGROUND)
            assertEquals(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 0x99), paint.color)
            assertNotEquals(previous, paint.color)
            previous = paint.color
            session.reset()
        }
        view.closing()
    }

    @Test fun japanese12KeyKeepsNormalSymbolsKeyboard() {
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.JAPANESE, LayoutUtils.JAPANESE_12KEY, true)
        val (_, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_SYMBOLS)
        val codes = rows.flatten().map { it.mCode }
        // symbols still get their functional keys, including the way back to the kana grid
        assertTrue(codes.containsAll(listOf(KeyCode.DELETE, KeyCode.SYMBOL_ALPHA, Constants.CODE_SPACE)), "$codes")
    }

    /** Follows Kommynct's test in pull request #1188. */
    @Test @Config(sdk = [35], qualifiers = "night") @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pressedFunctionalKeysChangeTheirBackgroundInDarkMode() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_THEME_KEY_BORDERS, true) }
        for (theme in listOf(KeyboardTheme.THEME_DYNAMIC, KeyboardTheme.THEME_DYNAMIC_VIVID, KeyboardTheme.THEME_DYNAMIC_SUBTLE)) {
            latinIME.prefs().edit { putString(Settings.PREF_THEME_COLORS_NIGHT, theme); putString(Settings.PREF_THEME_COLORS, theme) }
            Settings.getInstance().loadSettings(latinIME)
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
            val keyboard = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET).first
            val view = MainKeyboardView(ContextThemeWrapper(latinIME, KeyboardTheme.getKeyboardTheme(latinIME).mStyleId))
            view.setKeyboard(keyboard)
            val bitmap = Bitmap.createBitmap(keyboard.mOccupiedWidth, keyboard.mOccupiedHeight, Bitmap.Config.ARGB_8888)
            view.layout(0, 0, bitmap.width, bitmap.height)
            for (code in listOf(KeyCode.SHIFT, KeyCode.DELETE)) {
                val key = checkNotNull(keyboard.getKey(code))
                fun background(): Int {
                    view.draw(Canvas(bitmap))
                    // inside the key, above its icon
                    return bitmap.getPixel(key.drawX + key.drawWidth / 2 + view.paddingLeft, key.y + key.height / 6 + view.paddingTop)
                }
                val normal = background()
                view.onKeyPressed(key, false)
                assertNotEquals(normal, background(), "$theme, pressed key $code")
                view.onKeyReleased(key, false)
                assertEquals(normal, background(), "$theme, released key $code")
            }
        }
    }

    @Test fun glideAndFlickNeverHandleTheSameStroke() {
        val qwerty = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val glide = buildKeyboard(EditorInfo(), qwerty, KeyboardId.ELEMENT_ALPHABET).first
        val flick = buildKeyboard(EditorInfo(), twoHandsSubtype(), KeyboardId.ELEMENT_ALPHABET).first
        val attrs = latinIME.obtainStyledAttributes(null, R.styleable.MainKeyboardView, 0, R.style.MainKeyboardView)
        PointerTracker.init(attrs, null, mock(DrawingProxy::class.java))
        attrs.recycle()
        val events = mutableListOf<String>()
        PointerTracker.setKeyboardActionListener(object : KeyboardActionListener.Adapter() {
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
                events.add(primaryCode.toChar().toString())
            }
            override fun onStartBatchInput() { events.add("start") }
            override fun onEndBatchInput(batchPointers: InputPointers) {
                assertTrue(batchPointers.pointerSize > 1)
                events.add("end")
            }
        })
        val tracker = PointerTracker.getPointerTracker(0)
        val detector = KeyDetector(0f, 0f)
        var start = 5_000L
        fun stroke(board: Keyboard, initial: Char, dx: Int, dy: Int) {
            detector.setKeyboard(board, 0f, 0f)
            PointerTracker.setKeyDetector(detector)
            val key = checkNotNull(board.getKey(initial.code))
            for (step in 0..10) {
                val action = when (step) {
                    0 -> MotionEvent.ACTION_DOWN
                    10 -> MotionEvent.ACTION_UP
                    else -> MotionEvent.ACTION_MOVE
                }
                val event = MotionEvent.obtain(start, start + step * 20, action,
                    key.x + key.width / 2f + step * dx / 10f, key.y + key.height / 2f + step * dy / 10f, 0)
                tracker.processMotionEvent(event, detector)
                event.recycle()
            }
            start += 2_000
        }
        PointerTracker.setMainDictionaryAvailability(true)
        PointerTracker.setGestureHandlingEnabledByUser(true)
        try {
            stroke(glide, 'q', 400, 0)
            stroke(flick, 'h', 60, 24)
            stroke(glide, 'q', 400, 0)
            assertEquals(listOf("start", "end", "p", "start", "end"), events)
        } finally {
            PointerTracker.setGestureHandlingEnabledByUser(false)
            PointerTracker.setMainDictionaryAvailability(false)
        }
    }

    private fun twoHandsSubtype(): InputMethodSubtype {
        val layouts = LayoutType.getLayoutMap(null).apply {
            put(LayoutType.MAIN, LayoutUtils.TWO_HANDS)
            put(LayoutType.FUNCTIONAL, "thumbkey_twohands_functional")
            put(LayoutType.NUMBER, "thumbkey_twohands_number")
            put(LayoutType.PHONE, "thumbkey_twohands_phone")
            put(LayoutType.NUMPAD, "thumbkey_twohands_numpad")
            put(LayoutType.NUMPAD_LANDSCAPE, "thumbkey_twohands_numpad_landscape")
        }
        return SubtypeUtilsAdditional.createAdditionalSubtype(
            Locale.ENGLISH, "${Constants.Subtype.ExtraValue.KEYBOARD_LAYOUT_SET}=${layouts.toExtraValue()}", true, true
        )
    }

    @Test fun flickGridKeepsItsLettersWhenSwitchingFromAGlideKeyboard() {
        val latin = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val grid = twoHandsSubtype()
        for (subtype in listOf(latin, grid, latin)) {
            val board = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET).first
            assertEquals(subtype == grid, board.mId.isFlick)
            assertEquals(subtype == latin, board.mId.supportsGlide)
            assertEquals(subtype == grid, board.sortedKeys.any { it.layoutFlicks != null })
        }
        val fullSwipe = buildKeyboard(EditorInfo(), grid, KeyboardId.ELEMENT_ALPHABET, fullSwipe = true).first
        assertFalse(fullSwipe.mId.isFlick)
        assertFalse(fullSwipe.mId.supportsGlide)
    }

    @Test fun twoHandsCenterShiftSwipesAndSplitCopies() {
        val subtype = twoHandsSubtype()
        for (split in listOf(false, true)) {
            val (keyboard, rows) = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET, split)
            assertEquals(4, rows.size)
            val letters = keyboard.sortedKeys.filter { it.layoutFlicks != null && it.code in 'a'.code..'z'.code }
            assertEquals(18, letters.size)
            for (key in letters) {
                assertEquals(null, key.popupKeys, key.label.orEmpty())
                assertFalse(key.isLongPressEnabled, key.label.orEmpty())
            }
            val centerKeys = keyboard.sortedKeys.filter { it.code == KeyCode.SHIFT }
            assertEquals(if (split) 2 else 1, centerKeys.size)
            if (split) {
                val middle = keyboard.mOccupiedWidth / 2
                assertTrue(centerKeys.any { it.x + it.width <= middle })
                assertTrue(centerKeys.any { it.x >= middle })
            }
            val pad = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_NUMPAD, split).first
            val padShifts = pad.sortedKeys.filter { it.isShift() }
            assertEquals(centerKeys.size, padShifts.size)
            for ((key, padShift) in centerKeys.zip(padShifts)) {
                assertEquals(key.backgroundType, padShift.backgroundType)
                assertEquals(key.iconName, padShift.iconName)
                val directions = checkNotNull(key.layoutFlicks)
                val padDirections = checkNotNull(padShift.layoutFlicks)
                directions.forEachIndexed { slot, action ->
                    if (action?.icon != null) assertEquals(action, padDirections[slot], FlickDirection.entries[slot].name)
                }
                for (blank in listOf(FlickDirection.E, FlickDirection.W)) {
                    assertEquals(blank, directions.resolve(blank))
                    assertEquals(KeyCode.NOT_SPECIFIED, directions[blank.ordinal]?.code)
                    assertEquals(null, directions[blank.ordinal]?.label)
                    assertEquals(null, directions[blank.ordinal]?.icon)
                }
                assertEquals(KeyCode.CLIPBOARD_COPY, directions[FlickDirection.N.ordinal]?.code)
                assertEquals(KeyCode.UNDO, directions[FlickDirection.SW.ordinal]?.code)
                assertEquals(KeyCode.REDO, directions[FlickDirection.SE.ordinal]?.code)
                assertEquals(KeyCode.CLIPBOARD_PASTE, directions[FlickDirection.S.ordinal]?.code)
                assertEquals(listOf(KeyCode.CAPS_LOCK), key.popupKeys?.map { it.mCode })
            }
            val numpad = keyboard.sortedKeys.filter { it.code == KeyCode.NUMPAD }
            assertEquals(if (split) 2 else 1, numpad.size)
            assertTrue(numpad.all { it.popupKeys?.singleOrNull()?.mCode == KeyCode.EMOJI })
            for (key in centerKeys + numpad) {
                for (flick in key.layoutFlicks.orEmpty().filterNotNull()) {
                    if (flick.code == KeyCode.NOT_SPECIFIED) continue
                    assertTrue(keyboard.mIconsSet.getIconDrawable(flick.icon) != null, "$flick")
                }
            }
        }
    }

    @Test fun twoHandsCompactModesKeepOneCopyAndAllNumberFlicks() {
        val subtype = twoHandsSubtype()
        val regular = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET).first
        for (floating in listOf(false, true)) {
            val keyboard = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_ALPHABET,
                split = true, oneHanded = !floating, floating = floating).first
            assertTrue(keyboard.mId.isCompactLayout)
            assertFalse(keyboard.mId == regular.mId)
            val letters = keyboard.sortedKeys.filter { it.layoutFlicks != null && it.code in 'a'.code..'z'.code }
            assertEquals(9, letters.size)
            val digits = letters.flatMap { key ->
                FlickDirection.entries.mapNotNull { key.layoutFlicks?.get(it.ordinal)?.code?.toChar() }
            }.filter { it in '0'..'9' }
            assertEquals(('0'..'9').toSet(), digits.toSet())
            for (code in listOf(KeyCode.SHIFT, KeyCode.NUMPAD, Constants.CODE_SPACE)) {
                assertEquals(1, keyboard.sortedKeys.count { it.code == code }, "$code")
            }
        }
    }

    @Test fun twoHandsCompactRowsPreserveEveryFlickAndLeaveCachedRowsIntact() {
        val subtype = twoHandsSubtype()
        for (element in listOf(KeyboardId.ELEMENT_ALPHABET, KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED,
                KeyboardId.ELEMENT_NUMBER, KeyboardId.ELEMENT_NUMPAD, KeyboardId.ELEMENT_PHONE)) {
            fun board(compact: Boolean) = buildKeyboard(EditorInfo(), subtype, element, floating = compact).first
            val full = board(false).sortedKeys
            val compact = board(true).sortedKeys
            for (source in full.filter { it.layoutFlicks != null }) {
                val target = compact.single { it.code == source.code }
                for (direction in FlickDirection.entries) {
                    val action = source.layoutFlicks?.get(direction.ordinal) ?: continue
                    assertEquals(action, target.layoutFlicks?.get(direction.ordinal), "${source.label} $direction")
                }
            }
            assertEquals(full.map { it.code }, board(false).sortedKeys.map { it.code })
        }
    }

    @Test fun twoHandsMissingLayoutKeepsFallbackKeyWidths() {
        val missing = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(
            Locale.ENGLISH, "thumbkey_twohands_missing", true
        )
        val keyboard = buildKeyboard(EditorInfo(), missing, KeyboardId.ELEMENT_ALPHABET, floating = true).first
        for (letter in 'a'..'z') assertTrue(keyboard.getKey(letter.code)!!.width > 0)
    }

    private fun assertNumpadShift(keyboard: Keyboard, copies: Int) {
        val shifts = keyboard.sortedKeys.filter { it.isShift() }
        assertEquals(copies, shifts.size)
        for (shift in shifts) {
            assertTrue(shift.hasFunctionalBackground())
            assertEquals(6, shift.layoutFlicks.orEmpty().count { it?.icon != null })
        }
    }

    @Test fun twoHandsNumberLayoutsHaveMirroredDigitsAndSplitOnlyAtMarkedKeys() {
        val subtype = twoHandsSubtype()
        for (element in listOf(KeyboardId.ELEMENT_NUMBER, KeyboardId.ELEMENT_NUMPAD, KeyboardId.ELEMENT_PHONE)) {
            val full = buildKeyboard(EditorInfo(), subtype, element, split = true).first
            val compact = buildKeyboard(EditorInfo(), subtype, element, split = true, oneHanded = true).first
            for (digit in '0'..'9') {
                assertEquals(2, full.sortedKeys.count { it.code == digit.code })
                assertEquals(1, compact.sortedKeys.count { it.code == digit.code })
            }
            val split = element != KeyboardId.ELEMENT_NUMBER
            assertEquals(if (split) 2 else 1, full.sortedKeys.count { it.code == KeyCode.DELETE })
            assertEquals(1, compact.sortedKeys.count { it.code == KeyCode.DELETE })
            assertTrue(compact.sortedKeys.none { it.isSpacer })
            if (element == KeyboardId.ELEMENT_NUMPAD) {
                assertNumpadShift(full, copies = 2)
                assertNumpadShift(compact, copies = 1)
            }
        }
    }

    @Test @Config(qualifiers = "land")
    fun twoHandsLandscapeNumpadRetainsTheShiftKeyAndAllDigits() {
        val subtype = twoHandsSubtype()
        val compact = buildKeyboard(EditorInfo(), subtype, KeyboardId.ELEMENT_NUMPAD, floating = true).first
        assertNumpadShift(compact, copies = 1)
        for (digit in '0'..'9') assertEquals(1, compact.sortedKeys.count { it.code == digit.code })
    }

    @Test fun twoHandsAutocorrectDefaultRespectsExplicitChoice() {
        val prefs = latinIME.prefs()
        fun select(layout: String) {
            val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, layout, true)
            helium314.keyboard.latin.utils.SubtypeSettings.setSelectedSubtype(prefs, subtype)
        }
        prefs.edit { remove(Settings.PREF_AUTO_CORRECTION) }
        select("qwerty")
        assertFalse(Settings.readAutoCorrection(prefs))
        select("thumbkey_twohands_english")
        assertTrue(Settings.readAutoCorrection(prefs))
        prefs.edit { putBoolean(Settings.PREF_AUTO_CORRECTION, false) }
        assertFalse(Settings.readAutoCorrection(prefs))
        select("qwerty")
        prefs.edit { putBoolean(Settings.PREF_AUTO_CORRECTION, true) }
        assertTrue(Settings.readAutoCorrection(prefs))
    }

    private fun buildKeyboard(
        editorInfo: EditorInfo, subtype: InputMethodSubtype, elementId: Int,
        split: Boolean = false, flickTyping: Boolean = false, fullSwipe: Boolean = false,
        oneHanded: Boolean = false, floating: Boolean = false,
    ): Pair<Keyboard, List<List<KeyParams>>> {
        val layoutParams = KeyboardLayoutSet.Params()
        layoutParams.mIsSplitLayoutEnabled = split
        layoutParams.mFlickTyping = flickTyping
        layoutParams.mFullKeyboardSwipe = fullSwipe
        layoutParams.mOneHandedModeEnabled = oneHanded
        layoutParams.mFloatingModeEnabled = floating
        layoutParams.mEditorInfo = editorInfo
        layoutParams.mMode = KeyboardLayoutSet.Builder.getKeyboardMode(editorInfo)
        layoutParams.mSubtype = RichInputMethodSubtype.get(subtype)
        layoutParams.mKeyboardWidth = 500
        layoutParams.mKeyboardHeight = 300

        val keysInRowsField = KeyboardBuilder::class.java.getDeclaredField("keysInRows").apply { isAccessible = true }

        val id = KeyboardId(elementId, layoutParams)
        val builder = KeyboardBuilder(latinIME, KeyboardParams(UniqueKeysCache.NO_CACHE))
        builder.load(id)
        @Suppress("UNCHECKED_CAST")
        return builder.build() to keysInRowsField.get(builder) as ArrayList<ArrayList<KeyParams>>
    }

    @Test fun `arabic layout period key has diacritics hint only in text mode`() {
        val editorInfo = EditorInfo()
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale("ar"), "arabic", true)
        val (kb, _) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_ALPHABET)
        val periodKey = kb.sortedKeys.first { it.label == "." || it.code == Constants.CODE_PERIOD }
        assertEquals("◌ً", periodKey.hintLabel)

        // URL mode should not have a hint
        val editorInfoUrl = EditorInfo().apply { inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_URI }
        val (kbUrl, _) = buildKeyboard(editorInfoUrl, subtype, KeyboardId.ELEMENT_ALPHABET)
        val periodKeyUrl = kbUrl.sortedKeys.first { it.label == "." || it.code == Constants.CODE_PERIOD }
        assertEquals(null, periodKeyUrl.hintLabel)

        // Symbols layout should not have a hint
        val (kbSymbols, _) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_SYMBOLS)
        val periodKeySymbols = kbSymbols.sortedKeys.firstOrNull { it.label == "." || it.code == Constants.CODE_PERIOD }
        assertEquals(null, periodKeySymbols?.hintLabel)

        // Numpad layout should not have a hint
        val (kbNumpad, _) = buildKeyboard(editorInfo, subtype, KeyboardId.ELEMENT_NUMPAD)
        val periodKeyNumpad = kbNumpad.sortedKeys.firstOrNull { it.label == "." || it.code == Constants.CODE_PERIOD }
        assertEquals(null, periodKeyNumpad?.hintLabel)

        // English layout period key should not have a hint
        val subtypeEn = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.ENGLISH, "qwerty", true)
        val (kbEn, _) = buildKeyboard(editorInfo, subtypeEn, KeyboardId.ELEMENT_ALPHABET)
        val periodKeyEn = kbEn.sortedKeys.first { it.label == "." || it.code == Constants.CODE_PERIOD }
        assertEquals(null, periodKeyEn.hintLabel)
    }
}

@Implements(ProximityInfo::class)
class ShadowProximityInfo {
    @Implementation
    fun createNativeProximityInfo(tpc: TouchPositionCorrection): Long = 0
}
