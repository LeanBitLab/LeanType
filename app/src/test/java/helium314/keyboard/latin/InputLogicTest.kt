// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Message
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.inputmethod.*
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import org.junit.Ignore
import helium314.keyboard.latin.style.UnicodeStyleEngine
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardActionListenerImpl
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.ShadowProximityInfo
import helium314.keyboard.compat.AppQuirk
import helium314.keyboard.compat.AppQuirksManager
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.KeyboardState
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ShadowFacilitator2.Companion.addedWords
import helium314.keyboard.latin.ShadowFacilitator2.Companion.lastAddedWord
import helium314.keyboard.latin.ShadowFacilitator2.Companion.lastNgramContext
import helium314.keyboard.latin.ShadowFacilitator2.Companion.ngramContexts
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.inputlogic.SpaceState
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.getEnabledClipboardToolbarKeys
import helium314.keyboard.latin.utils.setToolbarButtonActivatedState
import helium314.keyboard.latin.utils.upgradeToolbarPrefs
import helium314.keyboard.latin.utils.getTimestampFormatter
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.latin.voice.VoiceInputManager
import helium314.keyboard.latin.voice.VoicePluginManager
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowLog
import java.util.*
import kotlin.math.min
import kotlin.streams.asSequence
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowLocaleManagerCompat::class,
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowKeyboardSwitcher::class,
    ShadowHandler::class,
    ShadowFacilitator2::class,
])
class InputLogicTest {
    private lateinit var latinIME: LatinIME
    private val settingsValues get() = Settings.getValues()
    private val inputLogic get() = latinIME.mInputLogic
    private val connection: RichInputConnection get() = inputLogic.connection
    private val composerReader = InputLogic::class.java.getDeclaredField("mWordComposer").apply { isAccessible = true }
    private val composer get() = composerReader.get(inputLogic) as WordComposer
    private val spaceStateReader = InputLogic::class.java.getDeclaredField("mSpaceState").apply { isAccessible = true }
    private val spaceState get() = spaceStateReader.get(inputLogic) as Int
    private val beforeComposingReader = RichInputConnection::class.java.getDeclaredField("mCommittedTextBeforeComposingText").apply { isAccessible = true }
    private val connectionTextBeforeComposingText get() = (beforeComposingReader.get(connection) as CharSequence).toString()
    private val composingReader = RichInputConnection::class.java.getDeclaredField("mComposingText").apply { isAccessible = true }
    private val connectionComposingText get() = (composingReader.get(connection) as CharSequence).toString()

    @BeforeTest
    fun setUp() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            "${BuildConfig.APPLICATION_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        )
        latinIME = Robolectric.setupService(LatinIME::class.java)
        // start logging only after latinIME is created, avoids showing the stack traces if library is not found
        ShadowLog.setupLogging()
        ShadowLog.stream = System.out
    }

    @Test fun `typing over a selection keeps the text before it`() {
        reset()
        setText("Hi. Bob")
        setCursorPosition(4, 7)
        connection.commitText("x", 1)
        assertEquals("Hi. x", text)
        checkConnectionConsistency()
    }

    @Test fun `the log has no text when the field is out of sync`() {
        reset()
        text = "a".repeat(1100) // longer than the cache, or the field is not asked
        selectionStart = text.length
        selectionEnd = text.length
        val editor = EditorInfo().apply { inputType = currentInputType }
        latinIME.mHandler.onStartInput(editor, false)
        latinIME.mHandler.onStartInputView(editor, false)
        handleMessages()
        text = "secret".repeat(200)
        Log.clear()
        connection.getTextBeforeCursor(2048, 0)
        val log = Log.getLog().map { it.toString() }
        assertTrue(log.any { "out of sync" in it })
        assertTrue(log.none { "secret" in it })
    }

    @Test fun inputCode() {
        reset()
        input('c')
        assertEquals("c", textBeforeCursor)
        assertEquals("c", getText())
        assertEquals("", textAfterCursor)
        assertEquals("c", composingText)
        latinIME.mHandler.onFinishInput()
        assertEquals("", composingText)
    }

    @Test @Config(sdk = [32, 35])
    fun capsActionsToggleOnlyExistingPreferencesAndRefreshAutoShift() {
        reset()
        val state = Mockito.mock(KeyboardState::class.java)
        val stateField = KeyboardSwitcher::class.java.getDeclaredField("mState").apply { isAccessible = true }
        val originalState = stateField.get(latinIME.keyboardSwitcher)
        stateField.set(latinIME.keyboardSwitcher, state)
        editorInfoOverride = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        try {
            for ((code, pref, initial) in listOf(
                Triple(-10079, Settings.PREF_AUTO_CAP, true),
                Triple(-10080, Settings.PREF_FORCE_AUTO_CAPS, false)
            )) {
                val before = latinIME.prefs().all.toMap()
                repeat(2) { pass ->
                    Mockito.clearInvocations(state)
                    latinIME.keyboardActionListener.onCodeInput(code, 0, 0, false)
                    val enabled = if (pass == 0) !initial else initial
                    assertEquals(before + (pref to enabled), latinIME.prefs().all)
                    assertEquals(if (pref == Settings.PREF_AUTO_CAP) enabled else true, settingsValues.mAutoCap)
                    assertEquals(if (pref == Settings.PREF_FORCE_AUTO_CAPS) enabled else false, settingsValues.mForceAutoCaps)
                    val caps = if (settingsValues.mAutoCap) TextUtils.CAP_MODE_SENTENCES else 0
                    assertEquals(caps, inputLogic.getCurrentAutoCapsState(settingsValues))
                    Mockito.verify(state).onUpdateShiftState(caps, null)
                    assertEquals("", text)
                }
            }
        } finally {
            editorInfoOverride = null
            stateField.set(latinIME.keyboardSwitcher, originalState)
        }
    }

    @Test @Config(sdk = [32, 35], shadows = [ShadowProximityInfo::class])
    fun capsActionsPreserveManualShiftAndCapsLock() {
        reset()
        val switcher = latinIME.keyboardSwitcher
        val stateField = KeyboardSwitcher::class.java.getDeclaredField("mState").apply { isAccessible = true }
        val viewField = KeyboardSwitcher::class.java.getDeclaredField("mKeyboardView").apply { isAccessible = true }
        val originalState = stateField.get(switcher)
        val originalView = viewField.get(switcher)
        val state = Mockito.mock(KeyboardState::class.java)
        val view = Mockito.mock(MainKeyboardView::class.java)
        stateField.set(switcher, state)
        viewField.set(switcher, view)
        try {
            for (element in listOf(
                KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED,
                KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCKED,
                KeyboardId.ELEMENT_ALPHABET_SHIFT_LOCK_SHIFTED
            )) {
                val keyboard = Keyboard(KeyboardParams().apply {
                    mId = KeyboardLayoutSet.getFakeKeyboardId(element)
                    GRID_WIDTH = 1
                    GRID_HEIGHT = 1
                })
                Mockito.`when`(view.keyboard).thenReturn(keyboard)
                for (code in listOf(-10079, -10080)) {
                    val before = latinIME.prefs().all.toMap()
                    latinIME.keyboardActionListener.onCodeInput(code, 0, 0, false)
                    assertTrue(before != latinIME.prefs().all)
                    assertEquals(keyboard, switcher.keyboard)
                }
            }
            Mockito.verifyNoInteractions(state)
        } finally {
            stateField.set(switcher, originalState)
            viewField.set(switcher, originalView)
        }
    }

    @Test @Config(sdk = [32, 35])
    fun capsActionsKeepCompositionSelectionAndPendingCorrectionUntouched() {
        reset()
        setText("keep ")
        typeNoAssert("raw")
        val correction = SuggestedWordInfo("RAW", "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        composer.setAutoCorrection(correction)
        val before = Triple(text, cursor, composingText)
        val wordsBefore = addedWords.toList()
        for (code in listOf(-10079, -10080)) {
            latinIME.keyboardActionListener.onCodeInput(code, 0, 0, false)
            assertEquals(before, Triple(text, cursor, composingText))
            assertEquals(correction, composer.getAutoCorrectionOrNull())
            assertEquals(wordsBefore, addedWords)
            checkConnectionConsistency()
        }
        setText("keep selected text")
        setCursorPosition(5, 13)
        for (code in listOf(-10079, -10080)) {
            latinIME.keyboardActionListener.onCodeInput(code, 0, 0, false)
            assertEquals("keep selected text", text)
            assertEquals(5 to 13, selectionStart to selectionEnd)
            assertEquals("selected", selectedText)
            checkConnectionConsistency()
        }
    }

    @Test @Config(sdk = [32, 35])
    fun capsActionsStoreChoicesWithoutChangingAppAutocorrectOverrides() {
        reset()
        val packageName = "test.caps.controls"
        val editorInfo = EditorInfo().apply {
            inputType = currentInputType
            this.packageName = packageName
        }
        editorInfoOverride = editorInfo
        AppQuirksManager.saveQuirk(AppQuirk(packageName, autoCorrectionMode = AppQuirksManager.AUTOCORRECT_FORCE_ENABLE))
        try {
            latinIME.onStartInputInternal(editorInfo, false)
            latinIME.onStartInputViewInternal(editorInfo, false)
            assertTrue(settingsValues.mAutoCorrectEnabled)
            val before = latinIME.prefs().all.toMap()
            latinIME.keyboardActionListener.onCodeInput(-10079, 0, 0, false)
            latinIME.keyboardActionListener.onCodeInput(-10080, 0, 0, false)
            assertEquals(before + mapOf(Settings.PREF_AUTO_CAP to false, Settings.PREF_FORCE_AUTO_CAPS to true), latinIME.prefs().all)
            assertFalse(settingsValues.mAutoCap)
            assertTrue(settingsValues.mForceAutoCaps)
            assertTrue(settingsValues.mAutoCorrectEnabled)
            assertEquals(0, inputLogic.getCurrentAutoCapsState(settingsValues))
        } finally {
            AppQuirksManager.removeQuirk(packageName)
            editorInfoOverride = null
        }
    }

    @Test fun singleLineFieldsWithoutCapsFlagGetNoCapitals() {
        reset()
        fun caps(inputType: Int): Int {
            editorInfoOverride = EditorInfo().apply { this.inputType = inputType }
            return inputLogic.getCurrentAutoCapsState(settingsValues)
        }
        val text = InputType.TYPE_CLASS_TEXT
        try {
            assertEquals(0, caps(text)) // #1375, a search or user name field
            assertEquals(TextUtils.CAP_MODE_SENTENCES, caps(text or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
            assertEquals(TextUtils.CAP_MODE_WORDS, caps(text or InputType.TYPE_TEXT_FLAG_CAP_WORDS))
            assertEquals(TextUtils.CAP_MODE_SENTENCES, caps(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE)) // #448
            val webBox = text or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            assertEquals(0, caps(webBox)) // #1375, the search box of Google
            assertEquals(TextUtils.CAP_MODE_SENTENCES, caps(webBox or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
            latinIME.prefs().edit { putBoolean(Settings.PREF_FORCE_AUTO_CAPS, true) }
            assertEquals(TextUtils.CAP_MODE_SENTENCES, caps(text))
        } finally {
            editorInfoOverride = null
        }
    }

    @Test @Config(sdk = [32, 35])
    fun capsToolbarAndPinnedControlsShareEffectiveStateAndDispatch() {
        reset()
        val auto = ToolbarKey.valueOf("AUTO_CAP")
        val force = ToolbarKey.valueOf("FORCE_AUTO_CAPS")
        val strip = SuggestionStripView(latinIME, null)
        val keyboardView = MainKeyboardView(latinIME, null).apply { id = R.id.keyboard_view }
        strip.setListener(latinIME, keyboardView)
        val imeStripField = LatinIME::class.java.getDeclaredField("suggestionStripView").apply { isAccessible = true }
        val switcherStripField = KeyboardSwitcher::class.java.getDeclaredField("mSuggestionStripView").apply { isAccessible = true }
        val originalImeStrip = imeStripField.get(latinIME)
        val originalSwitcherStrip = switcherStripField.get(latinIME.keyboardSwitcher)
        imeStripField.set(latinIME, strip)
        switcherStripField.set(latinIME.keyboardSwitcher, strip)
        try {
            val toolbar = strip.findViewById<android.view.ViewGroup>(R.id.toolbar)
            val pinned = strip.findViewById<android.view.ViewGroup>(R.id.pinned_keys)
            toolbar.removeAllViews()
            pinned.removeAllViews()
            val mainAuto = createToolbarKey(latinIME, auto)
            val pinnedAuto = createToolbarKey(latinIME, auto)
            val mainForce = createToolbarKey(latinIME, force)
            val pinnedForce = createToolbarKey(latinIME, force)
            listOf(mainAuto, mainForce).forEach { toolbar.addView(it); it.setOnClickListener(strip) }
            listOf(pinnedAuto, pinnedForce).forEach { pinned.addView(it); it.setOnClickListener(strip) }
            assertEquals("Auto-capitalization", mainAuto.contentDescription)
            assertEquals("Force auto-capitalization", mainForce.contentDescription)
            assertTrue(mainAuto.isActivated)
            assertFalse(mainForce.isActivated)
            assertEquals("On", ViewCompat.getStateDescription(mainAuto))
            assertEquals("Off", ViewCompat.getStateDescription(mainForce))
            mainForce.performClick()
            assertTrue(mainForce.isActivated)
            assertTrue(pinnedForce.isActivated)
            pinnedAuto.performClick()
            assertFalse(mainAuto.isActivated)
            assertFalse(pinnedAuto.isActivated)
            assertFalse(mainForce.isActivated)
            assertFalse(pinnedForce.isActivated)
            assertTrue(latinIME.prefs().getBoolean(Settings.PREF_FORCE_AUTO_CAPS, false))
            assertEquals("Saved on; requires Auto-capitalization", ViewCompat.getStateDescription(mainForce))
            assertEquals(ViewCompat.getStateDescription(mainForce), ViewCompat.getStateDescription(pinnedForce))
            mainAuto.performClick()
            assertTrue(mainAuto.isActivated)
            assertTrue(pinnedAuto.isActivated)
            assertTrue(mainForce.isActivated)
            assertTrue(pinnedForce.isActivated)
            assertEquals("On", ViewCompat.getStateDescription(pinnedForce))
        } finally {
            imeStripField.set(latinIME, originalImeStrip)
            switcherStripField.set(latinIME.keyboardSwitcher, originalSwitcherStrip)
        }
    }

    private fun withAutoShownToolbar(autoHide: Boolean, block: (SuggestionStripView) -> Unit) {
        reset()
        latinIME.prefs().edit {
            putBoolean(Settings.PREF_AUTO_SHOW_TOOLBAR, true)
            putBoolean(Settings.PREF_AUTO_HIDE_TOOLBAR, autoHide)
        }
        latinIME.settings.loadSettings(latinIME, Locale.US, settingsValues.mInputAttributes, ScriptUtils.SCRIPT_LATIN)
        val strip = SuggestionStripView(latinIME, null)
        strip.setListener(latinIME, MainKeyboardView(latinIME, null).apply { id = R.id.keyboard_view })
        val stripField = LatinIME::class.java.getDeclaredField("suggestionStripView").apply { isAccessible = true }
        val originalStrip = stripField.get(latinIME)
        stripField.set(latinIME, strip)
        try {
            assertTrue(strip.isToolbarShowing) // open when the keyboard appears
            block(strip)
        } finally {
            stripField.set(latinIME, originalStrip)
            latinIME.prefs().edit {
                remove(Settings.PREF_AUTO_SHOW_TOOLBAR)
                remove(Settings.PREF_AUTO_HIDE_TOOLBAR)
            }
            latinIME.settings.loadSettings(latinIME, Locale.US, settingsValues.mInputAttributes, ScriptUtils.SCRIPT_LATIN)
        }
    }

    private fun predictions(): SuggestedWords {
        val info = SuggestedWordInfo("next", "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        return SuggestedWords(arrayListOf(info), null, null, false, false, false, SuggestedWords.INPUT_STYLE_PREDICTION, 0)
    }

    @Test fun `auto show on open does not reopen the toolbar over predictions`() = withAutoShownToolbar(true) { strip ->
        strip.foldToolbar() // what auto-hide does while a word is typed
        strip.setSuggestions(predictions(), false)
        assertFalse(strip.isToolbarShowing)
    }

    @Test fun `neutral strip does not reopen a folded toolbar`() = withAutoShownToolbar(true) { strip ->
        strip.foldToolbar()
        latinIME.setNeutralSuggestionStrip()
        handleMessages()
        assertFalse(strip.isToolbarShowing)
    }

    @Test fun `auto shown toolbar stays open without auto-hide`() = withAutoShownToolbar(false) { strip ->
        strip.setSuggestions(predictions(), false)
        assertTrue(strip.isToolbarShowing)
        latinIME.setNeutralSuggestionStrip()
        handleMessages()
        assertTrue(strip.isToolbarShowing)
    }

    @Test @Config(sdk = [32, 35])
    fun capsControlsHaveIconsInEveryStyleAndRespectUncasedLocales() {
        reset()
        val keys = listOf(ToolbarKey.valueOf("AUTO_CAP"), ToolbarKey.valueOf("FORCE_AUTO_CAPS"))
        for (style in listOf(KeyboardTheme.STYLE_HOLO, KeyboardTheme.STYLE_MATERIAL, KeyboardTheme.STYLE_ROUNDED)) {
            latinIME.prefs().edit { putString(Settings.PREF_ICON_STYLE, style) }
            KeyboardIconsSet.instance.loadIcons(latinIME)
            keys.forEach { assertNotNull(createToolbarKey(latinIME, it).drawable) }
        }
        latinIME.prefs().edit { putBoolean(Settings.PREF_FORCE_AUTO_CAPS, true) }
        latinIME.settings.loadSettings(latinIME, Locale.KOREAN, settingsValues.mInputAttributes, ScriptUtils.SCRIPT_LATIN)
        assertFalse(settingsValues.mAutoCap)
        keys.forEach {
            val button = createToolbarKey(latinIME, it)
            assertFalse(button.isActivated)
            assertEquals("Saved on; this language has no uppercase letters", ViewCompat.getStateDescription(button))
        }
        assertTrue(latinIME.prefs().getBoolean(Settings.PREF_AUTO_CAP, true))
        assertTrue(latinIME.prefs().getBoolean(Settings.PREF_FORCE_AUTO_CAPS, false))
    }

    @Test @Config(sdk = [32, 35])
    fun capsControlsUpgradeWithoutChangingToolbarOrderOrEnablingNewItems() {
        reset()
        val keys = listOf(ToolbarKey.valueOf("AUTO_CAP"), ToolbarKey.valueOf("FORCE_AUTO_CAPS"))
        assertTrue(keys.none { it in getEnabledToolbarKeys(latinIME.prefs()) || it in getPinnedToolbarKeys(latinIME.prefs()) })
        val enabled = listOf(ToolbarKey.PASTE, ToolbarKey.AUTOCORRECT)
        val oldKeys = enabled + ToolbarKey.entries.filter { it !in keys && it !in enabled }
        val original = oldKeys.joinToString(Separators.ENTRY) { it.name + Separators.KV + (it in enabled) }
        val prefs = listOf(Settings.PREF_TOOLBAR_KEYS, Settings.PREF_PINNED_TOOLBAR_KEYS, Settings.PREF_CLIPBOARD_TOOLBAR_KEYS)
        latinIME.prefs().edit { prefs.forEach { putString(it, original) } }
        upgradeToolbarPrefs(latinIME.prefs())
        assertEquals(enabled, getEnabledToolbarKeys(latinIME.prefs()))
        assertEquals(enabled, getPinnedToolbarKeys(latinIME.prefs()))
        assertEquals(enabled, getEnabledClipboardToolbarKeys(latinIME.prefs()))
        for (pref in prefs) {
            val updated = latinIME.prefs().getString(pref, "")!!
            assertTrue(updated.startsWith(original))
            keys.forEach { assertTrue(updated.contains(it.name + Separators.KV + false)) }
        }
    }

    @Test @Config(sdk = [32, 35])
    fun capsControlHighlightUsesEffectiveEnabledColors() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_FORCE_AUTO_CAPS, true) }
        val values = settingsValues
        val colorsField = values.javaClass.getDeclaredField("mColors").apply { isAccessible = true }
        val originalColors = colorsField.get(values)
        val colors = Mockito.mock(helium314.keyboard.latin.common.Colors::class.java)
        val buttons = listOf("AUTO_CAP", "FORCE_AUTO_CAPS").map { createToolbarKey(latinIME, ToolbarKey.valueOf(it)) }
        colorsField.set(values, colors)
        try {
            for (button in buttons) {
                setToolbarButtonActivatedState(button)
                Mockito.verify(colors).setColor(button.background, helium314.keyboard.latin.common.ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND)
                Mockito.clearInvocations(colors)
            }
        } finally {
            colorsField.set(values, originalColors)
        }
    }

    @Test fun `english space-separated typing keeps composing word`() {
        reset()
        chainInput("hello")
        assertEquals("hello", composingText)
        input(' ')
        assertEquals("hello ", text)
        assertEquals("", composingText)
    }

    @Test fun `shift at end of word rotates capitalization when enabled`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, true) }
        chainInput("hello")
        shiftTap()
        assertEquals("Hello", text)
        assertEquals("Hello", composingText)
        shiftTap()
        assertEquals("HELLO", text)
        assertEquals("HELLO", composingText)
        shiftTap()
        assertEquals("hello", text)
        assertEquals("hello", composingText)
        input(' ')
        assertEquals("hello ", text)
    }

    @Test fun `shift leaves a typed password alone`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        chainInput("abc")
        shiftTap()
        assertEquals("abc", text)
    }

    @Test fun `shift on a typed word keeps it a typed word`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, true) }
        chainInput("radumfang")
        shiftTap()
        assertEquals("Radumfang", composingText)
        // not treated like a word from existing text, which would change suggestions and auto-correction
        assertEquals(false, composer.isResumed())
        assertEquals("Radumfang", composer.getTypedWord())
    }

    @Test fun `caps lock from shift on a word ends with the word`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, true) }
        val capsLockFromRecapitalize = InputLogic::class.java.getDeclaredField("mCapsLockFromRecapitalize").apply { isAccessible = true }
        chainInput("hello")
        shiftTap()
        shiftTap()
        assertEquals("HELLO", composingText)
        assertEquals(true, capsLockFromRecapitalize.getBoolean(inputLogic))
        input('X') // still the same word: caps lock stays
        assertEquals(true, capsLockFromRecapitalize.getBoolean(inputLogic))
        input(' ') // word finished: caps lock is released
        assertEquals(false, capsLockFromRecapitalize.getBoolean(inputLogic))
    }

    @Test fun `one-time codes are detected for the clipboard history`() {
        assertEquals(true, ClipboardHistoryManager.isOneTimeCode("123456"))
        assertEquals(true, ClipboardHistoryManager.isOneTimeCode(" 4821 "))
        assertEquals(false, ClipboardHistoryManager.isOneTimeCode("123"))
        assertEquals(false, ClipboardHistoryManager.isOneTimeCode("0611 123456"))
        assertEquals(false, ClipboardHistoryManager.isOneTimeCode("abc123"))
    }

    @Test fun `shift at end of word does not change the word by default`() {
        reset()
        chainInput("hello")
        shiftTap()
        assertEquals("hello", text)
        assertEquals("hello", composingText)
    }

    @Test fun `typing a letter while holding shift does not rotate capitalization`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, true) }
        chainInput("lean")
        inputLogic.onShiftKeyPressed()
        input('T')
        functionalKeyPress(KeyCode.SHIFT)
        assertEquals("leanT", text)
        assertEquals("leanT", composingText)
    }

    @Test fun `shift on a word chosen from suggestions rotates capitalization`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_RECAPITALIZES_WORD, true) }
        chainInput("hel")
        pickSuggestion("hello")
        shiftTap()
        assertEquals("Hello", text)
        assertEquals("Hello", composingText)
        shiftTap()
        assertEquals("HELLO", text)
        assertEquals("HELLO", composingText)
        shiftTap()
        assertEquals("hello", text)
        assertEquals("hello", composingText)
    }

    @Test fun delete() {
        reset()
        setText("hello there ")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello there", text)
        assertEquals("there", composingText)
    }

    @Test fun testHelloHowAreYouBackspaceTwice() {
        reset()
        chainInput("hello how are you")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are yo", text)
        assertEquals("yo", composingText)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are y", text)
        assertEquals("y", composingText)
    }

    @Test fun testHelloHowAreYouSpaceBackspaceTwice() {
        reset()
        chainInput("hello how are you ")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are you", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are yo", text)
        assertEquals("yo", composingText)
    }

    @Test fun testHelloHowAreYouSuggestionsBackspaceTwice() {
        reset()
        chainInput("hello how are ")
        pickSuggestion("you")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are", text)
    }

    @Test fun testSetComposingRegionSkipsLeadingWhitespace() {
        reset()
        setText("hello how are you")
        // In "hello how are you", index 9 is ' ', index 10-12 is "are"
        connection.setComposingRegion(9, 13)
        // Leading space at index 9 should be skipped, composingText should be "are " without the preceding space
        assert(!connectionComposingText.startsWith(" "))
    }

    @Test fun testSetComposingRegionOutOfBoundsSafety() {
        reset()
        setText("hello how are you")
        // Start after end: returns false safely
        assert(!connection.setComposingRegion(13, 9))
        // Start is negative: returns false safely
        assert(!connection.setComposingRegion(-1, 5))
        // Cursor is before start: returns false safely without throwing exception
        setCursorPosition(5)
        assert(!connection.setComposingRegion(6, 10))
    }


    @Test fun deleteInsideWord() {
        reset()
        setText("hello you there")
        setCursorPosition(8) // after o in you
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello yu there", text)
        assertEquals("yu", composingText)
    }

    @Test fun insertLetterIntoWord() {
        reset()
        setText("hello")
        setCursorPosition(3) // after first l
        input('i')
        assertEquals("helilo", getWordAtCursor())
        assertEquals("helilo", getText())
        assertEquals(4, getCursorPosition())
        assertEquals(4, cursor)
        assertEquals("", composingText)
    }

    @Test fun insertLetterIntoWordWithWeirdEditor() {
        reset()
        currentInputType = 180225 // should not change much, but just to be sure
        setText("hello")
        setCursorPosition(3, weirdTextField = true) // after first l
        input('i')
        assertEquals("helilo", getWordAtCursor())
        assertEquals("helilo", getText())
        assertEquals(4, getCursorPosition())
        assertEquals(4, cursor)
    }

    @Test fun insertLetterIntoOneOfSeveralWords() {
        reset()
        setText("hello my friend")
        setCursorPosition(7) // between m and y
        input('a')
        assertEquals("may", getWordAtCursor())
        assertEquals("hello may friend", getText())
        assertEquals(8, getCursorPosition())
        assertEquals(8, cursor)
    }

    @Test fun testPickSuggestionOnWordCursor_normal() {
        reset()
        setText("hello wrld there")
        setCursorPosition(8)
        pickSuggestion("world")
        assertEquals("hello world there", getText())
    }

    @Test fun testPickSuggestionOnWordCursor_webEditor() {
        reset()
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        setText("hello wrld there")
        setCursorPosition(8)
        pickSuggestion("world")
        assertEquals("hello world there", getText())
    }

    @Test fun testPickSuggestionOnWordCursor_browserPackage() {
        reset()
        val ei = EditorInfo().apply {
            packageName = "com.android.chrome"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        editorInfoOverride = ei
        try {
            setText("hello wrld there")
            setCursorPosition(8)
            pickSuggestion("world")
            assertEquals("hello world there", getText())
        } finally {
            editorInfoOverride = null
        }
    }

    @Test fun testPickSuggestionOnWordCursor_atEndOfWord_webEditor() {
        reset()
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        setText("hello wrld there")
        setCursorPosition(10)
        pickSuggestion("world")
        assertEquals("hello world there", getText())
    }

    @Test fun testPickSuggestionOnWordCursor_atStartOfWord_webEditor() {
        reset()
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        setText("hello wrld there")
        setCursorPosition(6)
        pickSuggestion("world")
        assertEquals("hello world there", getText())
    }

    // a form can rewrite its field while a word is typed, which ends the composition: the cursor is where we expect it
    private fun typeWhilePageRewritesField(type: Int, rewrite: (String) -> String) {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECTION, false) }
        setInputType(type)
        chainInput("arj")
        latinIME.onUpdateSelection(2, 2, 3, 3, 0, 3)
        text = rewrite(text)
        composingStart = -1
        composingEnd = -1
        latinIME.onUpdateSelection(3, 3, 3, 3, -1, -1)
        handleMessages()
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource('u'.code))
        handleMessages()
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource('n'.code))
        handleMessages()
        assertEquals("arjun", text.lowercase())
    }

    @Test fun `a web page rewriting the field does not double the typed word`() {
        val web = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        typeWhilePageRewritesField(web) { it }
        typeWhilePageRewritesField(web) { it.uppercase() }
    }

    @Test fun `an app rewriting the field does not double the typed word`() {
        typeWhilePageRewritesField(InputType.TYPE_CLASS_TEXT) { it }
        typeWhilePageRewritesField(InputType.TYPE_CLASS_TEXT) { it.uppercase() }
    }

    @Test fun `a field asking for no learning is incognito although the previous field had the same input type`() {
        reset()
        // like a normal and a private browser tab: same app and input type, only the private one asks for no learning
        val normal = EditorInfo().apply { inputType = currentInputType; packageName = "test.incognito.cache" }
        val private = EditorInfo().apply {
            inputType = currentInputType; packageName = "test.incognito.cache"
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        try {
            val noLearning = EditorInfo().apply {
                inputType = currentInputType
                packageName = normal.packageName
                privateImeOptions = "${normal.packageName}.noLearning"
            }
            for (restarting in listOf(false, true)) {
                for (editorInfo in listOf(normal, private, normal, noLearning, normal)) {
                    editorInfoOverride = editorInfo
                    latinIME.onStartInputInternal(editorInfo, restarting)
                    latinIME.onStartInputViewInternal(editorInfo, restarting)
                    assertEquals(editorInfo !== normal, settingsValues.mIncognitoModeEnabled)
                }
            }
        } finally {
            editorInfoOverride = null
        }
    }

    @Test fun testPickSuggestionAfterSpaceAndBackspace_browserPackage() {
        reset()
        editorInfoOverride = EditorInfo().apply {
            packageName = "com.android.chrome"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        try {
            typeNoAssert("thr ")
            functionalKeyPress(KeyCode.DELETE)
            assertEquals("thr", text)
            pickSuggestion("the")
            assertEquals("the", text)
        } finally {
            editorInfoOverride = null
        }
    }

    @Test fun testPickSuggestionOnWordCursor_chromiumBrowser_startOfWord() {
        reset()
        val ei = EditorInfo().apply {
            packageName = "com.android.chrome"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        editorInfoOverride = ei
        try {
            setText("hello wrld there")
            setCursorPosition(6)
            pickSuggestion("world")
            assertEquals("hello world there", getText())
        } finally {
            editorInfoOverride = null
        }
    }

    @Test fun testPickSuggestionOnWordCursor_chromiumBrowser_endOfWord() {
        reset()
        val ei = EditorInfo().apply {
            packageName = "com.android.chrome"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        editorInfoOverride = ei
        try {
            setText("hello wrld there")
            setCursorPosition(10)
            pickSuggestion("world")
            assertEquals("hello world there", getText())
        } finally {
            editorInfoOverride = null
        }
    }

    @Test fun testBrowserDetectorAndQuirk_geckoVsChromium() {
        assertTrue(helium314.keyboard.compat.BrowserDetector.isChromiumBrowser("com.android.chrome"))
        assertTrue(helium314.keyboard.compat.BrowserDetector.isChromiumBrowser("com.brave.browser"))
        assertTrue(helium314.keyboard.compat.BrowserDetector.isChromiumBrowser("com.microsoft.emmx"))
        assertTrue(helium314.keyboard.compat.BrowserDetector.isGeckoBrowser("org.mozilla.firefox"))
        assertTrue(helium314.keyboard.compat.BrowserDetector.isGeckoBrowser("org.mozilla.fenix"))
        assertFalse(helium314.keyboard.compat.BrowserDetector.isChromiumBrowser("org.mozilla.firefox"))
        assertTrue(AppQuirksManager.shouldUseSelectionForWordReplacement("com.android.chrome"))
        assertFalse(AppQuirksManager.shouldUseSelectionForWordReplacement("org.mozilla.firefox"))
        assertFalse(AppQuirksManager.shouldUseSelectionForWordReplacement("com.some.normal.app"))
    }

    // todo: make it work, but it might not be that simple because adding is done in combiner
    //  https://github.com/Helium314/HeliBoard/issues/214
    @Ignore("Known issue: https://github.com/Helium314/HeliBoard/issues/214")
    @Test fun insertLetterIntoWordHangulFails() {
        if (BuildConfig.BUILD_TYPE == "runTests") return
        reset()
        currentScript = ScriptUtils.SCRIPT_HANGUL
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        chainInput("ㅛㅎㄹㅎㅕㅛ")
        latinIME.mInputLogic.finishInput()
        setCursorPosition(3)
        latinIME.onUpdateSelection(0, 6, 3, 3, -1, -1)
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource('ㄲ'.code))
        handleMessages()
        val expected = java.text.Normalizer.normalize("ㅛㅎㄹㄲ혀ㅛ", java.text.Normalizer.Form.NFC)
        assertEquals(expected, java.text.Normalizer.normalize(getText(), java.text.Normalizer.Form.NFC))
    }

    // see issue 1447
    @Test fun separatorAfterHangul() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        chainInput("ㅛ.")
        assertEquals("ㅛ.", text)
    }

    @Test fun `space after thai composing word inserts space`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        chainInput("ภาษาไทย")
        assertEquals("ไทย", composingText)
        input(' ')
        assertEquals("ภาษาไทย ", text)
        assertEquals("", composingText)
    }

    @Test fun `thai composing word follows word boundaries`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        chainInput("ภาษาไทยดี")
        assertEquals("ภาษาไทยดี", text)
        assertEquals("ดี", composingText)
        assertEquals("ไทย", lastAddedWord)
        assertEquals("ภาษา", lastNgramContext)
        assertEquals(listOf("ภาษา", "ไทย"), addedWords)
        assertEquals(listOf("<S>", "ภาษา"), ngramContexts)
    }

    @Test fun `single thai composing segment remains composing`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        chainInput("ไทย")
        assertEquals("ไทย", text)
        assertEquals("ไทย", composingText)
    }

    @Test fun `space after segmented thai composing word inserts one space`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        chainInput("ภาษาไทยดี")
        input(' ')
        assertEquals("ภาษาไทยดี ", text)
        assertEquals("", composingText)
    }

    private fun setUpRevertableShortcut(immediate: Boolean) {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, immediate)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_BACKSPACE_REVERTS, true)
        }.commit()
        val shortcuts = mapOf("brb" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("be right back", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
    }

    private fun revertExpansion() {
        typeNoAssert("brb")
        assertEquals("be right back", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("brb", text)
    }

    @Test fun `shortcuts are not expanded in a password field`() {
        for (immediate in listOf(true, false)) {
            setUpRevertableShortcut(immediate)
            setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            typeNoAssert("brb ")
            assertEquals("brb ", text)
            // terminals use this type for normal text
            setUpRevertableShortcut(immediate)
            setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
            typeNoAssert("brb ")
            assertEquals("be right back ", text)
        }
    }

    @Test fun `space does not expand a shortcut reverted by backspace`() {
        setUpRevertableShortcut(immediate = true)
        revertExpansion()
        typeNoAssert(" ")
        assertEquals("brb ", text)
        checkConnectionConsistency()
    }

    @Test fun `punctuation does not expand a shortcut reverted by backspace`() {
        setUpRevertableShortcut(immediate = true)
        revertExpansion()
        typeNoAssert(".")
        assertEquals("brb.", text)
    }

    @Test fun `functional key keeps a reverted shortcut unexpanded`() {
        setUpRevertableShortcut(immediate = true)
        revertExpansion()
        functionalKeyPress(KeyCode.SHIFT)
        typeNoAssert(" ")
        assertEquals("brb ", text)
    }

    @Test fun `shortcut expands again when typed again after a revert`() {
        setUpRevertableShortcut(immediate = true)
        revertExpansion()
        typeNoAssert(" brb")
        assertEquals("brb be right back", text)
    }

    @Test fun `deleting the space after a reverted shortcut keeps it unexpanded`() {
        setUpRevertableShortcut(immediate = true)
        revertExpansion()
        typeNoAssert(" ")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("brb", text)
        typeNoAssert(" ")
        assertEquals("brb ", text)
    }

    @Test fun `retyping part of a reverted shortcut expands it again`() {
        setUpRevertableShortcut(immediate = true)
        revertExpansion()
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("br", text)
        typeNoAssert("b")
        assertEquals("be right back", text)
    }

    @Test fun `reverted number shortcut expands again when typed again`() {
        setUpRevertableShortcut(immediate = true)
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME,
            mapOf("123" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("numbers", "")))
        typeNoAssert("123")
        assertEquals("numbers", text)
        functionalKeyPress(KeyCode.DELETE)
        typeNoAssert(" ")
        assertEquals("123 ", text)
        typeNoAssert("123")
        assertEquals("123 numbers", text)
    }

    @Test fun `a low tap on a number key in a word is the letter below if that makes a word`() {
        reset()
        latinIME.prefs().edit {
            putBoolean(Settings.PREF_AUTO_CORRECTION, true)
        }
        ShadowKeyboardSwitcher.keyboard = KeyboardLayoutSet.Builder(latinIME, latinIME.currentInputEditorInfo)
            .setNumberRowEnabled(true)
            .setKeyboardGeometry(500, 300)
            .setSubtype(RichInputMethodManager.getInstance().currentSubtype)
            .build()
            .getKeyboard(KeyboardId.ELEMENT_ALPHABET)
        val keyboard = ShadowKeyboardSwitcher.keyboard!!
        ShadowFacilitator2.validWords.addAll(listOf("the", "it"))
        fun tapDigit(digit: Char, fromTop: Float) {
            val key = keyboard.getKey(digit.code)!!
            latinIME.onEvent(Event.createSoftwareKeypressEvent(digit.code, 0, key.x + key.width / 2,
                key.y + (key.height * fromTop).toInt(), false))
            handleMessages()
        }
        fun typedWith(letters: String, digit: Char, fromTop: Float): String {
            setText("")
            typeNoAssert(letters)
            tapDigit(digit, fromTop)
            return text
        }
        assertEquals("the", typedWith("th", '3', 0.9f))
        assertEquals("th3", typedWith("th", '3', 0.5f)) // tapped in the middle of the key
        assertEquals("mp3", typedWith("mp", '3', 0.9f)) // "mp" plus a letter is no word
        assertEquals("3", typedWith("", '3', 0.9f)) // not in a word
        assertEquals("it", typedWith("i", '5', 0.9f))
    }

    @Test fun `digit only shortcut is offered in the strip and replaces the digits`() {
        setUpRevertableShortcut(immediate = false)
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME,
            mapOf("123" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("numbers", "")))
        typeNoAssert("hi 123")
        val words = latinIME.mInputLogic.suggestedWords
        assertEquals("numbers", words.getWord(1)) // after the typed digits
        assertEquals("", composingText) // digits stay uncomposed
        val info = (0 until words.size()).map { words.getInfo(it) }.first { it.mWord == "numbers" }
        latinIME.pickSuggestionManually(info)
        assertEquals("hi numbers", text)
        // no offer for digits after a letter, or when nothing matches
        typeNoAssert(" a1")
        assertTrue(latinIME.mInputLogic.suggestedWords.isEmpty || latinIME.mInputLogic.suggestedWords.size() == 0
            || latinIME.mInputLogic.suggestedWords.getInfo(0).mWord != "numbers")
    }

    @Test fun `digit only shortcut stays in the strip after the editor reports the cursor move`() {
        setUpRevertableShortcut(immediate = false)
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME,
            mapOf("123" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("numbers", "")))
        typeNoAssert("hi 123")
        assertEquals("numbers", latinIME.mInputLogic.suggestedWords.getWord(1))
        // the editor reports the cursor move a moment later, this must not drop the offer
        latinIME.onUpdateSelection(5, 5, 6, 6, -1, -1)
        // handleMessages() drops the suggestion strip update, which is the one that replaces the offer
        repeat(3) {
            val pending = messages.toList() + delayedMessages.toList()
            messages.clear()
            delayedMessages.clear()
            pending.forEach { latinIME.mHandler.handleMessage(it) }
        }
        assertEquals("numbers", latinIME.mInputLogic.suggestedWords.getWord(1))
    }

    @Test fun `settings have the script of the layout switched to, not of the previous one`() {
        reset()
        currentScript = ScriptUtils.SCRIPT_LATIN
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("en_US".constructLocale()).first())
        assertEquals(ScriptUtils.SCRIPT_LATIN, Settings.getValues().mCurrentKeyboardScript)
        scriptAfterReload = ScriptUtils.SCRIPT_HANGUL
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        assertEquals(ScriptUtils.SCRIPT_HANGUL, Settings.getValues().mCurrentKeyboardScript)
        scriptAfterReload = ScriptUtils.SCRIPT_LATIN
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("en_US".constructLocale()).first())
        assertEquals(ScriptUtils.SCRIPT_LATIN, Settings.getValues().mCurrentKeyboardScript)
    }

    @Test fun `space does not repeat a reverted expansion made on space`() {
        setUpRevertableShortcut(immediate = false)
        typeNoAssert("brb ")
        assertEquals("be right back ", text)
        functionalKeyPress(KeyCode.DELETE) // the space
        functionalKeyPress(KeyCode.DELETE) // the expansion
        assertEquals("brb", text)
        typeNoAssert(" ")
        assertEquals("brb ", text)
    }

    @Test fun `immediate text expansion uses full segmented thai word`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("ภาษาไทย" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("expanded", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("ภาษาไทย")

        assertEquals("expanded", text)
        assertEquals("", composingText)
        assertEquals("", lastAddedWord)
    }

    @Test fun `immediate text expansion uses prefixed segmented thai word`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf(".ภาษาไทย" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("expanded", "."))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert(".ภาษาไทย")

        assertEquals("expanded", text)
        assertEquals("", composingText)
        assertEquals("", lastAddedWord)
    }

    @Test fun `prefixed immediate text expansion does not defer thai without prefix`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf(".ภาษาไทย" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("expanded", "."))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("ภาษาไทย")

        assertEquals("ภาษาไทย", text)
        assertEquals("ไทย", composingText)
        assertEquals("ภาษา", lastAddedWord)
    }

    @Test fun `immediate text expansion still segments thai non-shortcut`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("อื่น" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("expanded", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        chainInput("ภาษาไทยดี")

        assertEquals("ภาษาไทยดี", text)
        assertEquals("ดี", composingText)
        assertEquals("ไทย", lastAddedWord)
    }

    @Test fun `failed immediate expansion commits thai segments separately`() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("th".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_THAI
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("ภาษาไทยดี" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("expanded", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("ภาษาไทยแดง")

        assertEquals("ภาษาไทยแดง", text)
        assertEquals("แดง", composingText)
        assertEquals("ไทย", lastAddedWord)
        assertEquals("ภาษา", lastNgramContext)
    }

    @Test fun `immediate regex expansion triggers for symbol typed alone`() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("${helium314.keyboard.latin.utils.TextExpanderUtils.REGEX_PREFIX}∆+" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("Expanded Text", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("∆")

        assertEquals("Expanded Text", text)
        assertEquals("", composingText)
    }

    @Test fun `immediate regex expansion triggers for currency symbol typed alone`() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("${helium314.keyboard.latin.utils.TextExpanderUtils.REGEX_PREFIX}£+" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("Pound Sterling", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("£")

        assertEquals("Pound Sterling", text)
        assertEquals("", composingText)
    }

    @Test fun `immediate regex expansion triggers for repeated symbols`() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("${helium314.keyboard.latin.utils.TextExpanderUtils.REGEX_PREFIX}∆{2,}" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("Multiple Deltas", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("∆∆")

        assertEquals("Multiple Deltas", text)
        assertEquals("", composingText)
    }

    @Test fun `immediate regex expansion triggers for capture groups`() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        val shortcuts = mapOf("${helium314.keyboard.latin.utils.TextExpanderUtils.REGEX_PREFIX}(\\w+)@gm" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("$1@gmail.com", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        typeNoAssert("arjun@gm")

        assertEquals("arjun@gmail.com", text)
    }

    @Test fun immediateRegexExpansionTriggersForSymbolPrefixedRegex() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()
        val shortcuts = mapOf("${helium314.keyboard.latin.utils.TextExpanderUtils.REGEX_PREFIX}@john" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("user_mention", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()

        typeNoAssert("@john")

        assertEquals("user_mention", text)
    }

    @Test fun numberShortcutWithAtPrefixExpandsOnSpace() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, false)
        }.commit()
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()
        val shortcuts = mapOf("@21" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("twenty-one", "@"))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()

        typeNoAssert("@21 ")
        assertEquals("twenty-one ", text)
    }

    @Test fun numberShortcutWithAtPrefixExpandsOnPunctuation() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, false)
        }.commit()
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()
        val shortcuts = mapOf("@21" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("twenty-one", "@"))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()

        typeNoAssert("@21.")
        assertEquals("twenty-one.", text)
    }

    @Test fun numberShortcutWithoutPrefixExpandsOnSpaceAndRespectsWordBoundary() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, false)
        }.commit()
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()
        val shortcuts = mapOf("21" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("twenty-one", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()

        typeNoAssert("21 ")
        assertEquals("twenty-one ", text)

        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, false)
        }.commit()
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()

        typeNoAssert("121 ")
        assertEquals("121 ", text)
    }

    @Test fun numberShortcutWithAtPrefixExpandsImmediately() {
        reset()
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()
        val shortcuts = mapOf("@21" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("twenty-one", "@"))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)
        helium314.keyboard.latin.utils.TextExpanderUtils.clearCache()

        typeNoAssert("@21")
        assertEquals("twenty-one", text)
    }

    // see issue 1551 (debug only)
    @Test fun deleteHangul() {
        reset()
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        setText("ㅛㅛ ")
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
    }

    @Test fun separatorUnselectsWord() {
        reset()
        setText("hello")
        assertEquals("hello", composingText)
        input('.')
        assertEquals("", composingText)
    }

    @Test fun autospace() {
        reset()
        setText("hello")
        input('.')
        input('a')
        assertEquals("hello.a", textBeforeCursor)
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        setText("hello")
        input('.')
        input('a')
        assertEquals("hello. a", textBeforeCursor)
    }

    @Test fun autospaceButWithTextAfter() {
        reset()
        setText("hello there")
        setCursorPosition(5) // after hello
        input('.')
        input('a')
        assertEquals("hello.a", textBeforeCursor)
        assertEquals("hello.a there", text)
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        setText("hello there")
        setCursorPosition(5) // after hello
        input('.')
        input('a')
        assertEquals("hello. a", textBeforeCursor)
        assertEquals("hello. a there", text)
    }

    @Test fun noAutospaceInUrlField() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("example.net")
        assertEquals("example. net", text)
        lastAddedWord = ""
        setText("")
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("example.net")
        assertEquals("", lastAddedWord)
        assertEquals("example.net", text)
        assertEquals("example.net", composingText)
    }

    @Test fun noAutospaceInUrlFieldWhenPickingSuggestion() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("exam")
        pickSuggestion("example")
        assertEquals("example", text)
        input('.')
        assertEquals("example.", text)
    }

    @Test fun noAutospaceForDetectedUrl() { // "light" version, should work without url detection
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("http://example.net")
        assertEquals("http://example.net", text)
        assertEquals("http", lastAddedWord)
        assertEquals("example.net", composingText)
    }

    @Test fun noAutospaceForDetectedEmail() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("mail@example.com")
        assertEquals("mail@example.com", text)
        assertEquals("mail@example", lastAddedWord) // todo: do we want this? not really nice, but don't want to be too aggressive with URL detection disabled
        assertEquals("com", composingText) // todo: maybe this should still see the whole address as a single word? or don't be too aggressive?
        setText("")
        lastAddedWord = ""
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("mail@example.com")
        assertEquals("", lastAddedWord)
        assertEquals("mail@example.com", composingText)
    }

    @Test fun urlDetectionThings() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("...h")
        assertEquals("...h", text)
        assertEquals("h", composingText)
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla..")
        assertEquals("bla..", text)
        assertEquals("", composingText)
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla.c")
        assertEquals("bla.c", text)
        assertEquals("bla.c", composingText)
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_REMOVES_AUTOSPACE, true) }
        input("bla")
        input('.')
        functionalKeyPress(KeyCode.SHIFT) // should remove the phantom space (in addition to normal effect)
        input('c')
        assertEquals("bla.c", text)
        assertEquals("bla.c", composingText)
    }

    @Test fun stripSeparatorsBeforeAddingToHistoryWithURLDetection() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("example.com.")
        assertEquals("example.com.", composingText)
        input(' ')
        assertEquals("example.com", lastAddedWord)
    }

    @Test fun dontSelectConsecutiveSeparatorsWithURLDetection() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla..")
        assertEquals("", composingText)
        assertEquals("bla..", text)
    }

    @Test fun selectDoesSelect() {
        reset()
        setText("this is some text")
        setCursorPosition(3, 8)
        assertEquals("s is ", text.substring(3, 8))
    }

    @Test fun noComposingForPasswordFields() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        input('a')
        input('b')
        assertEquals("", composingText)
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        input('.')
        input('c')
        assertEquals("", composingText)
    }

    @Test fun `don't select whole thing as composing word if URL detection disabled`() {
        reset()
        setText("http://example.com")
        setCursorPosition(13) // between l and e
        assertEquals("example", composingText)
    }

    @Test fun `select whole thing except http(s) as composing word if URL detection enabled and selecting`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setText("http://example.com")
        setCursorPosition(13) // between l and e
        assertEquals("example.com", composingText)
        setText("http://bla.com http://example.com ")
        setCursorPosition(29) // between l and e
        assertEquals("example.com", composingText)
    }

    @Test fun `select whole thing except http(s) as composing word if URL detection enabled and typing`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("http://example.com")
        assertEquals("example.com", composingText)
    }

    @Test fun `don't add partial URL to history`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setText("http:/") // just so lastAddedWord isn't set to http
        chainInput("/bla.com")
        assertEquals("", lastAddedWord)
    }

    @Test fun urlProperlySelected() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        setText("http://example.com/here")
        setCursorPosition(18) // after .com
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE) // delete com
        // todo: do we really want no composing text?
        //  probably not... try not to break composing
        assertEquals("", composingText)
        chainInput("net")
        assertEquals("example.net", composingText)
    }

    @Test fun urlProperlySelectedWhenNotDeletingFullTld() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setText("http://example.com/here")
        setCursorPosition(18) // after .com
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE) // delete om
        // todo: this is a weird difference to deleting the full TLD (see urlProperlySelected)
        //  what do we want here? (probably consistency)
        assertEquals("example.c/here", composingText)
        chainInput("z")
        assertEquals("", composingText) // todo: this is a weird difference to deleting the full TLD
//        assertEquals("example.cz", composingText) // fails, but probably would be better than above
    }

    @Test fun dontCommitPartialUrlBeforeFirstPeriod() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        // type http://bla. -> bla not selected, but clearly url, also means http://bla is committed which we probably don't want
        chainInput("http://bla.")
        assertEquals("bla.", composingText)
    }

    @Test fun `intermediate commits in text field without protocol`() {
        reset()
        chainInput("bla.")
        assertEquals("bla", lastAddedWord)
        chainInput("com/")
        assertEquals("com", lastAddedWord)
        chainInput("img.jpg")
        assertEquals("img", lastAddedWord)
        assertEquals("jpg", composingText)
    }

    @Test fun `intermediate commit in text field without protocol and with URL detection`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla.com/img.jpg")
        assertEquals("bla", lastAddedWord)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `only protocol commit in text field with protocol and URL detection`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("http://bla.com/img.jpg")
        assertEquals("http", lastAddedWord)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field with protocol`() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("http://bla.com/img.jpg")
        assertEquals("http", lastAddedWord) // todo: somehow avoid?
        assertEquals("http://bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field with protocol and URL detection`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("http://bla.com/img.jpg")
        assertEquals("http", lastAddedWord) // todo: somehow avoid?
        assertEquals("http://bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field without protocol`() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("bla.com/img.jpg")
        assertEquals("", lastAddedWord)
        assertEquals("bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field without protocol and with URL detection`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("bla.com/img.jpg")
        assertEquals("", lastAddedWord)
        assertEquals("bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `don't accidentally detect some other text fields as URI`() {
        // see comment in InputLogic.textBeforeCursorMayBeUrlOrSimilar
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE)
        chainInput("Hey,why")
        assertEquals("Hey, why", text)
    }

    @Test fun `URL detection does not trigger on non-words`() {
        // first make sure it works without URL detection
        reset()
        chainInput("15:50-17")
        assertEquals("15:50-17", text)
        assertEquals("", composingText)
        // then with URL detection
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("15:50-17")
        assertEquals("15:50-17", text)
        assertEquals("", composingText)
    }

    @Test fun `autospace after selecting a suggestion`() {
        reset()
        pickSuggestion("this")
        input('b')
        assertEquals("this b", text)
        assertEquals("b", composingText)
    }

    @Test fun `autospace works in URL field when input isn't URL`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        pickSuggestion("this")
        input('b')
        assertEquals("this b", text)
        assertEquals("b", composingText)
    }

    // https://github.com/Helium314/HeliBoard/issues/215
    // https://github.com/Helium314/HeliBoard/issues/229
    @Test fun `autospace works in URL field when input isn't URL, also for multiple suggestions`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        pickSuggestion("this")
        pickSuggestion("is")
        assertEquals("this is", text)
        pickSuggestion("not")
        assertEquals("this is not", text)
        input('c')
        assertEquals("this is not c", text)
        assertEquals("c", composingText)
    }

    @Test fun `emoji is added to dictionary`() {
        // check both text and codepoint input
        reset()
        chainInput("hello ")
        input(0x1F36D)
        assertEquals(StringUtils.newSingleCodePointString(0x1F36D), lastAddedWord)
        reset()
        chainInput("hello ")
        input("🤗")
        assertEquals("\uD83E\uDD17", lastAddedWord)

        reset()
        chainInput("hello ")
        input("why 🤗 ") // not added because it's not only emoji (input can come from pasting)
        assertEquals("hello", lastAddedWord)
    }

    @Test fun `emoji uses phantom space`() {
        // check both text and codepoint input
        reset()
        pickSuggestion("hi")
        input("🤗")
        assertEquals("\uD83E\uDD17", lastAddedWord)
        assertEquals("hi \uD83E\uDD17", text)
        reset()
        pickSuggestion("hi")
        input(0x1F36D)
        assertEquals(StringUtils.newSingleCodePointString(0x1F36D), lastAddedWord)
        assertEquals("hi ${StringUtils.newSingleCodePointString(0x1F36D)}", text)
    }

    // https://github.com/Helium314/HeliBoard/issues/230
    @Test fun `no autospace after opening quotes`() {
        reset()
        chainInput("\"Hi\" \"h")
        assertEquals("\"Hi\" \"h", text)
        assertEquals("h", composingText)
        reset()
        chainInput("\"Hi\", \"h")
        assertEquals("\"Hi\", \"h", text)
        assertEquals("h", composingText)
    }

    @Test fun `autospace works in URL field when starting with quotes`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        input("\"")
        pickSuggestion("this")
        input("i")
        assertEquals("\"this i", text)
    }

    @Test fun `double space results in period and space, and delete removes the period`() {
        reset()
        chainInput("hello")
        input(' ')
        input(' ')
        assertEquals("hello. ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello ", text)
    }

    @Test fun `deleting a lone Hangul letter does not start the double space period`() {
        reset()
        chainInput("word")
        currentScript = ScriptUtils.SCRIPT_HANGUL
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        setText("word ")
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(5)) // the timeout also counts from 0
        chainInput("ㄱ")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("word ", text)
        input(' ')
        assertEquals("word  ", text)
    }

    @Test fun `delete removes a lone dead key and then the character before it`() {
        reset()
        setText("a ")
        latinIME.onEvent(Event.createDeadEvent(0xB4, KeyCode.UNSPECIFIED, 0, null))
        handleMessages()
        assertEquals("a \u00B4", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("a ", text)
        assertFalse(connection.hasComposingText())
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("a", text)
    }

    @Test fun `a cursor move ends the word of a physical keyboard while nothing is shown`() {
        reset()
        setText("hi ")
        chainInput("hel")
        assertEquals("hel", composingText)
        inputViewShown = false
        try {
            latinIME.settings.current.let { settings ->
                val field = settings.javaClass.getDeclaredField("mHasHardwareKeyboard").apply { isAccessible = true }
                val old = field.getBoolean(settings)
                field.setBoolean(settings, true)
                setCursorPosition(0)
                field.setBoolean(settings, old)
            }
            input('x')
            assertEquals("xhi hel", text)
        } finally {
            inputViewShown = true
        }
    }

    @Test fun `no weird space inside multi-"`() {
        reset()
        chainInput("\"\"\"")
        assertEquals("\"\"\"", text)

        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"\"\"")
        assertEquals("\"\"\"", text)
    }

    @Test fun `autospace still happens after "`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"hello\"you")
        assertEquals("\"hello\" you", text)
    }

    @Test fun `autospace still happens after " if next word is in quotes`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"hello\"\"you\"")
        assertEquals("\"hello\" \"you\"", text)
    }

    @Test fun `autospace propagates over "`() {
        reset()
        input('"')
        pickSuggestion("hello")
        assertEquals(spaceState, SpaceState.PHANTOM) // picking a suggestion sets phantom space state
        chainInput("\"you")
        assertEquals("\"hello\" you", text)
    }

    @Test fun `autospace still happens after " if nex word is in " and after comma`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"hello\",\"you\"")
        assertEquals("\"hello\", \"you\"", text)
    }

    @Test fun `autospace in json editor`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("{\"label\":\"")
        assertEquals("{\"label\": \"", text)
        input('c')
        assertEquals("{\"label\": \"c", text)
    }

    @Test fun `text input and delete`() {
        reset()
        input("hello")
        assertEquals("hello", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hell", text)

        reset()
        input("hello ")
        assertEquals("hello ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello", text)
    }

    @Test fun `emoji text input and delete`() {
        reset()
        input("🕵🏼")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)

        reset()
        input("\uD83D\uDD75\uD83C\uDFFC")
        input(' ')
        assertEquals("🕵🏼 ", text)
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)
    }

    // emoRegex update to unicode 16.0 was required, https://github.com/Helium314/HeliBoard/issues/1760
    @Test fun `emojis deleted one by one`() {
        reset()
        chainInput("\uD83E\uDEC6\uD83E\uDEC6\uD83E\uDEC6")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("\uD83E\uDEC6\uD83E\uDEC6", text)
    }

    @Test fun `reverted autocorrect stays rejected until it is picked by hand`() {
        val history = helium314.keyboard.latin.utils.RevertedCorrectionHistory
        history.clear()
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        chainInput("hullo")
        getAutocorrectedWithSpaceAfter("hello", "hullo")
        functionalKeyPress(KeyCode.DELETE)

        chainInput(" hullo")
        pickSuggestion("hullo")
        assertTrue(history.isRecentlyReverted("hullo", "hello"))

        chainInput("hullo")
        pickSuggestion("hello")
        kotlin.test.assertFalse(history.isRecentlyReverted("hullo", "hello"))
    }

    @Test fun flickedDelimiterCanRejoinTheCurrentWordBeforeAnAutomaticSpace() {
        fun flick(c: Char, alternative: Char? = null, layout: Int = 1) {
            val row = IntArray(SwipeTypingProximity.STRIDE)
            row[0] = c.code or SwipeTypingProximity.FLICK
            if (alternative != null) row[1] = alternative.code or (64 shl 21)
            row[row.lastIndex] = layout
            latinIME.keyboardActionListener.onDirectionalInput(c.code, 10, 10, row)
            handleMessages()
        }
        fun start(automaticSpace: Boolean = true, enabled: Boolean = true) {
            reset()
            latinIME.prefs().edit {
                putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, automaticSpace)
                putBoolean(Settings.PREF_AUTO_CORRECTION, enabled)
            }
            setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        }
        fun prefix() {
            flick('b')
            flick('}', 'u')
            assertEquals("b}", text)
        }
        val valid = ShadowFacilitator2.validWords
        valid.add("but")
        valid.add("just")
        valid.add("must")
        valid.add("jump")
        val repairs = listOf("b}t" to "but", "j/st" to "just", "m/st" to "must", "j/mp" to "jump",
            "\\hatever" to "whatever", "\\orld" to "world")
        try {
            for ((sample, replacement) in repairs) {
                for (spaces in listOf(true, false)) {
                    start(spaces)
                    val symbol = sample.indexOfFirst { !it.isLetter() }
                    sample.forEachIndexed { i, c -> flick(c, if (i == symbol) replacement[i] else null) }
                    assertEquals(sample, composer.typedWord)
                    val row = checkNotNull(composer.getComposedDataSnapshot().directions)
                    assertEquals(64, SwipeTypingProximity.costByte(row, symbol, replacement[symbol].code))
                    val typed = SuggestedWordInfo(sample, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
                    val word = SuggestedWordInfo(replacement, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
                    val result = SuggestedWords(arrayListOf(typed, word), null, typed, false, true, false, 0, 0)
                    result.directionVersion = composer.directionVersion
                    inputLogic.setSuggestedWords(result)
                    input(' ')
                    assertEquals("$replacement ", text)
                    functionalKeyPress(KeyCode.DELETE)
                    assertEquals(sample, text)
                    helium314.keyboard.latin.utils.RevertedCorrectionHistory.clear()
                }
            }
            for (sample in listOf("w/o", "and/or", "usr/bin", "/j/st", "j//st")) {
                start()
                sample.forEach { flick(it, if (it == '/') 'u' else null) }
                assertEquals(sample, text)
                assertTrue(sample != composer.typedWord)
            }

            for (alternative in listOf(null, 'v')) {
                start()
                flick('j')
                flick('/', alternative)
                flick('s')
                flick('t')
                assertEquals("j/st", text)
                assertEquals("st", composer.typedWord)
            }

            start()
            prefix()
            input(' ')
            flick('t')
            assertEquals("b} t", text)

            start()
            prefix()
            flick('t', layout = 2)
            assertEquals("b} t", text)

            start()
            prefix()
            flick('x')
            assertEquals("b} x", text)

            start(enabled = false)
            prefix()
            flick('t')
            assertEquals("b} t", text)

            start()
            input('{')
            flick('b')
            flick('}', 'u')
            flick('t')
            assertEquals("{b} t", text)
        } finally {
            valid.removeAll(listOf("but", "just", "must", "jump"))
            helium314.keyboard.latin.utils.RevertedCorrectionHistory.clear()
        }
    }

    @Test fun delayedFlickResultCannotCorrectARecreatedComposition() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        fun flick(c: Char) {
            val row = IntArray(SwipeTypingProximity.STRIDE)
            row[0] = c.code
            row[1] = 'e'.code
            latinIME.keyboardActionListener.onDirectionalInput(c.code, 10, 10, row)
            handleMessages()
        }
        "hullo".forEach(::flick)
        assertEquals("hullo", text)
        assertTrue(composer.hasDirectionalInput())
        fun info(word: String) = SuggestedWordInfo(word, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        val typed = info("hullo")
        val result = SuggestedWords(arrayListOf(typed, info("hello")), null, typed, false, true, false, 0, 0)
        result.directionVersion = composer.directionVersion
        inputLogic.setSuggestedWords(result)
        assertEquals("hello", composer.getAutoCorrectionOrNull()?.mWord)
        functionalKeyPress(KeyCode.DELETE)
        flick('o')
        assertEquals("hullo", text)
        inputLogic.setSuggestedWords(result)
        assertEquals(null, composer.getAutoCorrectionOrNull())
        input(' ')
        assertEquals("hullo ", text)
    }

    @Test fun `revert autocorrect on delete`() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        chainInput("hullo")
        getAutocorrectedWithSpaceAfter("hello", "hullo")
        assertEquals("hello ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hullo", text)
        assertTrue(helium314.keyboard.latin.utils.RevertedCorrectionHistory.isRecentlyReverted("hullo", "hello"))

        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT, false) }
        chainInput("hullo")
        getAutocorrectedWithSpaceAfter("hello", "hullo")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello", text)
    }

    @Test fun `backspace edits a suggestion picked over a typed prefix instead of reverting it`() {
        reset()
        chainInput("compa")
        pickSuggestion("company")
        assertEquals("company", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("compan", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("compa", text)
    }

    @Test fun `backspace still takes back a suggestion picked without typing`() {
        reset()
        chainInput("hello how are ")
        pickSuggestion("you")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello how are ", text)
    }

    @Test fun `backspace after a manual pick deletes one letter when the setting is off`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT, false) }
        chainInput("compa")
        pickSuggestion("company")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("compan", text)
    }

    @Test fun `remove glide typing word on delete`() {
        reset()
        glideTypingInput("hello")
        assertEquals("hello", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)

    }

    @Test fun `deleted swipe retyped as one of its candidates is learned`() {
        reset()
        chainInput("say ")
        glideTypingInput("hall", "hello", "hill")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("say ", text)
        chainInput("hello ")
        assertEquals("say hello ", text)
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe retyped is learned when the next swipe commits it`() {
        reset()
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hello")
        // starting the next swipe commits the typed word
        latinIME.mInputLogic.onStartBatchInput(settingsValues, KeyboardSwitcher.getInstance(), latinIME.handler)
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
        // and a word typed after that swipe is not a correction of the first one
        glideTypingInput("there", "then")
        chainInput(" hall ")
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe replaced by a word that was no candidate is not learned`() {
        reset()
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("goodbye ")
        assertEquals(emptyList<Pair<String, String>>(), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleting more after a deleted swipe is not learned`() {
        reset()
        chainInput("say ")
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE) // removes the space: editing more than the swiped word
        chainInput(" hello ")
        assertEquals(emptyList<Pair<String, String>>(), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `only the first word after a deleted swipe counts`() {
        reset()
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hi hello ")
        assertEquals(emptyList<Pair<String, String>>(), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe retyped is not learned in incognito mode or without personalized suggestions`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, true) }
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hello ")
        latinIME.prefs().edit { putBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, false) }
        latinIME.prefs().edit { putBoolean(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, false) }
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hello ")
        latinIME.prefs().edit { putBoolean(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, true) }
        assertEquals(emptyList<Pair<String, String>>(), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe retyped is learned when suggestions are hidden`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHOW_SUGGESTIONS, false) }
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hello ")
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHOW_SUGGESTIONS, true) }
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
    }

    // suggestions hidden and auto-correct off: no suggestion lookups, typed letters are committed one by one
    private fun disableSuggestionLookups() = latinIME.prefs().edit {
        putBoolean(Settings.PREF_SHOW_SUGGESTIONS, false)
        putBoolean(Settings.PREF_AUTO_CORRECTION, false)
    }

    @Test fun `deleted swipe retyped without suggestion lookups is learned`() {
        reset()
        disableSuggestionLookups()
        chainInput("say ")
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hello ")
        assertEquals("say hello ", text)
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe retyped with a fixed typo without suggestion lookups is learned`() {
        reset()
        disableSuggestionLookups()
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("helk")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("lo,")
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe without suggestion lookups is not learned from other text`() {
        reset()
        disableSuggestionLookups()
        chainInput("say ")
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("goodbye ") // no candidate
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE) // deletes the space before the swipe
        chainInput(" hello ")
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hi hello ") // the first word counts
        assertEquals(emptyList<Pair<String, String>>(), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `moving the cursor after a deleted swipe learns nothing and does not crash`() {
        reset()
        disableSuggestionLookups()
        setText("I - ok")
        setCursorPosition(1)
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        // move right past the existing space, then type a separator: only a space lies between
        setCursorPosition(connection.expectedSelectionStart + 1)
        typeNoAssert(",")
        checkConnectionConsistency()
        assertEquals(emptyList<Pair<String, String>>(), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `deleted swipe retyped without suggestion lookups is learned when the next swipe starts`() {
        reset()
        disableSuggestionLookups()
        glideTypingInput("hall", "hello")
        functionalKeyPress(KeyCode.DELETE)
        chainInput("hello")
        latinIME.mInputLogic.onStartBatchInput(settingsValues, KeyboardSwitcher.getInstance(), latinIME.handler)
        assertEquals(listOf("hello" to "hall"), ShadowFacilitator2.gestureCorrections)
    }

    @Test fun `held backspace accelerates composing word deletion past threshold`() {
        reset()
        chainInput("abcdefghijklmnopqrstuvwxy") // 25 characters
        assertEquals("abcdefghijklmnopqrstuvwxy", composingText)

        // First 20 deletions delete 1 char each (mDeleteCount 1..20)
        for (i in 1..20) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        // 5 characters remaining
        assertEquals("abcde", composingText)

        // 21st deletion: accelerated (> 20), deletes 2 characters
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("abc", composingText)

        // 22nd deletion: accelerated, deletes 2 characters
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("a", composingText)

        // 23rd deletion: accelerated with 1 char in composer, deletes "a" and finishes composing
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("", composingText)
        assertEquals("", text)
    }

    @Test fun `held backspace accelerated transition deletes remainder from text before cursor`() {
        reset()
        setText("hello ")
        chainInput("abcdefghijklmnopqrstuvwxy") // 25 characters composed after "hello "
        assertEquals("abcdefghijklmnopqrstuvwxy", composingText)
        assertEquals("hello abcdefghijklmnopqrstuvwxy", text)

        for (i in 1..20) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals("abcde", composingText)

        // 21st deletion: deletes 2 chars ("de")
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("abc", composingText)

        // 22nd deletion: deletes 2 chars ("bc")
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("a", composingText)

        // 23rd deletion: deletes "a" (1 char in composer) + 1 char from "hello " (the trailing space)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("", composingText)
        assertEquals("hello", text)
    }

    @Test fun `held backspace progressively ramps deletion speed in non-composing text`() {
        reset()
        val totalChars = 120
        setText("x".repeat(totalChars) + " ")
        assertEquals("", composingText)
        assertEquals(totalChars + 1, text.length)

        // First 20 deletions delete 1 char each (deleteCount 1..20)
        for (i in 1..20) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals(totalChars + 1 - 20, text.length) // 101 remaining

        // Repeats 21..29 delete 2 chars each (deleteCount 21..29, 9 repeats = 18 chars)
        for (i in 21..29) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals(101 - 18, text.length) // 83 remaining

        // 30th deletion: ramp to 3 chars per repeat (deleteCount 30)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(83 - 3, text.length) // 80 remaining

        // Repeats 31..39 delete 3 chars each (9 repeats = 27 chars)
        for (i in 31..39) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals(80 - 27, text.length) // 53 remaining

        // 40th deletion: ramp to 4 chars per repeat (deleteCount 40)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(53 - 4, text.length) // 49 remaining

        // Repeats 41..49 delete 4 chars each (9 repeats = 36 chars)
        for (i in 41..49) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals(49 - 36, text.length) // 13 remaining

        // 50th deletion: ramp to 5 chars per repeat (deleteCount 50, capped at 4 extra)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(13 - 5, text.length) // 8 remaining

        // 51st deletion: 5 chars per repeat
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(8 - 5, text.length) // 3 remaining

        // 52nd deletion: only 3 chars left, deletes remaining text
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(0, text.length)
        assertEquals("", text)
    }

    @Test fun `held backspace sends no extra deletes while the editor lags behind`() {
        reset()
        setText("x".repeat(120) + " ")
        connection.onEditorReportedSelection(selectionStart) // the test field reports no initial cursor
        // the editor applies nothing it is sent, so 20 single deletes are still in flight
        for (i in 1..20) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true, editorReports = false)
        }
        assertEquals(101, text.length)
        // accelerated repeat, but the editor has not caught up: only the normal single delete
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true, editorReports = false)
        assertEquals(100, text.length)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true) // editor catches up after this one
        assertEquals(99, text.length)
        // caught up: acceleration is back (1 + 1 extra)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(97, text.length)
    }

    @Test fun `held backspace in a lagging web editor queues at most one repeat of extra deletes`() {
        reset()
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        setText("x".repeat(200) + " ")
        connection.onEditorReportedSelection(selectionStart) // the test field reports no initial cursor
        for (i in 1..60) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true, editorReports = false)
        }
        // 60 normal deletes plus the one extra that still fit (unthrottled: 60 + 105 extra)
        assertEquals(201 - 61, text.length)
        connection.onEditorReportedSelection(selectionStart) // the editor catches up
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals(201 - 61 - 7, text.length) // 61st delete: 1 + 6 extra
    }

    @Test fun `key repeat backspace does not restart intermediate composing words`() {
        reset()
        setText("first second ")
        // Single backspace removes trailing space and restarts suggestions on "second"
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = false)
        assertEquals("first second", text)
        assertEquals("second", composingText)

        // Repeating backspace deletes through "second"
        for (i in 1..6) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals("first ", text)
        assertEquals("", composingText)

        // Next repeating backspaces delete trailing space and into "first" without intermediate composing
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("first", text)
        assertEquals("", composingText)

        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("firs", text)
        assertEquals("", composingText)
    }

    @Test fun `held backspace deletes whole words when enabled`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, true) }
        setText("eins zwei drei vier fuenf sechs sieben")
        functionalKeyPress(KeyCode.DELETE) // a single press deletes one character
        assertEquals("eins zwei drei vier fuenf sechs siebe", text)
        // the first key repeat deletes the rest of the word
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("eins zwei drei vier fuenf sechs ", text)
        // some repeats pass without deleting before the next word
        for (i in 1..6) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals("eins zwei drei vier fuenf sechs ", text)
        functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        assertEquals("eins zwei drei vier fuenf ", text)
        // keep holding: everything gets deleted word by word
        for (i in 1..30) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals("", text)
    }

    @Test fun `held backspace word deletion accelerates`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, true) }
        setText("a b c d e f g h")
        functionalKeyPress(KeyCode.DELETE) // deletes "h"
        // key repeats every 50 ms: repeat 1 at 0 ms ... repeat 22 at 1050 ms
        for (i in 1..22) functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        // recommended: words at 0, 350, 630, 854, 1033 ms
        assertEquals("a b ", text)
    }

    @Test fun `backspace word intervals`() {
        assertEquals(350f, InputLogic.getBackspaceWordInterval(0), 0.01f)
        assertEquals(280f, InputLogic.getBackspaceWordInterval(1), 0.01f)
        assertEquals(80f, InputLogic.getBackspaceWordInterval(20), 0.01f) // minimum
    }

    @Test fun `start of previous word keeps whitespace before the word`() {
        fun remaining(text: String) = text.substring(0, InputLogic.getStartOfPreviousWord(text))
        assertEquals("Hallo, ", remaining("Hallo, Welt! "))
        assertEquals("", remaining("Hallo, "))
        assertEquals("", remaining("Hallo"))
        assertEquals("eins ", remaining("eins zwei"))
        assertEquals("", remaining("   "))
        // marks and joiners are part of the word
        assertEquals("मैं ", remaining("मैं नमस्ते"))
        assertEquals("un ", remaining("un cafe\u0301"))
        assertEquals("un ", remaining("un e\u0301te\u0301, "))
        assertEquals("אב ", remaining("אב שָׁלוֹם"))
        assertEquals("من ", remaining("من می\u200Cخواهم"))
        assertEquals("hi ", remaining("hi ❤️"))
        assertEquals("hi ", remaining("hi 👩‍💻"))
        assertEquals("a ", remaining("a \u0301"))
        assertEquals("", remaining("\u0301\u200D"))
    }

    @Test fun `web editors get one delete key per emoji or codepoint`() {
        assertEquals(0, InputLogic.countBackspaces(""))
        assertEquals(5, InputLogic.countBackspaces("word "))
        assertEquals(6, InputLogic.countBackspaces("नमस्ते"))
        assertEquals(3, InputLogic.countBackspaces("😀❤️👩‍💻"))
    }

    @Test fun `live text style inserts at the cursor and spaces like normal text`() {
        fun type(chars: String) = chars.forEach {
            latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(it.code))
            handleMessages()
            checkConnectionConsistency()
        }
        try {
            reset()
            chainInput("hello")
            setCursorPosition(2)
            UnicodeStyleEngine.activeLiveStyleId = "math_bold"
            type("x")
            assertEquals("he𝐱llo", text)

            fun afterPick(chars: String): String {
                UnicodeStyleEngine.activeLiveStyleId = null
                reset()
                chainInput("hel")
                pickSuggestion("hello")
                UnicodeStyleEngine.activeLiveStyleId = "math_bold"
                type(chars)
                return text
            }
            assertEquals("hello 𝐱", afterPick("x"))
            assertEquals("hello,", afterPick(","))
            assertEquals("hello, 𝐱", afterPick(",x"))
            assertEquals("hello (", afterPick("("))
            assertEquals("hello'𝐬", afterPick("'s"))
        } finally {
            UnicodeStyleEngine.activeLiveStyleId = null
        }
    }

    @Test fun `held backspace deletes characters only when word deletion is disabled`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, false) }
        setText("eins zwei drei vier")
        functionalKeyPress(KeyCode.DELETE)
        for (i in 1..15) {
            functionalKeyPress(KeyCode.DELETE, isKeyRepeat = true)
        }
        assertEquals("ein", text) // with word deletion, "eins" would be gone completely
    }

    @Test fun `delete word swipe deletes the composing word`() {
        reset()
        setText("hello ")
        chainInput("there")
        assertEquals("there", composingText)
        inputLogic.deleteWordBeforeCursor()
        handleMessages()
        checkConnectionConsistency()
        assertEquals("hello ", text)
        assertEquals("", composingText)
    }

    @Test fun `delete word swipe inside a composing word deletes up to the cursor`() {
        reset()
        setText("hello there")
        setCursorPosition(8) // after h in there
        assertEquals("there", composingText)
        inputLogic.deleteWordBeforeCursor()
        handleMessages()
        checkConnectionConsistency()
        assertEquals("hello ere", text)
        assertEquals(6, cursor)
    }

    @Test fun timestamp() {
        reset()
        chainInput("hello")
        functionalKeyPress(KeyCode.TIMESTAMP)
        assertEquals(Calendar.getInstance().time.time.toDouble(),
            getTimestampFormatter(latinIME).parse(text.substring(5))!!.time.toDouble(), 1000.0)
    }

    @Test fun inlineEmojiSearchStart() {
        assertEquals(true, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, ' '.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch(' '.code, ':'.code, ' '.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch(')'.code, ':'.code, ' '.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch('('.code, ':'.code, ' '.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch('/'.code, ':'.code, ' '.code, settingsValues))
        assertEquals(true, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, '.'.code, settingsValues))
        assertEquals(true, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, "🌍".codePoints().asSequence().last(), settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, 't'.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, '3'.code, settingsValues))
    }

    @Test fun inlineEmojiSearchString() {
        assertEquals("test", InputLogic.getInlineEmojiSearchString(":test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("test"))
        assertEquals("test", InputLogic.getInlineEmojiSearchString(" :test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("t:test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("6:test"))
        assertEquals("test", InputLogic.getInlineEmojiSearchString("🌍:test"))
        assertEquals("test", InputLogic.getInlineEmojiSearchString(",:test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString(":test\nt"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString(":)"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString(":("))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("2606:127.0.0.1::/48"))
    }
    private fun replaceLast(old: Char, new: Char): Boolean {
        val replaced = inputLogic.replaceLastTyped(settingsValues, old.code, new.toString())
        handleMessages()
        checkConnectionConsistency()
        return replaced
    }

    @Test fun longPressReplacementReplacesLetterInComposingWord() {
        reset()
        chainInput("sch")
        input('o')
        assertTrue(replaceLast('o', 'ö'))
        assertEquals("schö", textBeforeCursor)
        assertEquals("schö", composingText)
        chainInput("n")
        assertEquals("schön", composingText)
    }

    @Test fun longPressReplacementKeepsCapitalization() {
        reset()
        input('A')
        assertTrue(replaceLast('A', 'Ä'))
        assertEquals("Ä", composingText)
        val composer = InputLogic::class.java.getDeclaredField("mWordComposer").apply { isAccessible = true }
            .get(inputLogic) as WordComposer
        assertTrue(composer.isOrWillBeOnlyFirstCharCapitalized())
        assertFalse(composer.isMostlyCaps())
    }

    @Test fun longPressReplacementReplacesCommittedLetter() {
        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        chainInput("pa")
        assertTrue(replaceLast('a', 'ä'))
        assertEquals("pä", getText())
    }

    @Test fun longPressReplacementLeavesTextAloneWhenItCannotApply() {
        reset()
        chainInput("ab")
        assertFalse(replaceLast('a', 'ä')) // not the character before the cursor
        assertEquals("ab", getText())
        setText("")
        setInputType(InputType.TYPE_NULL)
        typeNoAssert("a")
        val before = text
        assertFalse(inputLogic.replaceLastTyped(settingsValues, 'a'.code, "ä"))
        assertEquals(before, text)
    }

    // a held physical key: the press, then the system's key repeats, then the release
    private fun holdPhysicalKey(keyCode: Int, repeats: Int) {
        for (repeat in 0..repeats) {
            val event = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeat)
            // the framework types the key itself if the keyboard doesn't consume it
            if (!latinIME.onKeyDown(keyCode, event)) text += event.unicodeChar.toChar()
            handleMessages()
        }
        latinIME.onKeyUp(keyCode, KeyEvent(KeyEvent.ACTION_UP, keyCode))
        handleMessages()
    }

    private fun shownSumResult() = MathSuggestionManager(latinIME)
        .getMathSuggestionView(android.widget.FrameLayout(latinIME))!!
        .findViewById<android.view.View>(R.id.inline_suggestion_text)

    @Test fun `the calculator result replaces the sum`() {
        reset()
        setText("Test is 12+30=")
        shownSumResult().performClick()
        assertEquals("Test is 42", text)
        checkConnectionConsistency()
    }

    @Test fun `the calculator result replaces the whole sum when a space follows it`() {
        reset()
        setText("Test is 12+30= ")
        shownSumResult().performClick()
        assertEquals("Test is 42 ", text)
        checkConnectionConsistency()
    }

    @Test fun `the calculator result changes nothing after the cursor moved away from the sum`() {
        reset()
        setText("Test is 12+30=")
        val result = shownSumResult()
        setCursorPosition(7)
        result.performClick()
        result.performLongClick()
        assertEquals("Test is 12+30=", text)
        checkConnectionConsistency()
    }

    // an on-screen keyboard, a visible suggestion strip and the option, so held keys can show their popup
    private fun setUpPhysicalKeyChoices(): SuggestionStripView {
        ShadowKeyboardSwitcher.keyboard = KeyboardLayoutSet.Builder(latinIME, latinIME.currentInputEditorInfo)
            .setKeyboardGeometry(500, 300)
            .setSubtype(RichInputMethodManager.getInstance().currentSubtype)
            .build()
            .getKeyboard(KeyboardId.ELEMENT_ALPHABET)
        // like Android, and unlike the shadow's default, return the same object while the field stays the same
        editorInfoOverride = EditorInfo().apply { inputType = currentInputType }
        latinIME.prefs().edit { putBoolean(Settings.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP, true) }
        setText("")
        val strip = Mockito.mock(SuggestionStripView::class.java)
        Mockito.`when`(strip.isShown).thenReturn(true)
        LatinIME::class.java.getDeclaredField("suggestionStripView").apply { isAccessible = true }.set(latinIME, strip)
        return strip
    }

    private fun shownChoices(strip: SuggestionStripView) = Mockito.mockingDetails(strip).invocations
        .filter { it.method.name == "setSuggestions" }.map { it.arguments[0] }.filterIsInstance<PhysicalKeyChoices>().last()

    private fun pickChoice(choices: PhysicalKeyChoices, word: String) {
        val info = (0 until choices.size()).map { choices.getInfo(it) }.first { it.mWord == word }
        latinIME.pickSuggestionManually(info)
        handleMessages()
        checkConnectionConsistency()
    }

    @Test fun holdingPhysicalKeyKeepsRepeatingWhenDisabled() {
        reset()
        setUpPhysicalKeyChoices()
        latinIME.prefs().edit { putBoolean(Settings.PREF_PHYSICAL_KEY_LONG_PRESS_POPUP, false) }
        holdPhysicalKey(KeyEvent.KEYCODE_A, 3)
        assertEquals("aaaa", getText())
        assertFalse(latinIME.isShowingPhysicalKeyChoices)
    }

    @Test fun holdingPhysicalKeyShowsChoicesAndPickingReplacesTheLetter() {
        reset()
        val strip = setUpPhysicalKeyChoices()
        holdPhysicalKey(KeyEvent.KEYCODE_A, 3)
        assertEquals("a", getText()) // kept until a choice is picked, and no repeats
        assertTrue(latinIME.isShowingPhysicalKeyChoices) // also after releasing the key
        val choices = shownChoices(strip)
        pickChoice(choices, "@")
        assertEquals("@", getText()) // no space added
        assertFalse(latinIME.isShowingPhysicalKeyChoices)
        pickChoice(choices, "@") // a choice from a view that was not updated yet does nothing
        assertEquals("@", getText())
    }

    @Test fun typingOnKeepsTheLetterAndDismissesPhysicalKeyChoices() {
        reset()
        setUpPhysicalKeyChoices()
        holdPhysicalKey(KeyEvent.KEYCODE_A, 1)
        assertTrue(latinIME.isShowingPhysicalKeyChoices)
        holdPhysicalKey(KeyEvent.KEYCODE_B, 0)
        assertEquals("ab", getText())
        assertFalse(latinIME.isShowingPhysicalKeyChoices)
    }

    @Test fun movingTheCursorDismissesPhysicalKeyChoices() {
        reset()
        val strip = setUpPhysicalKeyChoices()
        setText("xy")
        holdPhysicalKey(KeyEvent.KEYCODE_A, 1)
        assertTrue(latinIME.isShowingPhysicalKeyChoices)
        assertTrue(shownChoices(strip).size() > 0)
        latinIME.onUpdateSelection(1, 1, 2, 2, -1, -1) // a late report on the way to the cursor
        assertTrue(latinIME.isShowingPhysicalKeyChoices)
        latinIME.onUpdateSelection(3, 3, 1, 1, -1, -1)
        handleMessages()
        assertFalse(latinIME.isShowingPhysicalKeyChoices)
        assertEquals("xya", text)
    }

    @Test fun hiddenSuggestionStripLetsPhysicalKeyRepeat() {
        reset()
        val strip = setUpPhysicalKeyChoices()
        Mockito.`when`(strip.isShown).thenReturn(false)
        holdPhysicalKey(KeyEvent.KEYCODE_A, 2)
        assertEquals("aaa", getText())
        assertFalse(latinIME.isShowingPhysicalKeyChoices)
    }

    @Test fun symbolReplacementEndsTheComposingWordAsTyped() {
        reset()
        chainInput("teh")
        assertTrue(inputLogic.replaceLastTyped(settingsValues, 'h'.code, "#"))
        handleMessages()
        assertEquals("te#", getText())
        assertEquals("", composingText)
        checkConnectionConsistency()
    }

    @Test fun unmappedPhysicalButtonKeepsRepeating() {
        reset()
        for (repeat in 0..2) {
            assertFalse(latinIME.onKeyDown(KeyEvent.KEYCODE_UNKNOWN, KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_UNKNOWN, repeat)))
        }
    }

    @Test fun movingTheCursorCancelsPhysicalLongPress() {
        reset()
        setUpPhysicalKeyChoices()
        setText("ba ")
        val keyDownField = editorInfoOverride
        latinIME.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 0))
        handleMessages()
        // the user taps behind the other "a" before the key repeats
        val typed = text
        setCursorPosition(2) // behind the "a" of "ba"
        editorInfoOverride = keyDownField // only the cursor moved, the field is the same
        latinIME.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A, 1))
        handleMessages()
        assertEquals("baa " + typed.substring(3), text) // a plain repeat at the new position, nothing replaced
    }

    @Test fun longPressReplacementWorksInTheMiddleOfText() {
        reset()
        setText("xy")
        setCursorPosition(1)
        input('o')
        assertTrue(replaceLast('o', 'ö'))
        assertEquals("xöy", text)
    }

    private fun typeNoAssert(text: String) {
        text.forEach {
            latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(it.code))
            handleMessages()
        }
    }

    @Test fun testTextExpanderPlaceholders() {
        reset()
        // Enable text expander
        latinIME.prefs().edit().apply {
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_ENABLED, true)
            putBoolean(helium314.keyboard.latin.utils.TextExpanderUtils.PREF_IMMEDIATE, true)
        }.commit()
        
        // Define a shortcut
        val shortcuts = mapOf("exp" to helium314.keyboard.latin.utils.TextExpanderUtils.ShortcutEntry("Hi %cursor1%,your order %cursor2% is ready for %cursor3%.", ""))
        helium314.keyboard.latin.utils.TextExpanderUtils.saveShortcuts(latinIME, shortcuts)

        // Type the shortcut
        typeNoAssert("exp")
        
        // Type bob at %cursor1%
        typeNoAssert("bob")

        // Press ENTER to jump to %cursor2%
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(Constants.CODE_ENTER))
        handleMessages()

        // Type pizza at %cursor2%
        typeNoAssert("pizza")

        // Press ENTER to jump to %cursor3%
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(Constants.CODE_ENTER))
        handleMessages()

        // Type takeout at %cursor3%
        typeNoAssert("takeout")

        // Press ENTER (no more placeholders)
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(Constants.CODE_ENTER))
        handleMessages()

        assertEquals("Hi bob,your order pizza is ready for takeout.", getText())
    }

    @Test fun customLayoutFunctionalKeysDoNotCrash() {
        reset()
        chainInput("hello")
        functionalKeyPress(KeyCode.CUSTOM1)
        functionalKeyPress(KeyCode.CUSTOM2)
        functionalKeyPress(KeyCode.CUSTOM3)
        functionalKeyPress(KeyCode.CUSTOM4)
        functionalKeyPress(KeyCode.CUSTOM5)
        functionalKeyPress(KeyCode.OCR)
        functionalKeyPress(KeyCode.TOGGLE_INCOGNITO_MODE)
        functionalKeyPress(KeyCode.TOGGLE_AUTOCORRECT)
        functionalKeyPress(KeyCode.NOT_SPECIFIED)
        assertEquals("hello", text)
        assertEquals("hello", composingText)
    }



    // ------- helper functions ---------

    // should be called before every test, so the same state is guaranteed
    private fun reset() {
        // reset input connection & facilitator
        ShadowKeyboardSwitcher.keyboard = null
        currentScript = ScriptUtils.SCRIPT_LATIN
        text = ""
        batchEdit = 0
        arrowKeysSent = 0
        delKeysSent = 0
        ignoreSetSelection = false
        currentInputType = InputType.TYPE_CLASS_TEXT
        editorInfoOverride = null
        lastAddedWord = ""
        lastNgramContext = ""
        addedWords.clear()
        ngramContexts.clear()
        ShadowFacilitator2.gestureCorrections.clear()
        messages.clear()
        delayedMessages.clear()

        // reset settings
        latinIME.prefs().edit {
            clear()
            putBoolean(Settings.PREF_AUTO_CORRECTION, true)
        }

        setText("") // initializes the input connection before switching subtype
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("en_US".constructLocale())
            .first { it.languageTag == "en-US" })
        setText("") // (re)sets selection and composing word for the English subtype
    }

    // the editor reports a selection made from right to left with its start after its end
    private fun selectBackwards(from: Int, to: Int) {
        val oldStart = selectionStart
        val oldEnd = selectionEnd
        selectionStart = to
        selectionEnd = from
        latinIME.onUpdateSelection(oldStart, oldEnd, from, to, -1, -1)
        handleMessages()
    }

    private fun pressKey(keyCode: Int, isKeyRepeat: Boolean = false) {
        latinIME.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, keyCode, 0, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isKeyRepeat))
        handleMessages()
    }

    @Test fun `shift changes the case of a word selected from left to right`() {
        reset()
        setText("test")
        setCursorPosition(0, 4)
        pressKey(KeyCode.SHIFT)
        assertEquals("Test", text)
        pressKey(KeyCode.SHIFT)
        assertEquals("TEST", text)
    }

    @Test fun `shift changes the case of a word selected from right to left`() { // #1354
        reset()
        setText("test")
        selectBackwards(4, 0)
        pressKey(KeyCode.SHIFT)
        val first = text
        pressKey(KeyCode.SHIFT)
        assertEquals("Test, TEST", "$first, $text")
    }

    // a terminal: no input class, and it never tells its text or cursor
    private fun holdDeleteInTerminal(deleteWords: Boolean): Int {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, deleteWords) }
        currentInputType = InputType.TYPE_NULL
        editorHidesText = true
        try {
            setText("")
            text = "git status --short"
            selectionStart = text.length
            selectionEnd = text.length
            delKeysSent = 0
            pressKey(KeyCode.DELETE)
            repeat(10) { pressKey(KeyCode.DELETE, isKeyRepeat = true) }
            return delKeysSent
        } finally {
            editorHidesText = false
        }
    }

    @Test fun `holding delete in a terminal keeps deleting characters`() =
        assertEquals(11, holdDeleteInTerminal(deleteWords = false))

    @Test fun `holding delete in a terminal keeps deleting when it deletes words`() { // #1356
        val deleted = holdDeleteInTerminal(deleteWords = true)
        assertTrue(deleted >= 11, "only $deleted delete key presses")
    }

    @Test fun `a suggestion replaces the whole touched word`() {
        reset()
        setText("the defalt value")
        setCursorPosition(6)
        pickSuggestion("default")
        assertEquals("the default value", text)
    }

    @Test fun `a suggestion replaces the whole touched word with a digit in it`() { // #1343
        val results = listOf(6, 8, 9, 10).map { cursor -> // before, beside and after the digit
            reset()
            setText("the defa8ot value")
            setCursorPosition(cursor)
            pickSuggestion("default")
            text
        }
        assertEquals(List(4) { "the default value" }, results)
    }

    // how visible the clipboard suggestion is right after it appears, once shown, and right after each key
    private fun clipboardSuggestionAlphas(type: Int): List<Float> {
        reset()
        currentInputType = type
        val clipboard = latinIME.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("", "copied"))
        android.content.ClipDescription::class.java.getDeclaredMethod("setTimestamp", Long::class.javaPrimitiveType)
            .invoke(clipboard.primaryClipDescription, System.currentTimeMillis())
        val stripField = LatinIME::class.java.getDeclaredField("suggestionStripView").apply { isAccessible = true }
        val originalStrip = stripField.get(latinIME)
        val strip = SuggestionStripView(latinIME, null)
        strip.setListener(latinIME, MainKeyboardView(latinIME, null).apply { id = R.id.keyboard_view })
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        activity.get().setContentView(strip) // the fade only runs in a window
        stripField.set(latinIME, strip)
        try {
            setText("")
            fun chip() = strip.findViewById<android.view.ViewGroup>(R.id.suggestions_strip).getChildAt(0)
            fun finishFade() { chip().animate().cancel(); chip().alpha = 1f }
            val appearing = chip().alpha
            finishFade()
            return listOf(appearing) + listOf<() -> Unit>({ typeNoAssert("a") }, { typeNoAssert("b") }, { pressKey(KeyCode.DELETE) }).map { key ->
                key()
                // handleMessages skips the delayed update of the strip
                inputLogic.performUpdateSuggestionStripSync(settingsValues, SuggestedWords.INPUT_STYLE_TYPING)
                handleMessages()
                chip().alpha.also { finishFade() }
            }
        } finally {
            stripField.set(latinIME, originalStrip)
            activity.close()
            clipboard.clearPrimaryClip()
        }
    }

    @Test fun `the clipboard suggestion does not fade in again with every key`() { // #1347
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertEquals(listOf(0.3f, 1f, 1f, 1f), clipboardSuggestionAlphas(password))
    }

    @Test fun `holding delete in a terminal continues after the typed text when it deletes words`() { // #1356
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, true) }
        currentInputType = InputType.TYPE_NULL
        editorHidesText = true
        try {
            setText("")
            text = "old output "
            selectionStart = text.length
            selectionEnd = text.length
            "ls foo".forEach { typeNoAssert(it.toString()) }
            assertEquals("old output ls foo", text)
            pressKey(KeyCode.DELETE)
            repeat(40) { pressKey(KeyCode.DELETE, isKeyRepeat = true) }
            assertEquals("", text)
        } finally {
            editorHidesText = false
        }
    }

    @Test fun `holding delete in an empty text field sends no delete keys when it deletes words`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REPEAT_DELETES_WORDS, true) }
        setText("one two")
        pressKey(KeyCode.DELETE)
        repeat(15) { pressKey(KeyCode.DELETE, isKeyRepeat = true) }
        assertEquals("", text)
        delKeysSent = 0
        repeat(5) { pressKey(KeyCode.DELETE, isKeyRepeat = true) }
        assertEquals(0, delKeysSent)
    }

    @Test fun `numbers next to letters stay out of the touched word`() {
        val touched = listOf("10am" to 3, "mp3" to 1, "defa12ot" to 2, "3old" to 2).map { (field, cursor) ->
            reset()
            setText(field)
            setCursorPosition(cursor)
            getWordAtCursor().toString()
        }
        assertEquals(listOf("am", "mp", "defa", "old"), touched)
    }

    @Test fun `an appended result goes after a selection made from right to left`() { // like #1354
        reset()
        setText("one two three")
        selectBackwards(7, 4)
        inputLogic.insertCustomAiResult("new", true, true)
        assertEquals("one two new three", text.replace("\n", " ").replace("  ", " "))
    }

    @Test fun `quotes are removed around a word selected from right to left`() { // like #1354
        val results = listOf(false, true).map { backwards ->
            reset()
            setText("a \"word\" b")
            if (backwards) selectBackwards(7, 3) else setCursorPosition(3, 7)
            latinIME.onEvent(Event.createEventForCodePointFromUnknownSource('"'.code))
            handleMessages()
            text
        }
        assertEquals(results[0], results[1])
    }

    @Test fun `typing over a selection after a digit replaces the selection`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS, true) }
        setText("buy 3 old")
        setCursorPosition(5, 9)
        input('x')
        assertEquals("buy 3x", text)
    }

    @Test fun `rotation keeps the cursor inside the word`() {
        reset()
        chainInput("hello")
        setCursorPosition(2)
        assertTrue(composer.isComposingWord())
        inputLogic.onOrientationChange(settingsValues)
        assertEquals("hello", text)
        assertEquals(2, selectionStart)
        assertEquals("", composingText)
        assertFalse(composer.isComposingWord())
    }

    @Test fun `an email address is recognized in a web editor`() {
        reset()
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        setText("")
        // a page that changes its text without telling the keyboard
        text = "write me@example."
        selectionStart = text.length
        selectionEnd = text.length
        assertTrue(connection.wordBeforeCursorMayBeEmail())
        text = "me@example.com ok"
        selectionStart = text.length
        selectionEnd = text.length
        assertFalse(connection.wordBeforeCursorMayBeEmail())
    }

    @Test fun `a locked Ctrl key locks again after a reset`() {
        reset()
        val listener = latinIME.mKeyboardActionListener as KeyboardActionListenerImpl
        val state = KeyboardActionListenerImpl::class.java.getDeclaredField("metaState").apply { isAccessible = true }
        listener.onPressKey(KeyCode.CTRL_LOCK, 0, true, HapticEvent.NO_HAPTICS)
        listener.onReleaseKey(KeyCode.CTRL_LOCK, false)
        assertTrue(state.getInt(listener) != 0)
        listener.resetMetaState()
        assertEquals(0, state.getInt(listener))
        listener.onPressKey(KeyCode.CTRL_LOCK, 0, true, HapticEvent.NO_HAPTICS)
        listener.onReleaseKey(KeyCode.CTRL_LOCK, false)
        assertTrue(state.getInt(listener) != 0)
    }

    @Test @Config(qualifiers = "land") fun `docking a landscape floating keyboard lasts until it is shown again`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_FLOATING_KEYBOARD_LANDSCAPE, true) }
        val floating = FloatingKeyboardManager(latinIME, latinIME)
        assertTrue(floating.isFloatingMode())
        FloatingKeyboardManager::class.java.getDeclaredField("isFloating").apply { isAccessible = true }.setBoolean(floating, true)
        floating.hide(showDockedKeyboard = true)
        assertFalse(floating.isFloatingMode())
        floating.forgetDocking()
        assertTrue(floating.isFloatingMode())
    }

    @Test fun `a single digit before a letter joins the word with auto-correction of numbers`() {
        // typed text to composing word
        fun composingAfter(typed: String, numbers: Boolean = true): String {
            reset()
            latinIME.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECT_WORDS_WITH_NUMBERS, numbers) }
            setText("")
            chainInput(typed)
            assertEquals(typed, text)
            checkConnectionConsistency()
            return composingText
        }
        assertEquals("5o", composingAfter("5o"))
        assertEquals("5he", composingAfter("hi 5he"))
        assertEquals("5others", composingAfter("hi 5others"))
        assertEquals("o", composingAfter("5o", numbers = false))
        assertEquals("am", composingAfter("10am")) // more than one digit
        assertEquals("", composingAfter("hi 5"))
    }

    @Test fun `punctuation after a word delete swipe attaches to the previous word`() {
        for (punctuation in listOf(".", ",", "?", "!")) {
            swipeDeleteLastWord(byWord = true)
            typeNoAssert(punctuation) // input() expects a plain append, but the space is removed here
            assertEquals("Hello how are$punctuation", text)
            checkConnectionConsistency()
        }
    }

    @Test fun `other punctuation after a word delete swipe keeps the space`() {
        for (punctuation in listOf(":", ";", ")", "]", "}")) {
            swipeDeleteLastWord(byWord = true)
            typeNoAssert(punctuation)
            assertEquals("Hello how are $punctuation", text)
        }
    }

    @Test fun `punctuation on the symbol layer still attaches after a word delete swipe`() {
        swipeDeleteLastWord(byWord = true)
        functionalKeyPress(KeyCode.SYMBOL)
        typeNoAssert("?")
        assertEquals("Hello how are?", text)
    }

    // e0fb5fe2b: a space that is not part of the current typing is never removed
    @Test fun `a space already in the text is kept before punctuation`() {
        for (punctuation in listOf(".", ",", "?", "!")) {
            reset()
            setText("hello ")
            typeNoAssert(punctuation)
            assertEquals("hello $punctuation", text)
        }
    }

    @Test fun `a typed space is only replaced by sentence punctuation`() {
        for (punctuation in listOf(")", "]", "}", ":", ";")) {
            reset()
            chainInput("hello ")
            typeNoAssert(punctuation)
            assertEquals("hello $punctuation", text)
        }
        for (punctuation in listOf(".", ",", "?", "!")) {
            reset()
            chainInput("hello ")
            typeNoAssert(punctuation)
            assertEquals("hello$punctuation", text)
        }
    }

    @Test fun `moving the cursor after a word delete swipe keeps the space before punctuation`() {
        swipeDeleteLastWord(byWord = true)
        setCursorPosition(6)
        typeNoAssert(".")
        assertEquals("Hello .how are ", text)
    }

    @Test fun `word can be retyped directly after a word delete swipe`() {
        swipeDeleteLastWord(byWord = true)
        chainInput("you")
        assertEquals("Hello how are you", text)
    }

    @Test fun `word delete swipe respects preserving the space before punctuation`() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_PRESERVE_SPACE_BEFORE_PUNCTUATION, true) }
        swipeDeleteLastWord(byWord = true, resetFirst = false)
        chainInput(".")
        assertEquals("Hello how are .", text)
    }

    @Test fun `character delete swipe keeps a space before punctuation`() {
        swipeDeleteLastWord(byWord = false)
        chainInput(".")
        assertEquals("Hello how are .", text)
    }

    // auto-correction alone is enough to learn, the suggestions don't need to be shown (#1042)
    @Test fun learnsWordsWithAutoCorrectionWhileSuggestionsAreHidden() {
        for ((autoCorrect, learned) in listOf(true to "hello", false to "")) {
            reset()
            latinIME.prefs().edit {
                putBoolean(Settings.PREF_SHOW_SUGGESTIONS, false)
                putBoolean(Settings.PREF_AUTO_CORRECTION, autoCorrect)
            }
            setText("")
            chainInput("hello ")
            handleMessages()
            assertEquals(learned, lastAddedWord, "auto-correction $autoCorrect")
        }
    }

    // terminals declare no input class and report no text around the cursor, the swipe must still move (#1038)
    @Test fun spaceSwipeSendsArrowsToTerminalAndStopsAtEdgeOfTextField() {
        for ((inputType, arrows) in listOf(InputType.TYPE_NULL to 4,
                (InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) to 4,
                InputType.TYPE_CLASS_TEXT to 0)) {
            reset()
            setInputType(inputType)
            val listener = KeyboardActionListenerImpl(latinIME, inputLogic)
            listener.onHorizontalSpaceSwipe(-2)
            listener.onVerticalSpaceSwipe(-2, KeyboardActionListener.SWIPE_MOVE_CURSOR)
            handleMessages()
            assertEquals(arrows, arrowKeysSent, "input type $inputType")
        }
    }

    @Test fun spaceSwipeSelectionLastsOnlyForTheSwipe() {
        reset()
        setText("hello world")
        val listener = KeyboardActionListenerImpl(latinIME, inputLogic)
        listener.onVerticalSpaceSwipe(-1, KeyboardActionListener.SWIPE_SELECT_TEXT)
        assertTrue(KeyboardActionListenerImpl.sPersistentSelectionModeActive)
        listener.onEndSpaceSwipe()
        assertFalse(KeyboardActionListenerImpl.sPersistentSelectionModeActive)
    }

    // releases a delete swipe that has selected the last word
    private fun swipeDeleteLastWord(byWord: Boolean, resetFirst: Boolean = true) {
        if (resetFirst) reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_DELETE_SWIPE_WORD_BY_WORD, byWord) }
        setText("Hello how are yuo")
        setCursorPosition(14, 17)
        KeyboardActionListenerImpl(latinIME, inputLogic).onUpWithDeletePointerActive()
        handleMessages()
        assertEquals("Hello how are ", text)
    }

    @Test fun `delete swipe deletes the selection without a key event`() {
        for (byWord in listOf(false, true)) {
            for (suggestions in listOf(true, false)) {
                swipeFromEnd(byWord, suggestions)
                assertEquals(if (byWord) "Hello how are " else "Hello how are ", text)
                assertEquals(0, delKeysSent)
                checkConnectionConsistency()
            }
        }
    }

    @Test fun `delete swipe uses the delete key if the editor ignores the selection`() {
        swipeFromEnd(byWord = false, suggestions = true, ignoreSelection = true)
        assertEquals(1, delKeysSent)
    }

    @Test fun `a late report of an earlier delete swipe step does not move the selection`() {
        reset()
        setText("Hello how are you")
        val listener = KeyboardActionListenerImpl(latinIME, inputLogic)
        listener.onMoveDeletePointer(-3)
        val firstStart = inputLogic.connection.expectedSelectionStart
        listener.onMoveDeletePointer(-2)
        val start = inputLogic.connection.expectedSelectionStart
        // a slow editor reports the first step only now
        latinIME.onUpdateSelection(17, 17, firstStart, 17, -1, -1)
        assertEquals(start, inputLogic.connection.expectedSelectionStart)
    }

    private fun swipeFromEnd(byWord: Boolean, suggestions: Boolean, ignoreSelection: Boolean = false) {
        reset()
        latinIME.prefs().edit {
            putBoolean(Settings.PREF_DELETE_SWIPE_WORD_BY_WORD, byWord)
            putBoolean(Settings.PREF_SHOW_SUGGESTIONS, suggestions)
            putBoolean(Settings.PREF_AUTO_CORRECTION, suggestions)
        }
        setText("Hello how are you")
        ignoreSetSelection = ignoreSelection
        val listener = KeyboardActionListenerImpl(latinIME, inputLogic)
        listener.onMoveDeletePointer(if (byWord) -1 else -3)
        listener.onUpWithDeletePointerActive()
        // right after the swipe, before anything reloads the cache (a slow editor doesn't answer that fast)
        if (!ignoreSelection) checkConnectionConsistency()
        handleMessages()
    }

    private fun chainInput(text: String) = text.forEach { input(it.code) }

    private fun input(char: Char) = input(char.code)

    private fun input(codePoint: Int) {
        require(codePoint > 0) { "not a codePoint: $codePoint" }
        val oldBefore = textBeforeCursor
        val oldAfter = textAfterCursor
        val insert = StringUtils.newSingleCodePointString(codePoint)
        val phantomSpaceToInsert = if (spaceState == SpaceState.PHANTOM) " " else ""

        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(codePoint))
        handleMessages()

        if (currentScript != ScriptUtils.SCRIPT_HANGUL // check fails if hangul combiner merges symbols
            && !(codePoint == Constants.CODE_SPACE && oldBefore.lastOrNull() == ' ') // check fails when 2 spaces are converted into a period
            && !latinIME.mInputLogic.suggestedWords.mWillAutoCorrect // autocorrect obviously creates inconsistencies
            ) {
            if (phantomSpaceToInsert.isEmpty())
                assertEquals(java.text.Normalizer.normalize(oldBefore + insert, java.text.Normalizer.Form.NFC), java.text.Normalizer.normalize(textBeforeCursor, java.text.Normalizer.Form.NFC))
            else // in some cases autospace might be suppressed
                assert(oldBefore + phantomSpaceToInsert + insert == textBeforeCursor || oldBefore + insert == textBeforeCursor)
        }
        val cp = if (insert.isNotEmpty()) insert.codePointAt(0) else Constants.NOT_A_CODE
        val isClosingStepOver = latinIME.settings.current.mAutoPairSymbols && latinIME.settings.current.mSpacingAndPunctuations.isClosingSymbolInPair(cp)
        val isOpeningPair = latinIME.settings.current.mAutoPairSymbols && latinIME.settings.current.mSpacingAndPunctuations.getSecondInSymbolPair(cp) != Constants.NOT_A_CODE
        if (!isClosingStepOver && !isOpeningPair) {
            assertEquals(oldAfter, textAfterCursor)
        }
        assertEquals(textBeforeCursor + textAfterCursor, getText())
        checkConnectionConsistency()
    }

    // press and release of the shift key without typing anything in between
    private fun shiftTap() {
        inputLogic.onShiftKeyPressed()
        functionalKeyPress(KeyCode.SHIFT)
    }

    // editorReports = false: the editor has not yet told the keyboard where its cursor is now, like a slow app
    private fun functionalKeyPress(keyCode: Int, isKeyRepeat: Boolean = false, editorReports: Boolean = true) {
        require(keyCode < 0) { "not a functional key code: $keyCode" }
        latinIME.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, keyCode, 0, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isKeyRepeat))
        handleMessages()
        if (editorReports) connection.onEditorReportedSelection(selectionStart)
        checkConnectionConsistency()
    }

    // almost the same as codePoint input, but calls different latinIME function
    private fun input(insert: String) {
        val oldBefore = textBeforeCursor
        val oldAfter = textAfterCursor
        val phantomSpaceToInsert = if (spaceState == SpaceState.PHANTOM) " " else ""

        latinIME.onTextInput(insert)
        handleMessages()

        if (phantomSpaceToInsert.isEmpty())
            assertEquals(oldBefore + insert, textBeforeCursor)
        else // in some cases autospace might be suppressed
            assert(oldBefore + phantomSpaceToInsert + insert == textBeforeCursor || oldBefore + insert == textBeforeCursor)
        assert(oldBefore + insert == textBeforeCursor || "$oldBefore $insert" == textBeforeCursor)
        val cp = if (insert.isNotEmpty()) insert.codePointAt(0) else Constants.NOT_A_CODE
        val isClosingStepOver = latinIME.settings.current.mAutoPairSymbols && latinIME.settings.current.mSpacingAndPunctuations.isClosingSymbolInPair(cp)
        val isOpeningPair = latinIME.settings.current.mAutoPairSymbols && latinIME.settings.current.mSpacingAndPunctuations.getSecondInSymbolPair(cp) != Constants.NOT_A_CODE
        if (!isClosingStepOver && !isOpeningPair) {
            assertEquals(oldAfter, textAfterCursor)
        }
        assertEquals(textBeforeCursor + textAfterCursor, getText())
        checkConnectionConsistency()
    }

    private fun getWordAtCursor() = connection.getWordRangeAtCursor(settingsValues.mSpacingAndPunctuations, currentScript)?.mWord

    private fun setCursorPosition(start: Int, end: Int = start, weirdTextField: Boolean = false) {
        val ei = EditorInfo()
        ei.inputType = currentInputType
        ei.initialSelStart = start
        ei.initialSelEnd = end
        // imeOptions should not matter

        // adjust text in inputConnection first, otherwise fixLyingCursorPosition will move cursor
        // to the end of the text
        val fullText = textBeforeCursor + selectedText + textAfterCursor
        assertEquals(fullText, getText())

        // need to update ic before, otherwise when reloading text cache from ic, ric will load wrong text before cursor
        val oldStart = selectionStart
        val oldEnd = selectionEnd
        selectionStart = start
        selectionEnd = end
        assertEquals(fullText, textBeforeCursor + selectedText + textAfterCursor)

        latinIME.onUpdateSelection(oldStart, oldEnd, start, end, composingStart, composingEnd)
        handleMessages()

        if (weirdTextField) {
            latinIME.mHandler.onStartInput(ei, true) // essentially does nothing
            latinIME.mHandler.onStartInputView(ei, true) // does the thing
            handleMessages()
        }

        assertEquals(fullText, getText())
        assertEquals(start, selectionStart)
        assertEquals(end, selectionEnd)
        checkConnectionConsistency()
    }

    // assumes we have nothing selected
    private fun getCursorPosition(): Int {
        assertEquals(cursor, connection.expectedSelectionStart)
        assertEquals(cursor, connection.expectedSelectionEnd)
        return cursor
    }

    // just sets the text and starts input so connection it set up correctly
    private fun setText(newText: String) {
        text = newText
        selectionStart = newText.length
        selectionEnd = selectionStart
        composingStart = -1
        composingStart = -1

        // we need to start input to notify that something changed
        // restarting is false, so this is seen as a new text field
        val ei = EditorInfo()
        ei.inputType = currentInputType
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        handleMessages() // this is important so the composing span is set correctly
        checkConnectionConsistency()
    }

    // like selecting a suggestion from strip
    private fun pickSuggestion(suggestion: String) {
        val info = SuggestedWordInfo(suggestion, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        latinIME.pickSuggestionManually(info)
        checkConnectionConsistency()
    }

    // only works when autocorrect is on, separator after word is required
    private fun getAutocorrectedWithSpaceAfter(suggestion: String, typedWord: String?) {
        val info = SuggestedWordInfo(suggestion, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        val typedInfo = SuggestedWordInfo(typedWord ?: "", "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        val sw = SuggestedWords(ArrayList(listOf(typedInfo, info)), null, typedInfo, false, true, false, 0, 0)
        latinIME.mInputLogic.setSuggestedWords(sw) // this prepares for autocorrect
        input(' ')
        checkConnectionConsistency()
    }

    private fun glideTypingInput(word: String, vararg otherCandidates: String) {
        val info = SuggestedWordInfo(word, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0)
        val others = otherCandidates.map { SuggestedWordInfo(it, "", 0, 0, Mockito.mock(Dictionary::class.java), 0, 0) }
        val sw = SuggestedWords(ArrayList(listOf(info) + others), null, info, true, false, false, 0, 0)
        latinIME.mInputLogic.setSuggestedWords(sw) // the suggestions are set before the word, as in InputLogicHandler
        latinIME.mInputLogic.onUpdateTailBatchInputCompleted(settingsValues, sw, KeyboardSwitcher.getInstance())
    }

    private fun checkConnectionConsistency() {
        if (InputTypeUtils.isWebEditor(latinIME.currentInputEditorInfo)) return
        // RichInputConnection only has composing text up to cursor, but InputConnection has full composing text
        val expectedConnectionComposingText = if (composingStart == -1 || composingEnd == -1) ""
        else text.substring(composingStart, min(composingEnd, selectionEnd))
        assert(composingText.startsWith(expectedConnectionComposingText))
        // RichInputConnection only returns text up to cursor
        val textBeforeComposingText = if (composingStart == -1) textBeforeCursor else text.substring(0, composingStart)

        println("consistency: $selectionStart, ${connection.expectedSelectionStart}, $selectionEnd, ${connection.expectedSelectionEnd}, $textBeforeComposingText, " +
                "$connectionTextBeforeComposingText, $composingText, $connectionComposingText, $textBeforeCursor, ${connection.getTextBeforeCursor(textBeforeCursor.length, 0)}" +
                ", $textAfterCursor, ${connection.getTextAfterCursor(textAfterCursor.length, 0)}")
        assertEquals(selectionStart, connection.expectedSelectionStart)
        assertEquals(selectionEnd, connection.expectedSelectionEnd)
        assertEquals(textBeforeComposingText, connectionTextBeforeComposingText)
        assertEquals(expectedConnectionComposingText, connectionComposingText)
        assertEquals(textBeforeCursor, connection.getTextBeforeCursor(textBeforeCursor.length, 0).toString())
        assertEquals(textAfterCursor, connection.getTextAfterCursor(textAfterCursor.length, 0).toString())
    }

    private fun getText() =
        connection.getTextBeforeCursor(100, 0).toString() + (connection.getSelectedText(0) ?: "") + connection.getTextAfterCursor(100, 0)

    private fun setInputType(inputType: Int) {
        // set text to actually apply input type
        currentInputType = inputType
        setText(text)
    }

    // always need to handle messages for proper simulation
    private fun handleMessages() {
        while (messages.isNotEmpty()) {
            latinIME.mHandler.handleMessage(messages.first())
            messages.removeAt(0)
        }
        while (delayedMessages.isNotEmpty()) {
            val msg = delayedMessages.first()
            if (msg.what != 2) // MSG_UPDATE_SUGGESTION_STRIP, we want to ignore it because it's irrelevant and has a 500 ms timeout
                latinIME.mHandler.handleMessage(delayedMessages.first())
            delayedMessages.removeAt(0)
            // delayed messages may post further messages, handle before next delayed message
            while (messages.isNotEmpty()) {
                latinIME.mHandler.handleMessage(messages.first())
                messages.removeAt(0)
            }
        }
        assertEquals(0, messages.size)
        assertEquals(0, delayedMessages.size)
    }

    @Test
    fun testReplaceEntireText() {
        reset()
        val connection = latinIME.mInputLogic.connection
        connection.replaceEntireText("Hello World")
        assertEquals("Hello World", text)
        assertEquals("Hello World", connection.getTextBeforeCursor(100, 0)?.toString())
        assertEquals(11, connection.expectedSelectionStart)
        assertEquals(11, connection.expectedSelectionEnd)

        connection.replaceEntireText("Replaced")
        assertEquals("Replaced", text)
        assertEquals("Replaced", connection.getTextBeforeCursor(100, 0)?.toString())
        assertEquals(8, connection.expectedSelectionStart)
        assertEquals(8, connection.expectedSelectionEnd)
    }

    @Test fun `custom AI key result replaces all text while a word is composing`() {
        reset()
        chainInput("hello wor")
        assertEquals("wor", composingText)
        // the result arrives while "wor" is still composing (the user typed during the request)
        latinIME.mInputLogic.insertCustomAiResult("Hello world.", shouldAppend = false, hasSelection = false)
        assertEquals("Hello world.", text)
        assertEquals("", composingText)
        // suggestions for "wor" are gone, picking one can't add it to the result
        assertTrue(latinIME.mInputLogic.suggestedWords.isEmpty)
        // typing continues normally
        chainInput(" ok")
        assertEquals("Hello world. ok", text)
    }

    @Test fun `custom AI key result does not replace text typed during the request`() {
        reset()
        chainInput("hello wor")
        val logic = latinIME.mInputLogic
        logic.applyCustomAiResult("Hello world.", "hello w", shouldAppend = false, hasSelection = false)
        assertEquals("hello wor", text)
        logic.applyCustomAiResult("", "hello wor", shouldAppend = false, hasSelection = false)
        assertEquals("hello wor", text)
        // appending keeps the new text, and unchanged text is replaced
        logic.applyCustomAiResult("Yes.", "hello w", shouldAppend = true, hasSelection = false)
        assertEquals("hello wor\n\nYes.", text)
        logic.applyCustomAiResult("Done", "hello wor\n\nYes.", shouldAppend = false, hasSelection = false)
        assertEquals("Done", text)
        // the selection was given up
        logic.applyCustomAiResult("Other", "Done", shouldAppend = false, hasSelection = true)
        assertEquals("Done", text)
    }

    @Test fun `dictated text does not replace the word being typed`() {
        reset()
        chainInput("hello wor")
        assertEquals("wor", composingText)
        val voice = VoiceInputManager(latinIME, VoicePluginManager(latinIME, checkSignature = false))
        voice.syncRecognizedText("", isFinal = true)
        assertEquals("wor", composingText) // nothing recognized, nothing changes
        voice.syncRecognizedText("Good.", isFinal = true)
        assertEquals("hello wor Good. ", text)
        assertEquals("", composingText)
        assertFalse(composer.isComposingWord())
    }

    @Test fun `only the cancel button removes the live text of a dictation`() {
        val voice = VoiceInputManager(latinIME, VoicePluginManager(latinIME, checkSignature = false))
        val recording = VoiceInputManager::class.java.getDeclaredField("isRecording").apply { isAccessible = true }
            .get(voice) as java.util.concurrent.atomic.AtomicBoolean
        fun dictate() {
            reset()
            chainInput("hello wor")
            recording.set(true)
            voice.syncRecognizedText("Good mor", isFinal = false)
            assertEquals("hello wor Good mor", text)
        }
        dictate()
        voice.discardVoice()
        assertEquals("hello wor ", text)
        dictate()
        voice.cancelVoice() // the keyboard was closed
        assertEquals("hello wor Good mor", text)
    }

    @Test fun `custom AI key result is appended after a composing word`() {
        reset()
        chainInput("hello wor")
        latinIME.mInputLogic.insertCustomAiResult("Answer.", shouldAppend = true, hasSelection = false)
        assertEquals("hello wor\n\nAnswer.", text)
        assertEquals("", composingText)
    }

    @Test fun `custom AI key result is appended at the end of the text, not at the cursor`() {
        reset()
        setText("first line")
        setCursorPosition(5) // after "first"
        latinIME.mInputLogic.insertCustomAiResult("Answer.", shouldAppend = true, hasSelection = false)
        assertEquals("first line\n\nAnswer.", text)
    }

    @Test fun `custom AI key result does not overwrite text selected during the request when appending`() {
        reset()
        setText("first line")
        setCursorPosition(6, 10) // "line", up to the end of the text
        latinIME.mInputLogic.insertCustomAiResult("Answer.", shouldAppend = true, hasSelection = false)
        assertEquals("first line\n\nAnswer.", text)
    }

    @Test fun `custom AI key result replaces the selection`() {
        reset()
        setText("one teh two")
        setCursorPosition(4, 7) // "teh"
        latinIME.mInputLogic.insertCustomAiResult("the", shouldAppend = false, hasSelection = true)
        assertEquals("one the two", text)
    }

    @Test
    fun testCommitTextWithSelection() {
        reset()
        val connection = latinIME.mInputLogic.connection
        connection.replaceEntireText("prefix suffix")
        connection.setSelection(7, 13)
        selectionStart = 7
        selectionEnd = 13
        latinIME.onUpdateSelection(13, 13, 7, 13, -1, -1)

        connection.commitText("replacement", 1)
        assertEquals("prefix replacement", text)
        assertEquals("prefix replacement", connection.getTextBeforeCursor(100, 0)?.toString())
    }

    @Test
    fun testAutoPairSymbols() {
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTO_PAIR_SYMBOLS, true) }
        setText("")
        input('(')
        assertEquals("()", text)
        val connection = latinIME.mInputLogic.connection
        assertEquals(1, connection.expectedSelectionStart)
        assertEquals(1, connection.expectedSelectionEnd)

        // Type inside parentheses
        input('a')
        assertEquals("(a)", text)
        assertEquals(2, connection.expectedSelectionStart)

        // Step over closing bracket
        input(')')
        assertEquals("(a)", text)
        assertEquals(3, connection.expectedSelectionStart)

        // Test backspace deletes both when empty
        setText("")
        input('(')
        assertEquals("()", text)
        assertEquals(1, connection.expectedSelectionStart)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)

        // Test Chinese book quote 《》
        setText("")
        input('《')
        assertEquals("《》", text)
        assertEquals(1, connection.expectedSelectionStart)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)
    }

}

private var currentInputType = InputType.TYPE_CLASS_TEXT
private var inputViewShown = true
private var editorInfoOverride: EditorInfo? = null
private var currentScript = ScriptUtils.SCRIPT_LATIN
// the script the layout set gets once the keyboard is reloaded, like the real keyboard switcher
private var scriptAfterReload: String? = null
private val messages = java.util.concurrent.CopyOnWriteArrayList<Message>() // for latinIME / ShadowInputMethodService, coroutines post from other threads
private val delayedMessages = java.util.concurrent.CopyOnWriteArrayList<Message>() // for latinIME / ShadowInputMethodService, coroutines post from other threads
// inputconnection stuff
private var batchEdit = 0
private var text = ""
private var selectionStart = 0
private var selectionEnd = 0
private var arrowKeysSent = 0
private var delKeysSent = 0
private var ignoreSetSelection = false
private var editorHidesText = false
private var composingStart = -1
private var composingEnd = -1
// convenience for access
private val textBeforeCursor get() = text.substring(0, selectionStart)
private val textAfterCursor get() = text.substring(selectionEnd)
private val selectedText get() = text.substring(selectionStart, selectionEnd)
private val cursor get() = if (selectionStart == selectionEnd) selectionStart else -1

// composingText should return everything, but RichInputConnection.mComposingText only returns up to cursor
private val composingText get() = if (composingStart == -1 || composingEnd == -1) ""
    else text.substring(composingStart, composingEnd)

// essentially this is the text field we're editing in
private val ic = object : InputConnection {
    // pretty clear (though this may be slow depending on the editor)
    // bad return value here is likely the cause for that weird bug improved/fixed by fixIncorrectLength
    override fun getTextBeforeCursor(p0: Int, p1: Int): CharSequence = if (editorHidesText) "" else textBeforeCursor.takeLast(p0)
    // pretty clear (though this may be slow depending on the editor)
    override fun getTextAfterCursor(p0: Int, p1: Int): CharSequence = if (editorHidesText) "" else textAfterCursor.take(p0)
    // pretty clear
    override fun getSelectedText(p0: Int): CharSequence? = if (selectionStart == selectionEnd) null
        else text.substring(selectionStart, selectionEnd)
    // inserts text at cursor (right?), and sets it as composing text
    // this REPLACES currently composing text (even if at a different position)
    // moves the cursor: positive means relative to composing text start, negative means relative to start
    override fun setComposingText(newText: CharSequence, cursor: Int): Boolean {
        // first remove the composing text if any
        if (composingStart != -1 && composingEnd != -1)
            text = text.substring(0, composingStart) + text.substring(composingEnd)
        else // no composing span active, we should remove selected text
            if (selectionStart != selectionEnd) {
                text = textBeforeCursor + textAfterCursor
                selectionEnd = selectionStart
            }
        // then set the new text at old composing start
        // if no composing start, set it at cursor position
        val insertStart = if (composingStart == -1) selectionStart else composingStart
        text = text.substring(0, insertStart) + newText + text.substring(insertStart)
        composingStart = insertStart
        composingEnd = insertStart + newText.length
        // the cursor -1 is not clear in documentation, but
        // "So a value of 1 will always advance you to the position after the full text being inserted"
        // means that 1 must be composingEnd
        selectionStart = if (cursor > 0) composingEnd + cursor - 1
            else -cursor
        selectionEnd = selectionStart
        // todo: this should call InputMethodManager#updateSelection(View, int, int, int, int)
        //  but only after batch edit has ended
        //  this is not used in RichInputMethodManager, but probably ends up in LatinIME.onUpdateSelection
        //  -> DO IT (though it will likely only trigger that belatedSelectionUpdate thing, it might be relevant)
        return true
    }
    override fun setComposingRegion(p0: Int, p1: Int): Boolean {
        println("setComposingRegion, $p0, $p1")
        composingStart = p0
        composingEnd = p1
        return true // never checked
    }
    // sets composing text empty, but doesn't change actual text
    override fun finishComposingText(): Boolean {
        composingStart = -1
        composingEnd = -1
        return true // always true
    }
    // as per documentation: "This behaves like calling setComposingText(text, newCursorPosition) then finishComposingText()"
    override fun commitText(p0: CharSequence, p1: Int): Boolean {
        setComposingText(p0, p1)
        finishComposingText()
        return true // whether we added the text
    }
    // just tells the text field that we add many updated, and that the editor should not
    // send status updates until batch edit ended (not actually used for this simulation)
    override fun beginBatchEdit(): Boolean {
        ++batchEdit
        return true // always true
    }
    // end a batch edit, but maybe there are multiple batch edits happening
    override fun endBatchEdit(): Boolean {
        if (batchEdit > 0)
            return --batchEdit == 0
        return false // returns true if there is still a batch edit ongoing
    }
    // should notify about cursor info containing composing text, selection, ...
    // todo: maybe that could be interesting, implement it?
    override fun requestCursorUpdates(p0: Int): Boolean {
        // we call this, but don't have onUpdateCursorAnchorInfo overridden in latinIME, so it does nothing
        // also currently we don't care about the return value
        return false
    }
    override fun setSelection(p0: Int, p1: Int): Boolean {
        if (ignoreSetSelection) return true
        selectionStart = p0
        selectionEnd = p1
        // todo: call InputMethodService.onUpdateSelection(int, int, int, int, int, int), but only after batch edit is done!
        return true
    }
    // delete beforeLength before cursor position, and afterLength after cursor position
    // chars, not codepoints or glyphs
    // todo: may delete only one half of a surrogate pair, but this should be avoided by RichInputConnection (maybe throw error)
    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        // delete only before or after selection
        text = textBeforeCursor.substring(0, textBeforeCursor.length - beforeLength) +
                text.substring(selectionStart, selectionEnd) +
                textAfterCursor.substring(afterLength)

        // if parts of the composing span are deleted, shorten the span (set end to shorter)
        if (selectionStart <= composingStart) {
            composingStart -= beforeLength // is this correct?
            composingEnd -= beforeLength
        } else if (selectionStart <= composingEnd) {
            composingEnd -= beforeLength // is this correct?
        }
        if (selectionEnd <= composingStart) {
            composingStart -= afterLength
            composingEnd -= afterLength
        } else if (selectionEnd <= composingEnd) {
            composingEnd -= afterLength
        }
        // update selection
        selectionStart -= beforeLength
        selectionEnd -= beforeLength
        return true
    }
    override fun sendKeyEvent(p0: KeyEvent): Boolean {
        if (p0.action != KeyEvent.ACTION_DOWN) return true // only change the text on key down, like RichInputConnection does
        if (p0.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) arrowKeysSent++
        if (p0.keyCode == KeyEvent.KEYCODE_DEL) {
            delKeysSent++
            if (selectionEnd == 0) return true // nothing to delete
            if (selectedText.isEmpty()) {
                text = text.substring(0, selectionStart - 1) + text.substring(selectionEnd)
                selectionStart -= 1
            } else {
                text = text.substring(0, selectionStart) + text.substring(selectionEnd)
            }
            selectionEnd = selectionStart
            return true
        }
        val textToAdd = when (p0.keyCode) {
            KeyEvent.KEYCODE_ENTER -> "\n"
            KeyEvent.KEYCODE_DEL -> null
            KeyEvent.KEYCODE_UNKNOWN -> p0.characters
            else -> StringUtils.newSingleCodePointString(p0.unicodeChar)
        }
        if (textToAdd != null) {
            text = text.substring(0, selectionStart) + textToAdd + text.substring(selectionEnd)
            selectionStart += textToAdd.length
            selectionEnd = selectionStart
            composingStart = -1
            composingEnd = -1
        }
        return true
    }
    // implementation is only to work with getTextBeforeCursorAndDetectLaggyConnection
    override fun getExtractedText(p0: ExtractedTextRequest?, p1: Int): ExtractedText? {
        if (editorHidesText) return null
        return ExtractedText().also {
            it.startOffset = 0
            it.selectionStart = selectionStart
            it.selectionEnd = selectionEnd
        }
    }
    // only effect is flashing, so whatever...
    override fun commitCorrection(p0: CorrectionInfo?): Boolean = true
    // implement only when necessary
    override fun getCursorCapsMode(p0: Int): Int = TODO("Not yet implemented")
    override fun deleteSurroundingTextInCodePoints(p0: Int, p1: Int): Boolean = TODO("Not yet implemented")
    override fun commitCompletion(p0: CompletionInfo?): Boolean = TODO("Not yet implemented")
    override fun performEditorAction(p0: Int): Boolean = true
    override fun performContextMenuAction(p0: Int): Boolean {
        if (p0 == android.R.id.selectAll) {
            selectionStart = 0
            selectionEnd = text.length
            return true
        }
        return false
    }
    override fun clearMetaKeyStates(p0: Int): Boolean = TODO("Not yet implemented")
    override fun reportFullscreenMode(p0: Boolean): Boolean = TODO("Not yet implemented")
    override fun performPrivateCommand(p0: String?, p1: Bundle?): Boolean = TODO("Not yet implemented")
    override fun getHandler(): Handler = TODO("Not yet implemented")
    override fun closeConnection() = TODO("Not yet implemented")
    override fun commitContent(p0: InputContentInfo, p1: Int, p2: Bundle?): Boolean = TODO("Not yet implemented")
}

// Shadows are handled by Robolectric. @Implementation overrides built-in functionality.
// This is used for avoiding crashes (LocaleManagerCompat, InputMethodManager, KeyboardSwitcher)
// and for simulating system stuff (InputMethodService for controlling the InputConnection, which
// more or less is the contents of the text field), and for setting the current script in
// KeyboardSwitcher without having to care about InputMethodSubtypes

// could also extend LatinIME, it's not final anyway
@Implements(InputMethodService::class)
class ShadowInputMethodService {
    @Implementation
    fun getCurrentInputEditorInfo() = editorInfoOverride ?: EditorInfo().apply {
        inputType = currentInputType
        // anything else?
    }
    @Implementation
    fun getCurrentInputConnection() = ic
    @Implementation
    fun isInputViewShown() = inputViewShown // if false, selection updates do nothing without a physical keyboard
}

@Implements(Handler::class)
class ShadowHandler {
    @Implementation
    fun sendMessage(message: Message) {
        messages.add(message)
    }
    @Implementation
    fun sendMessageDelayed(message: Message, delay: Long) {
        delayedMessages.add(message)
    }
}

@Implements(KeyboardSwitcher::class)
class ShadowKeyboardSwitcher {
    companion object {
        // stands in for the on-screen keyboard in tests that have no keyboard view
        var keyboard: Keyboard? = null
    }

    @RealObject
    private lateinit var switcher: KeyboardSwitcher

    @Implementation
    fun getKeyboard(): Keyboard? = keyboard ?: switcher.activeMainKeyboardView?.keyboard

    @Implementation
    // basically only needed for null check
    fun getMainKeyboardView(): MainKeyboardView = Mockito.mock(MainKeyboardView::class.java)
    @Implementation
    // only affects view
    fun setKeyboard(keyboardId: Int, toggleState: KeyboardSwitcher.KeyboardSwitchState) = Unit
    @Implementation
    // only affects view
    fun setOneHandedModeEnabled(enabled: Boolean) = Unit
    @Implementation
    fun getCurrentKeyboardScript() = currentScript
    @Implementation
    fun reloadMainKeyboard() {
        scriptAfterReload?.let { currentScript = it }
        scriptAfterReload = null
    }
}

@Implements(DictionaryFacilitatorImpl::class)
class ShadowFacilitator2 {
    @Implementation
    fun addToUserHistory(suggestion: String, wasAutoCapitalized: Boolean,
                         ngramContext: NgramContext, timeStampInSeconds: Long,
                         blockPotentiallyOffensive: Boolean) {
        lastAddedWord = suggestion
        lastNgramContext = ngramContext.extractPrevWordsContext()
        addedWords.add(suggestion)
        ngramContexts.add(lastNgramContext)
    }
    @Implementation
    fun isValidSpellingWord(word: String) = word in validWords
    @Implementation
    fun recordGestureCorrection(picked: String, replaced: String) {
        gestureCorrections.add(picked to replaced)
    }
    companion object {
        val validWords = mutableSetOf<String>()
        val gestureCorrections = mutableListOf<Pair<String, String>>()
        var lastAddedWord = ""
        var lastNgramContext = ""
        val addedWords = mutableListOf<String>()
        val ngramContexts = mutableListOf<String>()
    }
}
