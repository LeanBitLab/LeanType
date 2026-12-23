// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.SparseArray
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodSubtype
import android.view.inputmethod.TextBoundsInfo
import androidx.annotation.RequiresApi
import androidx.core.util.forEach
import helium314.keyboard.event.Event
import helium314.keyboard.event.HangulEventDecoder
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.event.HardwareEventDecoder
import helium314.keyboard.event.HardwareKeyboardEventDecoder
import helium314.keyboard.event.PhysicalKeyboardLayouts
import helium314.keyboard.keyboard.emoji.EmojiCategory
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.EmojiAltPhysicalKeyDetector
import helium314.keyboard.latin.LastComposedWord
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.PhysicalKeyChoices
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.cjk.CjkInputManager
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.common.combiningRange
import helium314.keyboard.latin.common.loopOverCodePoints
import helium314.keyboard.latin.common.loopOverCodePointsBackwards
import helium314.keyboard.latin.define.ProductionFlags
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.style.UnicodeStyleEngine
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.VisualLines
import kotlin.math.abs
import kotlin.math.min

class KeyboardActionListenerImpl(private val latinIME: LatinIME, private val inputLogic: InputLogic) : KeyboardActionListener {

    private val connection = inputLogic.connection
    private val emojiAltPhysicalKeyDetector by lazy { EmojiAltPhysicalKeyDetector(latinIME.resources) }

    // We expect to have only one decoder in almost all cases, hence the default capacity of 1.
    // If it turns out we need several, it will get grown seamlessly.
    private val hardwareEventDecoders: SparseArray<HardwareEventDecoder> = SparseArray(1)

    private val keyboardSwitcher = KeyboardSwitcher.getInstance()
    private val settings = Settings.getInstance()
    private val audioAndHapticFeedbackManager = AudioAndHapticFeedbackManager.getInstance()

    // language slide state
    private var initialSubtype: InputMethodSubtype? = null
    private var subtypeSwitchCount = 0

    // space swipe state
    private var isSpaceSwipeActive = false
    private var cursorMoveStepCount = 0

    override fun onPressKey(primaryCode: Int, repeatCount: Int, isSinglePointer: Boolean, hapticEvent: HapticEvent) {
        metaOnPressKey(primaryCode)
        if (primaryCode == KeyCode.SHIFT) inputLogic.onShiftKeyPressed()
        keyboardSwitcher.onPressKey(primaryCode, isSinglePointer, latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState)
        // we need to use LatinIME for handling of key-down audio and haptics
        latinIME.hapticAndAudioFeedback(primaryCode, repeatCount, hapticEvent)
    }

    override fun onLongPressKey(primaryCode: Int) {
        metaOnLongPressKey(primaryCode)
        performHapticFeedback(HapticEvent.KEY_LONG_PRESS)
    }

    override fun onReleaseKey(primaryCode: Int, withSliding: Boolean) {
        metaOnReleaseKey(primaryCode)
        keyboardSwitcher.onReleaseKey(primaryCode, withSliding, latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState)
    }

    private val mConsumedPhysicalKeys = HashSet<Int>()
    private val mRemappedShortcutKeys = HashMap<Int, Int>()

    private class HeldKey(val keyCode: Int, val deviceId: Int, val codePoint: Int, val cursor: Int, val editorInfo: EditorInfo?)

    // the last physical key press that typed a letter, until it repeats or another key goes down
    private var mLongPressCandidate: HeldKey? = null
    // the held key whose choices are shown, its further repeats are swallowed
    // not KEYCODE_UNKNOWN for "none": unmapped hardware buttons send that, and must keep repeating
    private var mChoicesKeyCode: Int? = null

    /** @return true if the event is a repeat that must not type anything */
    private fun handlePhysicalLongPress(keyCode: Int, keyEvent: KeyEvent): Boolean {
        if (keyEvent.repeatCount == 0) {
            mLongPressCandidate = null
            if (keyCode == mChoicesKeyCode) mChoicesKeyCode = null
            return false
        }
        if (keyCode == mChoicesKeyCode) return true
        val candidate = mLongPressCandidate ?: return false
        mLongPressCandidate = null // only the first repeat counts as the long press
        if (keyEvent.repeatCount != 1 || candidate.keyCode != keyCode || candidate.deviceId != keyEvent.deviceId)
            return false
        // the cursor or the text field changed, so the letter before the cursor may be another one
        if (candidate.cursor != connection.expectedSelectionStart
            || candidate.editorInfo !== latinIME.currentInputEditorInfo
        ) return false
        // symbols, emoji and numpad layouts don't have the letter keys, so they give no choices
        val keyboard = keyboardSwitcher.keyboard?.takeIf { it.mId.isAlphabetKeyboard } ?: return false
        val choices = PhysicalKeyChoices.find(keyboard.sortedKeys, candidate.codePoint, keyboard.mId.locale)
        if (!latinIME.showPhysicalKeyChoices(candidate.codePoint, choices)) return false
        mChoicesKeyCode = keyCode
        return true
    }

    private fun rememberLongPressCandidate(keyEvent: KeyEvent, event: Event) {
        if (!settings.current.mPhysicalKeyLongPressPopup || keyEvent.repeatCount != 0) return
        if (keyEvent.isCtrlPressed || keyEvent.isAltPressed || keyEvent.isMetaPressed) return
        // in these cases the key doesn't type straight into the text field
        if (keyboardSwitcher.isGifPickerShowing || settings.current.mLocale.language == "ko") return
        if (CjkInputManager.getInstance(latinIME).isCjkSubtypeActive(RichInputMethodManager.getInstance().currentSubtype)) return
        if (event.codePoint <= ' '.code) return
        mLongPressCandidate = HeldKey(keyEvent.keyCode, keyEvent.deviceId, event.codePoint,
            connection.expectedSelectionStart, latinIME.currentInputEditorInfo)
    }

    private fun isUnhandledNavigationKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_MOVE_HOME,
        KeyEvent.KEYCODE_MOVE_END,
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_FORWARD_DEL -> true
        else -> false
    }

    override fun onKeyUp(keyCode: Int, keyEvent: KeyEvent): Boolean {
        emojiAltPhysicalKeyDetector.onKeyUp(keyEvent)
        if (keyCode == mChoicesKeyCode) mChoicesKeyCode = null
        if (keyCode == mLongPressCandidate?.keyCode) mLongPressCandidate = null
        if (!ProductionFlags.IS_HARDWARE_KEYBOARD_SUPPORTED)
            return false

        val remappedCode = mRemappedShortcutKeys.remove(keyCode)
        if (remappedCode != null) {
            val eventTime = SystemClock.uptimeMillis()
            connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, remappedCode, keyEvent.repeatCount, keyEvent.metaState, keyEvent.deviceId, keyEvent.scanCode, keyEvent.flags, keyEvent.source))
            return true
        }

        if (mConsumedPhysicalKeys.remove(keyCode)) {
            return true
        }
        return false
    }

    override fun onKeyDown(keyCode: Int, keyEvent: KeyEvent): Boolean {
        emojiAltPhysicalKeyDetector.onKeyDown(keyEvent)
        if (!ProductionFlags.IS_HARDWARE_KEYBOARD_SUPPORTED)
            return false

        if (handlePhysicalLongPress(keyCode, keyEvent)) return true

        if (keyboardSwitcher.isShowingEmojiPalettes) {
            val emojiPalettesView = keyboardSwitcher.emojiPalettesView
            if (emojiPalettesView != null && emojiPalettesView.onHardwareKeyEvent(keyCode, keyEvent)) {
                mConsumedPhysicalKeys.add(keyCode)
                return true
            }
        }

        if (isUnhandledNavigationKey(keyCode) && inputLogic.isComposingWord) {
            inputLogic.finishInput()
        }

        val mode = settings.current.mPhysicalKeyboardSuggestionShortcuts
        val isShowingChoices = latinIME.isShowingPhysicalKeyChoices
        // only for the choices of a held key, otherwise Alt must keep typing the digit
        val altDigitPos = if (!isShowingChoices) null
            else PhysicalKeyChoices.altDigitPosition(mode, keyEvent.isAltPressed, keyEvent.isCtrlPressed, keyEvent.unicodeChar)
        val isNumberKey = keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9
        if (mode != "disabled" && (isNumberKey || altDigitPos != null)) {
            val visualPos = altDigitPos ?: (keyCode - KeyEvent.KEYCODE_1)
            val isMatchingTrigger = altDigitPos != null || when (mode) {
                "alt" -> keyEvent.isAltPressed && !keyEvent.isCtrlPressed
                "ctrl" -> keyEvent.isCtrlPressed && !keyEvent.isAltPressed
                "number" -> inputLogic.isComposingWord || (keyboardSwitcher.suggestionStripView?.visibility == android.view.View.VISIBLE)
                else -> false
            }
            if (isMatchingTrigger) {
                val picked = keyboardSwitcher.suggestionStripView?.pickSuggestionByVisualPosition(visualPos) ?: false
                if (picked) {
                    mConsumedPhysicalKeys.add(keyCode)
                    // repeats of the shortcut must not type anything after the choice
                    if (isShowingChoices) mChoicesKeyCode = keyCode
                    return true
                }
            }
        }

        // another key keeps the typed letter. Not a modifier, which may be the start of a selection shortcut
        if (keyEvent.repeatCount == 0 && !KeyEvent.isModifierKey(keyCode)) latinIME.dismissPhysicalKeyChoices()

        val physicalLayoutPref = settings.current.mPhysicalKeyboardLayout
        val targetLayoutName = if (physicalLayoutPref == Defaults.PREF_PHYSICAL_KEYBOARD_LAYOUT) {
            val subtype = keyboardSwitcher.keyboard?.mId?.mSubtype ?: RichInputMethodManager.getInstance().currentSubtype
            subtype.mainLayoutName
        } else if (physicalLayoutPref == "system_default") {
            null
        } else {
            physicalLayoutPref
        }

        if (targetLayoutName != null && keyEvent.isCtrlPressed && keyCode != KeyEvent.KEYCODE_SPACE) {
            val remappedCode = PhysicalKeyboardLayouts.remapKeyCodeForShortcuts(keyCode, targetLayoutName)
            if (remappedCode != keyCode) {
                mRemappedShortcutKeys[keyCode] = remappedCode
                val eventTime = SystemClock.uptimeMillis()
                connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, remappedCode, keyEvent.repeatCount, keyEvent.metaState, keyEvent.deviceId, keyEvent.scanCode, keyEvent.flags, keyEvent.source))
                return true
            }
        }

        val event: Event
        if (settings.current.mLocale.language == "ko") { // todo: this does not appear to be the right place
            val subtype = keyboardSwitcher.keyboard?.mId?.mSubtype ?: RichInputMethodManager.getInstance().currentSubtype
            event = HangulEventDecoder.decodeHardwareKeyEvent(subtype, keyEvent) {
                getHardwareKeyEventDecoder(keyEvent.deviceId).decodeHardwareKey(keyEvent, targetLayoutName)
            }
        } else {
            event = getHardwareKeyEventDecoder(keyEvent.deviceId).decodeHardwareKey(keyEvent, targetLayoutName)
        }

        if (event.isHandled) {
            latinIME.onEvent(event)
            mConsumedPhysicalKeys.add(keyCode)
            rememberLongPressCandidate(keyEvent, event)
            return true
        }
        return false
    }

    // An arrow key at the edge of the text moves the focus out of the field (#891, #1158)
    private fun isArrowLeavingText(code: Int): Boolean {
        // apps without real text input (terminals) need every arrow, and a selection collapses or extends instead
        if (settings.current.mInputAttributes.mInputType == InputType.TYPE_NULL || connection.hasSelection()) return false
        val before = connection.getTextBeforeCursorFromEditor(TEXT_EDGE_LOOKUP)
        val after = connection.getTextAfterCursor(TEXT_EDGE_LOOKUP, 0)
        return leavesText(code, before, after, RichInputMethodManager.getInstance().currentSubtype.isRtlSubtype)
    }

    override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
        val isArrow = primaryCode == KeyCode.ARROW_LEFT || primaryCode == KeyCode.ARROW_RIGHT || primaryCode == KeyCode.ARROW_UP || primaryCode == KeyCode.ARROW_DOWN
        if (isArrow) {
            if (isArrowLeavingText(primaryCode)) return
            val isSelecting = keyboardSwitcher.keyboard?.mId?.isAlphabetShiftedManually == true || sPersistentSelectionModeActive
            if (isSelecting) {
                val androidKeyCode = when (primaryCode) {
                    KeyCode.ARROW_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                    KeyCode.ARROW_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                    KeyCode.ARROW_UP -> KeyEvent.KEYCODE_DPAD_UP
                    KeyCode.ARROW_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
                    else -> 0
                }
                if (androidKeyCode != 0) {
                    val eventTime = android.os.SystemClock.uptimeMillis()
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, androidKeyCode, 0, KeyEvent.META_SHIFT_ON))
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, androidKeyCode, 0, KeyEvent.META_SHIFT_ON))
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
                }
                return
            }
        }
        when (primaryCode) {
            KeyCode.TOGGLE_SELECTION_MODE -> {
                if (sPersistentSelectionModeActive || connection.hasSelection()) {
                    val hadSelection = connection.hasSelection()
                    val selEnd = maxOf(connection.expectedSelectionStart, connection.expectedSelectionEnd)
                    sPersistentSelectionModeActive = false
                    if (hadSelection && selEnd >= 0) {
                        connection.setSelection(selEnd, selEnd)
                    }
                } else {
                    sPersistentSelectionModeActive = true
                }
                keyboardSwitcher.mainKeyboardView?.invalidateAllKeys()
                keyboardSwitcher.suggestionStripView?.updateToolbarButtonsActivatedState()
                return
            }
            KeyCode.ALPHA -> {
                val returnToTextEdit = keyboardSwitcher.takeReturnToTextEdit()
                sPersistentTextEditModeActive = returnToTextEdit
                sPersistentSelectionModeActive = false
                if (returnToTextEdit) keyboardSwitcher.showTextEditView() else keyboardSwitcher.hideTextEditView()
                keyboardSwitcher.suggestionStripView?.updateToolbarButtonsActivatedState()
            }
            KeyCode.HANDWRITING -> {
                if (keyboardSwitcher.isHandwritingShowing) {
                    keyboardSwitcher.setAlphabetKeyboard()
                } else {
                    keyboardSwitcher.setHandwritingKeyboard()
                }
                return
            }
            KeyCode.OCR -> {
                if (keyboardSwitcher.isOcrShowing) {
                    keyboardSwitcher.hideOcrPanels()
                } else {
                    keyboardSwitcher.showOcrCamera()
                }
                return
            }
            KeyCode.GIF -> {
                if (keyboardSwitcher.isGifPickerShowing) {
                    keyboardSwitcher.setAlphabetKeyboard()
                } else {
                    keyboardSwitcher.setGifPickerKeyboard()
                }
                return
            }
            KeyCode.UNICODE_PANEL -> {
                if (keyboardSwitcher.isShowingEmojiPalettes && keyboardSwitcher.emojiPalettesView?.currentCategoryId == EmojiCategory.ID_UNICODE_SYMBOLS) {
                    keyboardSwitcher.setAlphabetKeyboard()
                } else {
                    keyboardSwitcher.setUnicodeSymbolsKeyboard()
                }
                return
            }
            KeyCode.RESET_FONT_STYLE -> {
                UnicodeStyleEngine.clearActiveLiveStyle()
                keyboardSwitcher.suggestionStripView?.updateToolbarButtonsActivatedState()
                android.widget.Toast.makeText(latinIME, latinIME.getString(R.string.style_active_none), android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            KeyCode.TOGGLE_AUTOCORRECT -> return settings.toggleAutoCorrect()
            KeyCode.TOGGLE_AUTO_CAP, KeyCode.TOGGLE_FORCE_AUTO_CAPS -> {
                if (primaryCode == KeyCode.TOGGLE_AUTO_CAP) settings.toggleAutoCapitalization()
                else settings.toggleForceAutoCapitalization()
                // An automatic shift refresh must not consume an explicit one-shot Shift.
                if (keyboardSwitcher.keyboard?.mId?.isAlphabetShiftedManually != true) {
                    keyboardSwitcher.requestUpdatingShiftState(latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState)
                }
                keyboardSwitcher.suggestionStripView?.updateToolbarButtonsActivatedState()
                return
            }
            KeyCode.TOGGLE_INCOGNITO_MODE -> {
                settings.toggleAlwaysIncognitoMode()
                // Invalidate keyboard to update spacebar incognito icon immediately
                keyboardSwitcher.mainKeyboardView?.invalidateAllKeys()
                return
            }
            KeyCode.TOGGLE_TOUCHPAD_MODE -> {
                PointerTracker.sPersistentTouchpadModeActive = !PointerTracker.sPersistentTouchpadModeActive
                if (PointerTracker.sPersistentTouchpadModeActive) {
                    sPersistentTextEditModeActive = false
                    // the touchpad selects while select mode is on, as the arrow keys do
                    keyboardSwitcher.hideTextEditView(keepSelectionMode = true)
                    
                    val touchpadView = keyboardSwitcher.touchpadView
                    if (touchpadView != null) {
                        setupTouchpadListener(touchpadView)
                        keyboardSwitcher.showTouchpadView()
                    }
                } else {
                    deactivateSelectionMode()
                    keyboardSwitcher.hideTouchpadView()
                }
                return
            }
            KeyCode.TOGGLE_TEXT_EDIT_MODE -> {
                sPersistentTextEditModeActive = !sPersistentTextEditModeActive
                if (sPersistentTextEditModeActive) {
                    PointerTracker.sPersistentTouchpadModeActive = false
                    keyboardSwitcher.hideTouchpadView()
                    keyboardSwitcher.showTextEditView()
                } else {
                    keyboardSwitcher.hideTextEditView()
                }
                return
            }
            KeyCode.FORWARD_DELETE -> {
                if (inputLogic.isComposingWord) {
                    inputLogic.finishInput()
                }
                val connection = inputLogic.connection
                val hadSelection = connection.hasSelection()
                if (hadSelection) {
                    connection.commitText("", 1)
                    deactivateSelectionMode()
                } else if (connection.hasTextAfterCursor()) {
                    val after = connection.getTextAfterCursor(2, 0)
                    // both halves of an emoji
                    connection.deleteSurroundingText(0, if (after.isNullOrEmpty()) 1 else Character.charCount(Character.codePointAt(after, 0)))
                } else {
                    val eventTime = android.os.SystemClock.uptimeMillis()
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_FORWARD_DEL, 0, 0))
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_FORWARD_DEL, 0, 0))
                }
                return
            }
            KeyCode.SHIFT -> {
                if (keyboardSwitcher.keyboard?.mId?.mElementId == KeyboardId.ELEMENT_TEXT_EDIT || sPersistentTextEditModeActive) {
                    if (inputLogic.connection.hasSelection()) {
                        inputLogic.onCodeInput(settings.current, Event.createSoftwareKeypressEvent(KeyCode.SHIFT, 0, 0, 0, false), keyboardSwitcher.keyboardShiftMode, latinIME.mHandler)
                    } else {
                        sPersistentSelectionModeActive = !sPersistentSelectionModeActive
                        keyboardSwitcher.mainKeyboardView?.invalidateAllKeys()
                        keyboardSwitcher.suggestionStripView?.updateToolbarButtonsActivatedState()
                    }
                    return
                }
            }
            KeyCode.CAPS_LOCK -> {
                if (keyboardSwitcher.keyboard?.mId?.mElementId == KeyboardId.ELEMENT_TEXT_EDIT || sPersistentTextEditModeActive) {
                    if (inputLogic.connection.hasSelection()) {
                        inputLogic.onCodeInput(settings.current, Event.createSoftwareKeypressEvent(KeyCode.SHIFT, 0, 0, 0, false), keyboardSwitcher.keyboardShiftMode, latinIME.mHandler)
                    } else {
                        sPersistentSelectionModeActive = true
                        keyboardSwitcher.mainKeyboardView?.invalidateAllKeys()
                        keyboardSwitcher.suggestionStripView?.updateToolbarButtonsActivatedState()
                    }
                    return
                }
            }
            KeyCode.DELETE_WORD -> {
                val connection = inputLogic.connection
                val eventTime = android.os.SystemClock.uptimeMillis()
                connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, 0, KeyEvent.META_CTRL_ON))
                connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL, 0, KeyEvent.META_CTRL_ON))
                return
            }
            KeyCode.FORWARD_DELETE_WORD -> {
                if (inputLogic.isComposingWord) {
                    inputLogic.finishInput()
                }
                val connection = inputLogic.connection
                val hadSelection = connection.hasSelection()
                if (hadSelection) {
                    connection.commitText("", 1)
                    deactivateSelectionMode()
                } else {
                    val eventTime = android.os.SystemClock.uptimeMillis()
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_FORWARD_DEL, 0, KeyEvent.META_CTRL_ON))
                    connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_FORWARD_DEL, 0, KeyEvent.META_CTRL_ON))
                }
                return
            }
            KeyCode.CLIPBOARD_COPY_ALL -> {
                inputLogic.onCodeInput(settings.current, Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_SELECT_ALL, 0, 0, 0, false), keyboardSwitcher.keyboardShiftMode, latinIME.mHandler)
                inputLogic.onCodeInput(settings.current, Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_COPY, 0, 0, 0, false), keyboardSwitcher.keyboardShiftMode, latinIME.mHandler)
                return
            }
        }
        val mkv = keyboardSwitcher.mainKeyboardView
        val keyX = mkv?.getKeyX(x) ?: x
        val keyY = mkv?.getKeyY(y) ?: y

        val isEditingNav = primaryCode == KeyCode.WORD_LEFT || primaryCode == KeyCode.WORD_RIGHT
                || primaryCode == KeyCode.MOVE_START_OF_PAGE || primaryCode == KeyCode.MOVE_END_OF_PAGE
                || primaryCode == KeyCode.MOVE_START_OF_LINE || primaryCode == KeyCode.MOVE_END_OF_LINE
                || primaryCode == KeyCode.PAGE_UP || primaryCode == KeyCode.PAGE_DOWN
        val eventMetaState = if (isEditingNav && (keyboardSwitcher.keyboard?.mId?.isAlphabetShiftedManually == true || sPersistentSelectionModeActive)) {
            metaState or KeyEvent.META_SHIFT_ON
        } else {
            metaState
        }

        // checking if the character is a combining accent
        val event = if (primaryCode in combiningRange) { // todo: should this be done later, maybe in inputLogic?
            Event.createSoftwareDeadEvent(primaryCode, 0, eventMetaState, keyX, keyY, null)
        } else {
            Event.createSoftwareKeypressEvent(primaryCode, eventMetaState, keyX, keyY, isKeyRepeat)
        }
        latinIME.onEvent(event)
        metaAfterCodeInput(primaryCode)
    }

    override fun onTextInput(text: String?) = latinIME.onTextInput(text)

    override fun onImageSelected(imageUri: String) = latinIME.onImageSelected(imageUri)

    override fun onStartBatchInput() = latinIME.onStartBatchInput()

    override fun onUpdateBatchInput(batchPointers: InputPointers) = latinIME.onUpdateBatchInput(batchPointers)

    override fun onEndBatchInput(batchPointers: InputPointers) = latinIME.onEndBatchInput(batchPointers)

    override fun onCancelBatchInput() = latinIME.onCancelBatchInput()

    // User released a finger outside any key
    override fun onCancelInput() { }

    override fun onFinishSlidingInput() =
        keyboardSwitcher.onFinishSlidingInput(latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState)

    override fun onCustomRequest(requestCode: Int): Boolean {
        if (requestCode == Constants.CUSTOM_CODE_SHOW_INPUT_METHOD_PICKER) {
            return latinIME.showInputPickerDialog()
        }
        if (requestCode == Constants.CUSTOM_CODE_SWITCH_LANGUAGE) {
            latinIME.switchToNextSubtype()
            return true
        }
        if (requestCode == KeyboardActionListener.CODE_TOUCHPAD_ON) {
            isSpaceSwipeActive = true
            latinIME.isCursorGestureActive = true
            latinIME.mHandler.cancelResumeSuggestions()
            inputLogic.finishInput()
            keyboardSwitcher.mainKeyboardView?.animate()?.cancel()
            keyboardSwitcher.mainKeyboardView?.alpha = 0.5f
            return true
        }
        if (requestCode == KeyboardActionListener.CODE_TOUCHPAD_OFF) {
            isSpaceSwipeActive = false
            latinIME.isCursorGestureActive = false
            inputLogic.restartSuggestionsOnWordTouchedByCursor(settings.current)
            keyboardSwitcher.mainKeyboardView?.animate()?.cancel()
            keyboardSwitcher.mainKeyboardView?.alpha = 1.0f
            return true
        }
        return false
    }

    override fun onHorizontalSpaceSwipe(steps: Int): Boolean {
        if (keyboardSwitcher.isGifPickerShowing) {
            val rtl = RichInputMethodManager.getInstance().currentSubtype.isRtlSubtype
            val moveSteps = if (rtl) -steps else steps
            val moved = keyboardSwitcher.onGifMoveCursor(moveSteps)
            if (moved) {
                performHapticFeedback(HapticEvent.GESTURE_MOVE)
            }
            return true
        }
        val action = if (selectionModeBeforeSwipe != null) KeyboardActionListener.SWIPE_MOVE_CURSOR
            else Settings.getValues().mSpaceSwipeHorizontal
        return when (action) {
            KeyboardActionListener.SWIPE_MOVE_CURSOR -> onMoveCursorHorizontally(steps)
            KeyboardActionListener.SWIPE_SWITCH_LANGUAGE -> onLanguageSlide(steps)
            KeyboardActionListener.SWIPE_TOGGLE_NUMPAD -> toggleNumpad(false, false)
            else -> false
        }
    }

    override fun onVerticalSpaceSwipe(steps: Int, action: Int): Boolean {
        if (keyboardSwitcher.isGifPickerShowing || keyboardSwitcher.isShowingClipboardHistory || keyboardSwitcher.isShowingEmojiPalettes) return true
        return when (action) {
            KeyboardActionListener.SWIPE_MOVE_CURSOR -> onMoveCursorVertically(steps)
            KeyboardActionListener.SWIPE_SWITCH_LANGUAGE -> onLanguageSlide(steps, isVertical = true)
            KeyboardActionListener.SWIPE_TOGGLE_NUMPAD -> toggleNumpad(false, false)
            KeyboardActionListener.SWIPE_HIDE_KEYBOARD -> {
                latinIME.requestHideSelf(0)
                true
            }
            KeyboardActionListener.SWIPE_TOUCHPAD_MODE -> {
                // Activate touchpad mode - the actual cursor movement will be handled in PointerTracker
                isSpaceSwipeActive = true
                latinIME.isCursorGestureActive = true
                latinIME.mHandler.cancelResumeSuggestions()
                inputLogic.finishInput()
                PointerTracker.setTouchpadModeActive(true)
                true
            }
            // selection mode for as long as the finger is down, the horizontal swipe then extends the selection
            KeyboardActionListener.SWIPE_SELECT_TEXT -> {
                selectionModeBeforeSwipe = sPersistentSelectionModeActive
                sPersistentSelectionModeActive = true
                performHapticFeedback(HapticEvent.GESTURE_MOVE)
                true
            }
            else -> false
        }
    }

    /** non-null while a space swipe selects text: whether selection mode was on before it */
    private var selectionModeBeforeSwipe: Boolean? = null

    override fun onEndSpaceSwipe(){
        selectionModeBeforeSwipe?.let { sPersistentSelectionModeActive = it }
        selectionModeBeforeSwipe = null
        initialSubtype = null
        subtypeSwitchCount = 0
        cursorMoveStepCount = 0
        if (keyboardSwitcher.isGifPickerShowing) {
            return
        }
        if (isSpaceSwipeActive || latinIME.isCursorGestureActive) {
            isSpaceSwipeActive = false
            latinIME.isCursorGestureActive = false
            inputLogic.restartSuggestionsOnWordTouchedByCursor(settings.current)
        }
    }

    override fun onFullKeyboardSwipe(steps: Int, action: Int): Boolean = when (action) {
        KeyboardActionListener.SWIPE_MOVE_CURSOR -> onMoveCursorHorizontally(steps)
        KeyboardActionListener.SWIPE_SWITCH_LANGUAGE -> {
            var switched = onLanguageSlide(steps, isVertical = true)
            if (!switched) {
                latinIME.switchToNextSubtype()
                switched = true
            }
            if (switched) {
                audioAndHapticFeedbackManager.performHapticAndAudioFeedback(
                    KeyCode.NOT_SPECIFIED, keyboardSwitcher.mainKeyboardView, HapticEvent.KEY_PRESS
                )
            }
            switched
        }
        KeyboardActionListener.SWIPE_TOGGLE_NUMPAD -> {
            audioAndHapticFeedbackManager.performHapticAndAudioFeedback(
                KeyCode.NOT_SPECIFIED, keyboardSwitcher.mainKeyboardView, HapticEvent.KEY_PRESS
            )
            toggleNumpad(false, false)
        }
        KeyboardActionListener.SWIPE_HIDE_KEYBOARD -> {
            audioAndHapticFeedbackManager.performHapticAndAudioFeedback(
                KeyCode.NOT_SPECIFIED, keyboardSwitcher.mainKeyboardView, HapticEvent.KEY_PRESS
            )
            latinIME.requestHideSelf(0)
            true
        }
        KeyboardActionListener.SWIPE_DELETE_WORD -> {
            if (steps < 0) {
                inputLogic.deleteWordBeforeCursor()
                keyboardSwitcher.requestUpdatingShiftState(
                    inputLogic.getCurrentAutoCapsState(settings.current),
                    inputLogic.getCurrentRecapitalizeState()
                )
                true
            } else {
                false
            }
        }
        KeyboardActionListener.SWIPE_DELETE_SPACE -> {
            val code = if (steps < 0) KeyCode.DELETE else Constants.CODE_SPACE
            audioAndHapticFeedbackManager.performHapticAndAudioFeedback(
                code, keyboardSwitcher.mainKeyboardView, HapticEvent.KEY_PRESS
            )
            onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            true
        }
        else -> false
    }

    override fun toggleNumpad(withSliding: Boolean, forceReturnToAlpha: Boolean): Boolean {
        keyboardSwitcher.toggleNumpad(withSliding, latinIME.currentAutoCapsState, latinIME.currentRecapitalizeState, forceReturnToAlpha)
        return true
    }

    private var deleteSwipeInitialEnd = -1
    private var deleteSwipeInitialText = ""
    private var deleteSwipeWordBoundaries = emptyList<Int>()
    private var deleteSwipeLineBoundaries = emptyList<Int>()
    private var deleteSwipeWordIndex = 0
    private var deleteSwipeLineIndex = 0
    private var deleteSwipeCharOffset = 0
    private var deleteSwipeStepCount = 0

    // Exact visual lines (Android 14+): the editor is asked once per swipe, asynchronously, where its lines
    // break. Until the answer arrives vertical movement is held back (and applied afterwards); if there is no answer
    // the estimated boundaries above are used, exactly as without this setting.
    private val deleteSwipeHandler = Handler(Looper.getMainLooper())
    private var deleteSwipeGeneration = 0
    private var deleteSwipeExactRequested = false
    private var deleteSwipeExactPending = false
    private var deleteSwipePendingStepsY = 0
    private var deleteSwipeExactRetried = false
    // lower edge (screen coordinates) of the area asked from requestTextBoundsInfo, see requestExactLines
    private var exactLinesBottom = 0f
    // geometry the editor reported: vertical steps then keep the horizontal position (column) of the selection start
    private var exactGeometry: VisualLines.LineGeometry? = null
    private var exactDesiredX = Float.NaN
    private var exactHorizontalMoved = false
    private var deleteSwipeCurrentStart = -1
    private var deleteSwipeTimeout: Runnable? = null
    // Editor (app) that didn't answer or doesn't support it: don't ask again there until the keyboard is restarted
    private var noTextBoundsPackage: String? = null

    override fun onMoveDeletePointer(steps: Int) {
        onMoveDeletePointer(steps, 0)
    }

    override fun onMoveDeletePointer(stepsX: Int, stepsY: Int) {
        var stepsY = stepsY
        if (keyboardSwitcher.isGifPickerShowing) {
            keyboardSwitcher.onGifMoveDeletePointer(stepsX, stepsY)
            return
        }
        inputLogic.finishInput()
        if (!connection.isCursorPositionKnown()) return // nothing can be selected
        val currentEnd = connection.expectedSelectionEnd
        if (deleteSwipeInitialEnd == -1 || deleteSwipeInitialEnd != currentEnd) {
            deleteSwipeInitialEnd = currentEnd
            val textBefore = connection.getTextBeforeCursor(2000, 0)?.toString() ?: ""
            deleteSwipeInitialText = textBefore
            val baseStart = connection.expectedSelectionStart
            deleteSwipeWordBoundaries = getWordBoundariesBackwards(textBefore, baseStart)
            deleteSwipeLineBoundaries = getLineBoundariesBackwards(textBefore, baseStart)
            deleteSwipeWordIndex = 0
            deleteSwipeLineIndex = 0
            deleteSwipeCharOffset = 0
            deleteSwipeStepCount = 0
            resetDeleteSwipeExactLines()
        }
        connection.swipeSelectionEnd = deleteSwipeInitialEnd

        if (stepsY != 0 && !deleteSwipeExactRequested) requestExactLines()
        if (deleteSwipeExactPending && stepsY != 0) {
            // wait for the editor's answer, vertical movement is applied then
            deleteSwipePendingStepsY += stepsY
            stepsY = 0
        }
        if (stepsX == 0 && stepsY == 0) return
        moveDeletePointer(stepsX, stepsY)
    }

    private fun moveDeletePointer(stepsX: Int, stepsY: Int) {
        if (settings.current.mDeleteSwipeWordByWord) {
            onMoveDeletePointerWords2D(stepsX, stepsY)
        } else {
            onMoveDeletePointerChars2D(stepsX, stepsY)
        }
    }

    /**
     * Before a vertical step, when the editor's geometry is known: the lines above are the offsets with the same
     * horizontal position as the selection start has now (or had when the swipe began), so up moves "straight up".
     * After a horizontal move the position is taken from where the selection start is at that moment.
     */
    private fun prepareExactVertical() {
        val g = exactGeometry ?: return
        val baseStart = deleteSwipeSelectionAnchor()
        if (exactDesiredX.isNaN() || exactHorizontalMoved) {
            val current = (if (deleteSwipeCurrentStart >= 0) deleteSwipeCurrentStart else baseStart).coerceIn(0, baseStart)
            exactDesiredX = g.xAt(current)
            exactHorizontalMoved = false
            val boundaries = g.boundaries(baseStart, exactDesiredX)
            if (boundaries.size > 1) {
                deleteSwipeLineBoundaries = boundaries
                val currentLine = g.lineIndexOf(current)
                val baseLine = g.lineIndexOf(baseStart)
                deleteSwipeLineIndex = if (currentLine < 0 || baseLine < 0 || currentLine >= baseLine) 0
                    else (baseLine - currentLine).coerceAtMost(boundaries.size - 1)
            }
        }
        // the horizontal position is already part of the line start now
        deleteSwipeCharOffset = 0
        deleteSwipeWordIndex = 0
    }

    private fun resetDeleteSwipeExactLines() {
        deleteSwipeGeneration++
        deleteSwipeExactRequested = false
        deleteSwipeExactPending = false
        deleteSwipeExactRetried = false
        exactLinesBottom = 0f
        exactGeometry = null
        exactDesiredX = Float.NaN
        exactHorizontalMoved = false
        deleteSwipeCurrentStart = -1
        deleteSwipePendingStepsY = 0
        deleteSwipeTimeout?.let { deleteSwipeHandler.removeCallbacks(it) }
        deleteSwipeTimeout = null
    }

    /**
     * Once per swipe, on the first vertical movement: asks the editor where its visual lines break
     * (`requestTextBoundsInfo`, Android 14+), for the lines just above the cursor. No key events and no
     * selection changes are involved, and nothing blocks: the answer is handled in [onExactLinesResult].
     */
    private fun requestExactLines() {
        deleteSwipeExactRequested = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val keyboardId = keyboardSwitcher.keyboard?.mId ?: return
        if (!keyboardId.isMultiLine) return
        val editorPackage = keyboardId.mEditorInfo.packageName
        if (editorPackage != null && editorPackage == noTextBoundsPackage) return
        // where the cursor line is, as reported by the editor (needs cursor updates, see InputLogic.startInput)
        val anchor = connection.lastCursorAnchorInfo ?: return
        if (anchor.insertionMarkerTop.isNaN() || anchor.insertionMarkerBottom.isNaN()) return
        // requestTextBoundsInfo takes the area in screen coordinates, while the insertion marker is given in the
        // editor's own coordinates: map it with the anchor's matrix. Otherwise, for an editor that doesn't start
        // at the top of the screen (e.g. below a title), the area is too high and the editor only answers for the
        // first lines.
        val marker = floatArrayOf(0f, anchor.insertionMarkerTop, 0f, anchor.insertionMarkerBottom)
        anchor.matrix.mapPoints(marker)
        val markerTop = marker[1]
        val markerBottom = marker[3]
        if (markerTop.isNaN() || markerBottom.isNaN()) return
        val lineHeight = markerBottom - markerTop
        if (lineHeight <= 0f) return

        val generation = deleteSwipeGeneration
        val baseStart = deleteSwipeStartForExactLines()
        // TextView.getTextBoundsInfo throws IllegalArgumentException("the segment range can't be empty") inside the
        // editor's process (so it can't be caught here and crashes the app) when the asked area includes the
        // layout's last line while that line is empty, i.e. the text ends with '\n'. Only lines up to the cursor
        // line are used, so never ask below it. The bottom edge is 1px inside the cursor line, because
        // markerBottom is often exactly the top of the next line. If the cursor is on that trailing empty line
        // itself, end the area above it.
        val onTrailingEmptyLine = connection.getTextAfterCursor(1, 0).isNullOrEmpty()
            && connection.getTextBeforeCursor(1, 0)?.lastOrNull() == '\n'
        val bottom = if (onTrailingEmptyLine) markerTop - 1f else markerBottom - 1f
        exactLinesBottom = bottom
        val bounds = RectF(-HUGE_HORIZONTAL, markerTop - EXACT_LINES_LOOKUP * lineHeight, HUGE_HORIZONTAL, bottom)
        sendExactLinesRequest(bounds, generation, baseStart, editorPackage)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun sendExactLinesRequest(bounds: RectF, generation: Int, baseStart: Int, editorPackage: String?): Boolean {
        deleteSwipeExactPending = true
        val sent = connection.requestTextBoundsInfo(bounds) { info ->
            if (generation == deleteSwipeGeneration && deleteSwipeExactPending)
                onExactLinesResult(info, baseStart, editorPackage)
        }
        if (!sent) {
            deleteSwipeExactPending = false
            return false
        }
        deleteSwipeTimeout?.let { deleteSwipeHandler.removeCallbacks(it) }
        val timeout = Runnable {
            if (generation == deleteSwipeGeneration && deleteSwipeExactPending) {
                onExactLinesResult(null, baseStart, editorPackage)
            }
        }
        deleteSwipeTimeout = timeout
        deleteSwipeHandler.postDelayed(timeout, EXACT_LINES_TIMEOUT_MILLIS)
        return true
    }

    private fun deleteSwipeStartForExactLines() = deleteSwipeLineBoundaries.firstOrNull() ?: deleteSwipeInitialEnd

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun onExactLinesResult(info: TextBoundsInfo?, baseStart: Int, editorPackage: String?) {
        deleteSwipeExactPending = false
        deleteSwipeTimeout?.let { deleteSwipeHandler.removeCallbacks(it) }
        deleteSwipeTimeout = null
        // some editors answer with only part of the area (seen: only the first line). If the answer does not reach
        // the swipe's start, ask once more for the whole text
        if (info != null && !deleteSwipeExactRetried && (info.endIndex < baseStart || info.startIndex > baseStart)) {
            deleteSwipeExactRetried = true
            // like the first request, never reach below the cursor line (see requestExactLines)
            val whole = RectF(-HUGE_HORIZONTAL, -HUGE_HORIZONTAL, HUGE_HORIZONTAL, exactLinesBottom)
            if (sendExactLinesRequest(whole, deleteSwipeGeneration, baseStart, editorPackage)) return
        }
        // vertical movement was held back while waiting, so the line index is still 0 and swapping is safe
        if (info == null) {
            noTextBoundsPackage = editorPackage
        } else if (deleteSwipeLineIndex == 0 && deleteSwipeLineBoundaries.firstOrNull() == baseStart) {
            val geometry = geometryFromTextBoundsInfo(info, baseStart)
            val boundaries = geometry?.boundaries(baseStart, geometry.xAt(baseStart))
            if (geometry != null && boundaries != null && boundaries.size > 1) {
                exactGeometry = geometry
                exactDesiredX = Float.NaN // taken from the selection start at the first vertical step
                exactHorizontalMoved = false
            } else if (deleteSwipeExactRetried) {
                noTextBoundsPackage = editorPackage
            }
        }
        val pending = deleteSwipePendingStepsY
        deleteSwipePendingStepsY = 0
        if (pending != 0) moveDeletePointer(0, pending)
    }

    /** Geometry of the characters the editor reported (up to the swipe's start), or null if unusable. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun geometryFromTextBoundsInfo(info: TextBoundsInfo, baseStart: Int): VisualLines.LineGeometry? {
        if (info.endIndex <= info.startIndex || info.startIndex > baseStart || info.endIndex < baseStart) {
            return null
        }
        // characters up to and including the one at the swipe's start (its position is the column to keep)
        val end = minOf(info.endIndex, baseStart + 1)
        val start = maxOf(info.startIndex, end - MAX_EXACT_LINES_CHARS)
        val count = end - start
        if (count <= 0) return null
        val tops = FloatArray(count)
        val bottoms = FloatArray(count)
        val lefts = FloatArray(count)
        val rights = FloatArray(count)
        val lineFeed = BooleanArray(count)
        val rect = RectF()
        for (i in 0 until count) {
            info.getCharacterBounds(start + i, rect)
            tops[i] = rect.top
            bottoms[i] = rect.bottom
            lefts[i] = rect.left
            rights[i] = rect.right
            lineFeed[i] = info.getCharacterFlags(start + i) and TextBoundsInfo.FLAG_CHARACTER_LINEFEED != 0
        }
        val starts = VisualLines.lineStarts(start, tops, bottoms, lineFeed)
        if (starts.isEmpty()) return null
        val textStartOffset = deleteSwipeInitialEnd - deleteSwipeInitialText.length
        val charBefore = (start - 1 - textStartOffset).takeIf { it in deleteSwipeInitialText.indices }?.let { deleteSwipeInitialText[it] }
        val firstIsRealLineStart = start == 0 || charBefore == '\n'
        // the first line is only complete if the range starts at a real line start
        val realStarts = if (firstIsRealLineStart) starts else starts.drop(1)
        if (realStarts.isEmpty()) return null
        return VisualLines.LineGeometry(start, lefts, rights, lineFeed, realStarts)
    }

    private fun onMoveDeletePointerChars2D(stepsX: Int, stepsY: Int) {
        val oldLineIndex = deleteSwipeLineIndex
        val oldCharOffset = deleteSwipeCharOffset
        if (stepsY != 0) prepareExactVertical()

        if (stepsY != 0 && deleteSwipeLineBoundaries.isNotEmpty()) {
            deleteSwipeLineIndex = (deleteSwipeLineIndex - stepsY).coerceIn(0, deleteSwipeLineBoundaries.size - 1)
            // A rightward (negative) offset only makes sense inside the line it was made on.
            // A vertical step re-anchors the selection at the start of the new line.
            if (deleteSwipeLineIndex != oldLineIndex && deleteSwipeCharOffset < 0) deleteSwipeCharOffset = 0
        }

        if (stepsX != 0) {
            val actual = actualSteps(stepsX)
            exactHorizontalMoved = true
            // Positive offset: selection start is left of the line start (selected more by swiping left).
            // Negative offset: selection start is right of the line start (deselected by swiping right
            // after a vertical swipe). It can never go past the position where the swipe started.
            val minOffset = -(deleteSwipeSelectionAnchor() - deleteSwipeLineBase()).coerceAtLeast(0)
            deleteSwipeCharOffset = (deleteSwipeCharOffset - actual).coerceAtLeast(minOffset)
        }

        if (deleteSwipeLineIndex != oldLineIndex || deleteSwipeCharOffset != oldCharOffset) {
            val finalStart = (deleteSwipeLineBase() - deleteSwipeCharOffset).coerceIn(0, deleteSwipeInitialEnd)

            deleteSwipeStepCount++
            if (deleteSwipeStepCount % 2 != 0) {
                performHapticFeedback(HapticEvent.GESTURE_MOVE)
            }
            deleteSwipeCurrentStart = finalStart
            connection.setSelection(finalStart, deleteSwipeInitialEnd)
        }
    }

    /** Start of the line currently used as base of the delete swipe selection. */
    private fun deleteSwipeLineBase(): Int {
        if (deleteSwipeLineBoundaries.isEmpty()) return deleteSwipeInitialEnd
        // back on the line the swipe started in: that line's position for the kept column, not the swipe's start
        if (deleteSwipeLineIndex == 0) exactBaseLinePosition()?.let { return it }
        return deleteSwipeLineBoundaries[deleteSwipeLineIndex]
    }

    private fun exactBaseLinePosition(): Int? {
        val g = exactGeometry ?: return null
        if (exactDesiredX.isNaN() || deleteSwipeLineBoundaries.isEmpty()) return null
        val baseStart = deleteSwipeLineBoundaries[0]
        val line = g.lineIndexOf(baseStart)
        if (line < 0) return null
        return minOf(g.columnOffset(line, exactDesiredX), baseStart)
    }

    /** Selection start when the delete swipe began, i.e. the right-most point the selection start may be moved to. */
    private fun deleteSwipeSelectionAnchor(): Int =
        if (deleteSwipeLineBoundaries.isNotEmpty()) deleteSwipeLineBoundaries[0]
        else deleteSwipeInitialEnd

    private fun onMoveDeletePointerWords2D(stepsX: Int, stepsY: Int) {
        val oldLineIndex = deleteSwipeLineIndex
        val oldWordIndex = deleteSwipeWordIndex
        if (stepsY != 0) prepareExactVertical()

        // Negative stepsY moves UP (select more lines), positive stepsY moves DOWN (deselect lines)
        if (stepsY != 0 && deleteSwipeLineBoundaries.isNotEmpty()) {
            deleteSwipeLineIndex = (deleteSwipeLineIndex - stepsY).coerceIn(0, deleteSwipeLineBoundaries.size - 1)
            // A rightward (negative) word index only makes sense inside the line it was made on.
            if (deleteSwipeLineIndex != oldLineIndex && deleteSwipeWordIndex < 0) deleteSwipeWordIndex = 0
        }

        // Negative stepsX moves LEFT (select more words), positive stepsX moves RIGHT (deselect words).
        // Positive index: words to the left of the line start. Negative index: words to the right of the
        // line start that are deselected again (limited to what lies before the swipe's start point).
        if (stepsX != 0) {
            exactHorizontalMoved = true
            val minIndex = -getWordBoundariesForwards(
                deleteSwipeInitialText, deleteSwipeSelectionAnchor(), deleteSwipeLineBase()
            ).size
            deleteSwipeWordIndex = (deleteSwipeWordIndex - stepsX).coerceAtLeast(minIndex)
        }

        if (deleteSwipeLineIndex != oldLineIndex || deleteSwipeWordIndex != oldWordIndex) {
            val lineBaseStart = deleteSwipeLineBase()

            val finalStart = if (deleteSwipeWordIndex == 0) {
                lineBaseStart
            } else if (deleteSwipeWordIndex < 0) {
                val wordsAfterLine = getWordBoundariesForwards(
                    deleteSwipeInitialText, deleteSwipeSelectionAnchor(), lineBaseStart
                )
                if (wordsAfterLine.isNotEmpty()) {
                    wordsAfterLine[(-deleteSwipeWordIndex).coerceAtMost(wordsAfterLine.size) - 1]
                } else {
                    lineBaseStart
                }
            } else {
                val wordsBeforeLine = if (deleteSwipeLineIndex == 0 && lineBaseStart == deleteSwipeSelectionAnchor()) {
                    deleteSwipeWordBoundaries
                } else {
                    val textStartOffset = deleteSwipeInitialEnd - deleteSwipeInitialText.length
                    val charCountBeforeLine = (lineBaseStart - textStartOffset).coerceIn(0, deleteSwipeInitialText.length)
                    getWordBoundariesBackwards(deleteSwipeInitialText.substring(0, charCountBeforeLine), lineBaseStart)
                }
                if (wordsBeforeLine.isNotEmpty()) {
                    val idx = deleteSwipeWordIndex.coerceIn(0, wordsBeforeLine.size - 1)
                    wordsBeforeLine[idx]
                } else {
                    lineBaseStart
                }
            }

            deleteSwipeStepCount++
            if (deleteSwipeStepCount % 2 != 0) {
                performHapticFeedback(HapticEvent.GESTURE_MOVE)
            }
            deleteSwipeCurrentStart = finalStart.coerceAtMost(deleteSwipeInitialEnd)
            connection.setSelection(deleteSwipeCurrentStart, deleteSwipeInitialEnd)
        }
    }

    private fun actualSteps(steps: Int): Int {
        var actualSteps = 0
        // corrected steps to avoid splitting chars belonging to the same codepoint
        if (steps > 0) {
            val text = connection.getSelectedText(0) ?: return steps
            loopOverCodePoints(text) { cp, charCount ->
                actualSteps += charCount
                actualSteps >= steps
            }
        } else {
            val text = connection.getTextBeforeCursor(-steps * 4, 0) ?: return steps
            loopOverCodePointsBackwards(text) { cp, charCount ->
                actualSteps -= charCount
                actualSteps <= steps
            }
        }
        return actualSteps
    }

    override fun onUpWithDeletePointerActive() {
        if (keyboardSwitcher.isGifPickerShowing) {
            keyboardSwitcher.onGifUpWithDeletePointerActive()
            return
        }
        deleteSwipeInitialText = ""
        deleteSwipeInitialEnd = -1
        deleteSwipeWordBoundaries = emptyList()
        deleteSwipeLineBoundaries = emptyList()
        deleteSwipeWordIndex = 0
        deleteSwipeLineIndex = 0
        deleteSwipeCharOffset = 0
        deleteSwipeStepCount = 0
        resetDeleteSwipeExactLines()
        connection.swipeSelectionEnd = -1
        if (!connection.hasSelection()) return
        inputLogic.finishInput()
        inputLogic.deleteSwipedSelection {
            onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }
        if (settings.current.mDeleteSwipeWordByWord) inputLogic.markSpaceKeptBySwipe()
        keyboardSwitcher.requestUpdatingShiftState(
            inputLogic.getCurrentAutoCapsState(settings.current),
            inputLogic.getCurrentRecapitalizeState()
        )
    }

    override fun resetMetaState() {
        metaState = 0
        // a lock left here would show as locked without working, and the next press would only unlock it
        metaPressStates.forEach { key, value ->
            if (value != MetaPressState.UNSET) keyboardSwitcher.mainKeyboardView?.updateLockState(key, false)
        }
        metaPressStates.clear()
        mConsumedPhysicalKeys.clear()
        deleteSwipeInitialText = ""
        deleteSwipeInitialEnd = -1
        deleteSwipeWordBoundaries = emptyList()
        deleteSwipeLineBoundaries = emptyList()
        deleteSwipeWordIndex = 0
        deleteSwipeLineIndex = 0
        deleteSwipeCharOffset = 0
        deleteSwipeStepCount = 0
        resetDeleteSwipeExactLines()
    }

    private fun onLanguageSlide(steps: Int, isVertical: Boolean = false): Boolean {
        val minDistance = if (isVertical) 1 else settings.current.mLanguageSwipeDistance
        if (abs(steps) < minDistance) return false
        val subtypes = SubtypeSettings.getEnabledSubtypes(true)
        if (subtypes.size <= 1) { // only allow if we have more than one subtype
            return false
        }
        // decide next or previous dependent on up or down
        val current = RichInputMethodManager.getInstance().currentSubtype.rawSubtype
        var wantedIndex = subtypes.indexOf(current) + if (steps > 0) 1 else -1
        wantedIndex %= subtypes.size
        if (wantedIndex < 0) {
            wantedIndex += subtypes.size
        }
        val newSubtype = subtypes[wantedIndex]

        // do not switch if we would switch to the initial subtype after cycling all other subtypes
        if (initialSubtype == null) initialSubtype = current
        if (initialSubtype == newSubtype) {
            if ((subtypeSwitchCount > 0 && steps > 0) || (subtypeSwitchCount < 0 && steps < 0)) {
                return true
            }
        }
        if (steps > 0) subtypeSwitchCount++ else subtypeSwitchCount--

        keyboardSwitcher.switchToSubtype(newSubtype)
        return true
    }

    // Terminals (e.g. Termux) declare no input class and always report empty text around the cursor,
    // so the edge of the text can't be known there (#1038).
    private fun isTextField() =
        Settings.getValues().mInputAttributes.mInputType and InputType.TYPE_MASK_CLASS != 0

    private fun onMoveCursorVertically(steps: Int): Boolean {
        if (steps == 0 || keyboardSwitcher.isGifPickerShowing) return false
        if (!isSpaceSwipeActive) {
            isSpaceSwipeActive = true
            cursorMoveStepCount = 0
            latinIME.isCursorGestureActive = true
            latinIME.mHandler.cancelResumeSuggestions()
            inputLogic.finishInput()
        }
        cursorMoveStepCount++
        val shouldHaptic = cursorMoveStepCount % 2 != 0
        val code = if (steps < 0) {
            if (shouldHaptic) gestureMoveBackHaptics()
            KeyCode.ARROW_UP
        } else {
            if (shouldHaptic) gestureMoveForwardHaptics()
            KeyCode.ARROW_DOWN
        }
        repeat(abs(steps)) {
            // up at the start or down at the end of the text moves the focus to another field (#891)
            val next = if (!isTextField()) null
                else if (steps < 0) connection.getTextBeforeCursorFromEditor(1) else connection.getTextAfterCursor(1, 0)
            if (next != null && next.isEmpty()) return true
            onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }
        return true
    }

    private fun onMoveCursorHorizontally(rawSteps: Int): Boolean {
        if (rawSteps == 0) return false
        // for RTL languages we want to invert pointer movement
        val rtl = RichInputMethodManager.getInstance().currentSubtype.isRtlSubtype
        val steps = if (rtl) -rawSteps else rawSteps

        if (keyboardSwitcher.isGifPickerShowing) {
            val moved = keyboardSwitcher.onGifMoveCursor(steps)
            if (moved) {
                performHapticFeedback(HapticEvent.GESTURE_MOVE)
            }
            return true
        }

        if (!isSpaceSwipeActive) {
            isSpaceSwipeActive = true
            cursorMoveStepCount = 0
            latinIME.isCursorGestureActive = true
            latinIME.mHandler.cancelResumeSuggestions()
            inputLogic.finishInput()
        }

        // An arrow key at the edge of the text moves the focus to another field (#891), so stop at the edge.
        // Steps < 0 move back in the text (also for RTL). Without an answer from the editor, move as before.
        // Not while extending a selection: the text beyond its end says nothing about its other end, and stopping
        // there made it impossible to shrink a selection made from the end of the text (swipe back).
        val extendingSelection = connection.hasSelection()
            && (keyboardSwitcher.keyboard?.mId?.isAlphabetShiftedManually == true || sPersistentSelectionModeActive)
        val available = if (!isTextField() || extendingSelection) null
            else if (steps < 0) connection.getTextBeforeCursorFromEditor(abs(steps))
            else connection.getTextAfterCursor(abs(steps), 0)
        val moveCount = if (available == null) abs(steps)
            else minOf(abs(steps), Character.codePointCount(available, 0, available.length))
        if (moveCount == 0) return true

        cursorMoveStepCount++
        val shouldHaptic = cursorMoveStepCount % 2 != 0
        val code = if (steps < 0) {
            if (shouldHaptic) gestureMoveBackHaptics()
            if (rtl) KeyCode.ARROW_RIGHT else KeyCode.ARROW_LEFT
        } else {
            if (shouldHaptic) gestureMoveForwardHaptics(true)
            if (rtl) KeyCode.ARROW_LEFT else KeyCode.ARROW_RIGHT
        }
        repeat(moveCount) {
            onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }
        return true
    }

    private fun gestureMoveBackHaptics() {
        if (connection.canDeleteCharacters()) {
            performHapticFeedback(HapticEvent.GESTURE_MOVE)
        }
    }

    // hasTextAfterCursor is used because text before the cursor is cached, going through the InputConnection can be slow
    private fun gestureMoveForwardHaptics(hasTextAfterCursor: Boolean? = null) {
        if (hasTextAfterCursor ?: connection.hasTextAfterCursor()) {
            performHapticFeedback(HapticEvent.GESTURE_MOVE)
        }
    }

    private fun performHapticFeedback(hapticEvent: HapticEvent) {
        audioAndHapticFeedbackManager.performHapticFeedback(keyboardSwitcher.visibleKeyboardView, hapticEvent)
    }

    private fun getHardwareKeyEventDecoder(deviceId: Int): HardwareEventDecoder {
        hardwareEventDecoders.get(deviceId)?.let { return it }

        // TODO: create the decoder according to the specification
        val newDecoder = HardwareKeyboardEventDecoder(deviceId)
        hardwareEventDecoders.put(deviceId, newDecoder)
        return newDecoder
    }

    // -------------------------- meta state handling -----------------------------

    // current state
    // press enables meta
    // release keeps meta enabled, unless there was a onCodeInput for a different key in between
    // onCodeInput ends the meta if it was enabled
    // long press on meta key also ends meta so popups are handled properly
    // sliding from a meta key to some other words too, though this was not intended (and there are no sliding key input graphics)

    // todo: move meta state tracking to KeyboardState? seems more suitable, also for handling sliding input
    //  but the issue is that meta state is used in Event to determine whether it's a functional Event (does not add a character)
    //  (and also it's in the hardware keyEvents which are handled by onKeyUp/Down, but that should be manageable)

    /** actual Android metaState like in KeyEvent */
    private var metaState = 0

    /** keeps track of the state of meta keys by (HeliBoard) KeyCodes */
    private val metaPressStates = SparseArray<MetaPressState>(4)

    // todo: lock and non-lock versions interact badly: when any of them is released, the meta state is removed
    //  this is not wanted, especially because the state of the other key is not affected (still looks pressed)
    private fun metaOnPressKey(primaryCode: Int) {
        val metaCode = primaryCode.toMetaState() ?: return
        if (primaryCode.isMetaLock()) {
            // if unset -> lock, otherwise set to UNSET_ON_RELEASE so it's unset on release
            if (metaPressStates[primaryCode] != MetaPressState.LOCKED) {
                metaPressStates[primaryCode] = MetaPressState.LOCKED
                keyboardSwitcher.mainKeyboardView?.updateLockState(primaryCode, true)
                metaState = metaState or metaCode
            } else {
                metaPressStates[primaryCode] = MetaPressState.UNSET_ON_RELEASE
            }
            return
        }
        if (metaPressStates[primaryCode] == MetaPressState.RELEASED_BUT_ACTIVE) {
            // meta key is pressed again without other input -> should be disabled on release
            metaPressStates[primaryCode] = MetaPressState.UNSET_ON_RELEASE
        } else {
            // otherwise just press it normally
            metaPressStates[primaryCode] = MetaPressState.PRESSED
        }
        metaState = metaState or metaCode
        // pressed graphics are set anyway, no need to lock it
    }

    // looks like this is not called if there are no popups
    private fun metaOnLongPressKey(primaryCode: Int) {
        if (metaPressStates[primaryCode] != MetaPressState.PRESSED) return
        // we long-pressed a meta key that has popups -> disable so the meta state is not used for the popup
        metaPressStates[primaryCode] = MetaPressState.UNSET
        keyboardSwitcher.mainKeyboardView?.updateLockState(primaryCode, false)
        val metaCode = primaryCode.toMetaState() ?: return
        metaState = metaState and metaCode.inv()
    }

    private fun metaOnReleaseKey(primaryCode: Int) {
        val metaCode = primaryCode.toMetaState() ?: return
        val metaPressState = metaPressStates[primaryCode]
        if (metaPressState == MetaPressState.UNSET_ON_RELEASE) {
            metaPressStates[primaryCode] = MetaPressState.UNSET
            metaState = metaState and metaCode.inv()
            keyboardSwitcher.mainKeyboardView?.updateLockState(primaryCode, false)
        } else if (metaPressState == MetaPressState.PRESSED) {
            metaPressStates[primaryCode] = MetaPressState.RELEASED_BUT_ACTIVE
            keyboardSwitcher.mainKeyboardView?.updateLockState(primaryCode, true)
        }
    }

    private fun metaAfterCodeInput(primaryCode: Int) {
        val metaCode = primaryCode.toMetaState()
        if (metaCode != null) {
            // meta key might be a popup key, we just toggle between set and unset
            val metaPressState = metaPressStates[primaryCode] ?: MetaPressState.UNSET
            if (metaPressState == MetaPressState.UNSET) {
                metaPressStates[primaryCode] = MetaPressState.SET
                metaState = metaState or metaCode
                keyboardSwitcher.mainKeyboardView?.updateLockState(primaryCode, true)
            } else if (metaPressState == MetaPressState.SET) {
                metaPressStates[primaryCode] = MetaPressState.UNSET
                metaState = metaState and metaCode.inv()
                keyboardSwitcher.mainKeyboardView?.updateLockState(primaryCode, false)
            }
        } else if (metaState != 0) {
            // non-meta key -> unset all set / released_but_active, and mark pressed as UNSET_ON_RELEASE
            metaPressStates.forEach { key, value ->
                if (value == MetaPressState.RELEASED_BUT_ACTIVE || value == MetaPressState.SET) {
                    metaPressStates[key] = MetaPressState.UNSET
                    keyboardSwitcher.mainKeyboardView?.updateLockState(key, false)
                    val metaCode = key.toMetaState() ?: return@forEach
                    metaState = metaState and metaCode.inv()
                } else if (value == MetaPressState.PRESSED) {
                    metaPressStates[key] = MetaPressState.UNSET_ON_RELEASE
                }
            }
        }
    }

    fun setupTouchpadListener(touchpadView: TouchpadView) {
        touchpadView.setTouchpadListener(object : TouchpadView.TouchpadListener {
            override fun onCursorMove(keyCode: Int, isSelecting: Boolean) {
                if (isSelecting) {
                    val androidKeyCode = when (keyCode) {
                        KeyCode.ARROW_UP -> KeyEvent.KEYCODE_DPAD_UP
                        KeyCode.ARROW_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
                        KeyCode.ARROW_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                        KeyCode.ARROW_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                        else -> 0
                    }
                    if (androidKeyCode != 0) {
                        val eventTime = android.os.SystemClock.uptimeMillis()
                        // Send SHIFT down to force selection mode at the InputConnection level
                        connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
                        
                        connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, androidKeyCode, 0, KeyEvent.META_SHIFT_ON))
                        connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, androidKeyCode, 0, KeyEvent.META_SHIFT_ON))
                        
                        // Release SHIFT
                        connection.sendKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
                    }
                } else {
                    onCodeInput(keyCode, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                }
            }
            override fun onSingleTap() {
                onCodeInput(Constants.CODE_SPACE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            override fun onDoubleTap() {
                onCodeInput(KeyCode.CLIPBOARD_SELECT_WORD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            override fun onScroll(direction: Int) {
                onCodeInput(direction, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            override fun onTwoFingerDoubleTap() {
                if (connection.hasSelection()) {
                    onCodeInput(KeyCode.CLIPBOARD_COPY, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                } else {
                    onCodeInput(KeyCode.CLIPBOARD_PASTE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                }
            }
            override fun onThreeFingerTap() {
                onCodeInput(KeyCode.CLIPBOARD_PASTE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            override fun onThreeFingerDoubleTap() {
                if (connection.hasSelection()) {
                    onCodeInput(KeyCode.CLIPBOARD_CUT, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                } else {
                    onCodeInput(KeyCode.CLIPBOARD_SELECT_ALL, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                }
            }
            override fun onThreeFingerSwipeLeft() {
                if (connection.hasSelection()) {
                    onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                } else {
                    onCodeInput(KeyCode.CLIPBOARD_SELECT_WORD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                }
            }
            override fun onThreeFingerSwipeRight() {
                // Empty for future use
            }
            override fun onThreeFingerSwipeUp() {
                onCodeInput(KeyCode.UNDO, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            override fun onThreeFingerSwipeDown() {
                onCodeInput(KeyCode.REDO, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
            override fun onClose() {
                PointerTracker.sPersistentTouchpadModeActive = false
                deactivateSelectionMode()
                keyboardSwitcher.hideTouchpadView()
            }
            override fun onStartDragging() {
                latinIME.isCursorGestureActive = true
                latinIME.mHandler.cancelResumeSuggestions()
                inputLogic.finishInput()
            }
            override fun onStopDragging() {
                latinIME.isCursorGestureActive = false
                inputLogic.restartSuggestionsOnWordTouchedByCursor(settings.current)
            }
        })
    }



    companion object {
        private const val TEXT_EDGE_LOOKUP = 64

        /**
         * Whether arrow [code] has nowhere to go in the text around the cursor. An empty field, or an editor that
         * does not tell its text, keeps the arrow: it may be used to move to another field on purpose.
         */
        fun leavesText(code: Int, before: CharSequence?, after: CharSequence?, rtlKeyboard: Boolean): Boolean {
            if (before == null || after == null || before.isEmpty() == after.isEmpty()) return false
            // left and right are visual: the text tells the direction, the keyboard only if it has no letters
            val rtl = "$before$after".firstNotNullOfOrNull {
                when (Character.getDirectionality(it)) {
                    Character.DIRECTIONALITY_LEFT_TO_RIGHT -> false
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
                    else -> null
                }
            } ?: rtlKeyboard
            val backward = when (code) {
                KeyCode.ARROW_UP -> true
                KeyCode.ARROW_DOWN -> false
                KeyCode.ARROW_LEFT -> !rtl
                else -> rtl
            }
            return if (backward) before.isEmpty() else after.isEmpty()
        }

        var sPersistentTextEditModeActive = false
        var sPersistentSelectionModeActive = false

        fun deactivateSelectionMode() {
            if (sPersistentSelectionModeActive) {
                sPersistentSelectionModeActive = false
                KeyboardSwitcher.getInstance().mainKeyboardView?.invalidateAllKeys()
                KeyboardSwitcher.getInstance().suggestionStripView?.updateToolbarButtonsActivatedState()
            }
        }
        private enum class MetaPressState {
            UNSET, // default state, not active
            SET, // enabled without onPressKey (e.g. in popup)
            PRESSED, // key is pressed
            UNSET_ON_RELEASE, // key is pressed, but state will be unset on release
            RELEASED_BUT_ACTIVE, // key was released without UNSET_ON_RELEASE state, meta state is still set
            LOCKED, // key is locked and will be released only by pressing the same key again
        }

        private fun Int.toMetaState() = when (this) {
            KeyCode.CTRL, KeyCode.CTRL_LOCK -> KeyEvent.META_CTRL_ON
            KeyCode.CTRL_LEFT               -> KeyEvent.META_CTRL_LEFT_ON
            KeyCode.CTRL_RIGHT              -> KeyEvent.META_CTRL_RIGHT_ON
            KeyCode.ALT, KeyCode.ALT_LOCK   -> KeyEvent.META_ALT_ON
            KeyCode.ALT_LEFT                -> KeyEvent.META_ALT_LEFT_ON
            KeyCode.ALT_RIGHT               -> KeyEvent.META_ALT_RIGHT_ON
            KeyCode.FN, KeyCode.FN_LOCK     -> KeyEvent.META_FUNCTION_ON
            KeyCode.META, KeyCode.META_LOCK -> KeyEvent.META_META_ON
            KeyCode.META_LEFT               -> KeyEvent.META_META_LEFT_ON
            KeyCode.META_RIGHT              -> KeyEvent.META_META_RIGHT_ON
            else -> null
        }

        private fun Int.isMetaLock() = this == KeyCode.CTRL_LOCK || this == KeyCode.ALT_LOCK || this == KeyCode.FN_LOCK || this == KeyCode.META_LOCK

        /** How many lines above the cursor line the editor is asked about for exact lines (beyond that: estimate). */
        private const val EXACT_LINES_LOOKUP = 40
        /** At most this many characters of the editor's answer are looked at. */
        private const val MAX_EXACT_LINES_CHARS = 4000
        /** No answer from the editor within this time (ms): use the estimate for this swipe and app. */
        private const val EXACT_LINES_TIMEOUT_MILLIS = 150L
        /** Covers the full width of the editor, whatever its scroll position. */
        private const val HUGE_HORIZONTAL = 100_000f

        internal fun getLineBoundariesBackwards(text: String, endOffset: Int): List<Int> {
            val boundaries = mutableListOf<Int>()
            boundaries.add(endOffset)
            if (text.isEmpty()) return boundaries

            var currentEnd = text.length
            while (currentEnd > 0) {
                val lastNewline = text.lastIndexOf('\n', currentEnd - 1)
                val lineStart = if (lastNewline != -1) lastNewline + 1 else 0

                if (currentEnd > lineStart) {
                    val segLength = currentEnd - lineStart
                    if (segLength > 50) {
                        var subEnd = currentEnd
                        while (subEnd - lineStart > 50) {
                            var breakPoint = (subEnd - 40).coerceAtLeast(lineStart)
                            while (breakPoint > lineStart && !Character.isWhitespace(text[breakPoint])) {
                                breakPoint--
                            }
                            if (breakPoint <= lineStart) {
                                breakPoint = (subEnd - 40).coerceAtLeast(lineStart)
                            } else {
                                while (breakPoint < subEnd && Character.isWhitespace(text[breakPoint])) {
                                    breakPoint++
                                }
                            }
                            val offset = endOffset - (text.length - breakPoint)
                            if (boundaries.last() != offset) {
                                boundaries.add(offset)
                            }
                            subEnd = breakPoint
                        }
                    }
                    val offset = endOffset - (text.length - lineStart)
                    if (boundaries.last() != offset) {
                        boundaries.add(offset)
                    }
                }

                if (lastNewline != -1) {
                    currentEnd = lastNewline
                } else {
                    break
                }
            }
            return boundaries
        }

        /**
         * Word boundaries between [fromOffset] and the end of [text], in ascending order (nearest to
         * [fromOffset] first). Used to deselect words by swiping right after a vertical delete swipe.
         * [textEndOffset] is the absolute offset of the end of [text]. Boundaries are the same ones
         * [getWordBoundariesBackwards] produces, so selecting and deselecting step over identical positions.
         */
        internal fun getWordBoundariesForwards(text: String, textEndOffset: Int, fromOffset: Int): List<Int> {
            if (fromOffset >= textEndOffset) return emptyList()
            val textStartOffset = textEndOffset - text.length
            val charsBeforeFrom = (fromOffset - textStartOffset).coerceIn(0, text.length)
            val segment = text.substring(charsBeforeFrom)
            return getWordBoundariesBackwards(segment, textEndOffset)
                .filter { it > fromOffset }
                .distinct()
                .reversed()
        }

        internal fun getWordBoundariesBackwards(text: String, endOffset: Int): List<Int> {
            val boundaries = mutableListOf<Int>()
            var i = text.length
            val offset = endOffset - text.length
            boundaries.add(endOffset)

            while (i > 0) {
                // 1. Skip trailing whitespace
                while (i > 0) {
                    val cp = Character.codePointBefore(text, i)
                    if (Character.isWhitespace(cp)) {
                        i -= Character.charCount(cp)
                    } else {
                        break
                    }
                }

                // 2. Skip attached punctuation
                while (i > 0) {
                    val cp = Character.codePointBefore(text, i)
                    if (!Character.isLetterOrDigit(cp) && !Character.isWhitespace(cp)) {
                        i -= Character.charCount(cp)
                    } else {
                        break
                    }
                }

                // 3. Skip word characters
                while (i > 0) {
                    val cp = Character.codePointBefore(text, i)
                    if (Character.isLetterOrDigit(cp)) {
                        i -= Character.charCount(cp)
                    } else {
                        break
                    }
                }

                // The whitespace before a word is not part of it, so it stays for retyping the word
                // (like held backspace). Whitespace at the very start of the text is a step of its own.
                boundaries.add((offset + i).coerceAtLeast(0))
            }
            return boundaries
        }
    }
}
