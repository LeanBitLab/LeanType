// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.SparseIntArray
import helium314.keyboard.event.Event
import helium314.keyboard.event.InputTransaction
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.inputlogic.SpaceState
import helium314.keyboard.latin.settings.Settings
import java.util.WeakHashMap

/** One main keyboard view owns a practice session across Shift and number pad switches. */
internal class ThumbTraining(private val view: MainKeyboardView) {
    enum class Side(val mask: Int) { LEFT(1), RIGHT(2) }
    private val both = Side.LEFT.mask or Side.RIGHT.mask
    enum class Result { WAITING_FOR_TEXT, ACCEPTED, EXTRA_SPACE }

    // Shift and number-pad switches revisit the same keyboards. Never retain an evicted one.
    private val pairings = WeakHashMap<Keyboard, SparseIntArray>()
    private lateinit var paired: SparseIntArray
    private var middle = 0
    private var blocked: Side? = null
    private var lastCode = KeyCode.NOT_SPECIFIED
    private var result: Result? = null
    private var rejecting = false
    private var flashKey: Key? = null
    private val dim = Paint().apply {
        color = Settings.getValues().mColors.get(ColorType.MAIN_BACKGROUND)
        alpha = 30
    }
    private val flash = Paint()
    private val clearFlash = Runnable {
        rejecting = false
        flashKey?.let { view.invalidateKey(it) }
        flashKey = null
    }

    /** Secondary layouts are independent. Only train when the current keys are mirrored. */
    fun setKeyboard(keyboard: Keyboard): Boolean {
        middle = keyboard.mOccupiedWidth / 2
        paired = pairings.getOrPut(keyboard) { findPairs(keyboard) }
        if (paired.size() != 0) return true
        reset()
        return false
    }

    private fun findPairs(keyboard: Keyboard): SparseIntArray {
        val paired = SparseIntArray()
        var mirrored = false
        for (key in keyboard.sortedKeys) {
            if (key.isSpacer) continue
            val code = Character.toLowerCase(key.code)
            val sides = paired.get(code) or half(key).mask
            paired.put(code, sides)
            if (sides == both && key.layoutFlicks != null) mirrored = true
        }
        if (!mirrored) paired.clear()
        return paired
    }

    fun reset() {
        if (view.isShowingPopupKeysPanel()) view.onCancelPopupKeysPanel()
        if (rejecting) {
            view.removeCallbacks(clearFlash)
            clearFlash.run()
        }
        if (blocked != null) view.invalidateAllKeys()
        result = null
        blocked = null
        lastCode = KeyCode.NOT_SPECIFIED
    }

    private fun half(key: Key) = if (key.x + key.width / 2 <= middle) Side.LEFT else Side.RIGHT

    // Repetitions on the same side are still unpaired and must remain available to either thumb.
    private fun isPaired(key: Key) = paired.get(Character.toLowerCase(key.code)) == both

    private fun normalized(code: Int) = if (code == KeyCode.SHIFT_ENTER) Constants.CODE_ENTER else code

    fun isDisabled(key: Key): Boolean {
        if (blocked == null || key.isSpacer || half(key) != blocked || !isPaired(key)) return false
        val code = normalized(key.code)
        return code != lastCode || (code != KeyCode.DELETE && code != Constants.CODE_ENTER)
    }

    fun accepts(key: Key): Boolean {
        if (rejecting) return false
        if (!isDisabled(key)) return true
        reject(key)
        return false
    }

    // An older pointer can finish after this key went down. Recheck before sending anything.
    inline fun dispatch(key: Key, code: Int, send: () -> Unit) {
        if (code != KeyCode.NOT_SPECIFIED && accepts(key)) observe(key, code, send)
    }

    // A delete gesture owns the selection from DOWN. Its cleanup must always reach the listener.
    inline fun observe(key: Key, code: Int, send: () -> Unit) {
        val source = if (isPaired(key)) half(key) else null
        result = initialResult(code)
        try {
            send()
            finish(key, source, code)
        } finally {
            result = null
        }
    }

    // These commands are handled without a text transaction. Edits must report a change.
    private fun initialResult(code: Int) = when (code) {
        KeyCode.SHIFT, KeyCode.CAPS_LOCK, KeyCode.NUMPAD, KeyCode.ALPHA,
        KeyCode.CLIPBOARD_COPY, KeyCode.CLIPBOARD_SELECT_ALL, KeyCode.UNDO, KeyCode.REDO,
        KeyCode.ARROW_UP, KeyCode.ARROW_DOWN, KeyCode.MOVE_START_OF_LINE, KeyCode.MOVE_END_OF_LINE -> Result.ACCEPTED
        else -> Result.WAITING_FOR_TEXT
    }

    private fun finish(key: Key, source: Side?, code: Int) {
        when (result) {
            Result.ACCEPTED -> advance(source, normalized(code))
            Result.EXTRA_SPACE -> reject(key)
            else -> Unit // no text produced, or the editor changed during dispatch
        }
    }

    /** Called synchronously for transactions that affected editor contents. */
    fun onInput(input: InputTransaction) {
        if (input.event.isSuggestionStripPress) {
            if (input.event.codePoint == Event.NOT_A_CODE_POINT) advance(null, Constants.CODE_SPACE)
        } else if (result == Result.WAITING_FOR_TEXT) {
            result = if (input.event.codePoint == Constants.CODE_SPACE && input.spaceState == SpaceState.PHANTOM &&
                input.settingsValues.mAutospaceAfterPunctuation) Result.EXTRA_SPACE else Result.ACCEPTED
        }
    }

    private fun advance(source: Side?, code: Int) {
        val previous = blocked
        blocked = when {
            source != null -> source
            code == lastCode || previous == null -> previous
            previous == Side.LEFT -> Side.RIGHT
            else -> Side.LEFT
        }
        lastCode = code
        if (blocked != previous) view.invalidateAllKeys()
    }

    private fun reject(key: Key) {
        val color = Settings.getValues().mColors.trainingFeedbackColor(key)
        // A transparent flash keeps the lockout and pulse without redrawing the key.
        rejecting = true
        if (Color.alpha(color) != 0) {
            flash.color = color
            flashKey = key
            view.invalidateKey(key)
        }
        view.postDelayed(clearFlash, 250)
        // Training mistakes have their own pulse even when keypress vibration is off.
        AudioAndHapticFeedbackManager.getInstance().vibrate(40)
    }

    fun drawFeedback(key: Key, canvas: Canvas) {
        val paint = when {
            flashKey === key -> flash
            isDisabled(key) -> dim
            else -> return
        }
        canvas.drawRect(0f, 0f, key.drawWidth.toFloat(), key.height.toFloat(), paint)
    }

    fun popupListener(parent: Key, listener: KeyboardActionListener): KeyboardActionListener = object : KeyboardActionListener by listener {
        override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) =
            dispatch(parent, primaryCode) { listener.onCodeInput(primaryCode, x, y, isKeyRepeat) }

        override fun onTextInput(text: String?) =
            dispatch(parent, KeyCode.MULTIPLE_CODE_POINTS) { listener.onTextInput(text) }
    }
}
