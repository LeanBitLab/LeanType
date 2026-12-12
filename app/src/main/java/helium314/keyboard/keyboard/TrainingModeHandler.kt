// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.os.SystemClock
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.mainLayoutName
import java.util.WeakHashMap

internal object TrainingModeHandler {
    private enum class Side { LEFT, RIGHT }

    private var disabledSide: Side? = null
    private var lastCode = KeyCode.NOT_SPECIFIED
    private var mistakeKey: Key? = null
    private var mistakeUntil = 0L
    private var unnecessarySpace = false
    private val codeCounts = WeakHashMap<Keyboard, Map<Int, Int>>()
    private val view: MainKeyboardView? get() = KeyboardSwitcher.getInstance().mainKeyboardView

    fun supportsLayout(name: String?) = name?.startsWith("thumbkey_twohands") == true

    fun isActive(keyboard: Keyboard?): Boolean = keyboard != null && !keyboard.mId.isCompactLayout &&
        Settings.getValues().mThumbkeyTrainingMode && supportsLayout(keyboard.mId.mSubtype.mainLayoutName)

    private fun side(key: Key, keyboard: Keyboard) =
        if (key.x + key.width / 2 <= keyboard.mOccupiedWidth / 2) Side.LEFT else Side.RIGHT

    private fun count(keyboard: Keyboard, code: Int): Int? = codeCounts.getOrPut(keyboard) {
        val counts = HashMap<Int, Int>()
        for (key in keyboard.sortedKeys) counts[key.code] = (counts[key.code] ?: 0) + 1
        counts
    }[code]

    private fun isToggle(code: Int) = when (code) {
        KeyCode.SHIFT, KeyCode.NUMPAD, KeyCode.ALPHA, Constants.CODE_SPACE, '+'.code, '-'.code -> true
        else -> false
    }

    fun isDisabled(key: Key, keyboard: Keyboard): Boolean {
        val blocked = disabledSide ?: return false
        if (key.isSpacer || side(key, keyboard) != blocked) return false
        val code = key.code
        if (isToggle(code)) return count(keyboard, code) != 1
        if (code == KeyCode.DELETE || code == Constants.CODE_ENTER || code == KeyCode.SHIFT_ENTER) {
            val repeatCode = if (code == KeyCode.SHIFT_ENTER) Constants.CODE_ENTER else code
            if (count(keyboard, code) == 1 || repeatCode == lastCode) return false
        }
        return true
    }

    fun accepts(key: Key, keyboard: Keyboard?): Boolean {
        if (keyboard == null || !isActive(keyboard)) return true
        if (SystemClock.uptimeMillis() < mistakeUntil) return false
        if (!isDisabled(key, keyboard)) return true
        mistake(key)
        return false
    }

    fun onOutput(key: Key, code: Int, keyboard: Keyboard?, pressedSession: Long) {
        if (pressedSession != session) return
        if (keyboard == null || !isActive(keyboard) || code == KeyCode.NOT_SPECIFIED) return
        if (code == Constants.CODE_SPACE && unnecessarySpace) {
            unnecessarySpace = false
            mistake(key)
            return
        }
        val previous = disabledSide
        if (isToggle(key.code) && count(keyboard, key.code) == 1) {
            if (lastCode != code) flipSide()
        } else {
            disabledSide = side(key, keyboard)
        }
        lastCode = if (code == KeyCode.SHIFT_ENTER) Constants.CODE_ENTER else code
        if (disabledSide != previous) view?.invalidateAllKeys()
    }

    fun noteUnnecessarySpace(keyboard: Keyboard?) {
        if (isActive(keyboard)) unnecessarySpace = true
    }

    fun clearUnnecessarySpace() {
        unnecessarySpace = false
    }

    fun onSuggestion(keyboard: Keyboard?) {
        if (!isActive(keyboard) || lastCode == Constants.CODE_SPACE) return
        val previous = disabledSide
        flipSide()
        lastCode = Constants.CODE_SPACE
        if (disabledSide != previous) view?.invalidateAllKeys()
    }

    private fun flipSide() {
        disabledSide = when (disabledSide) {
            Side.LEFT -> Side.RIGHT
            Side.RIGHT -> Side.LEFT
            null -> null
        }
    }

    var session = 0L
        private set

    fun reset() {
        session++
        val redraw = disabledSide != null || mistakeKey != null
        disabledSide = null
        lastCode = KeyCode.NOT_SPECIFIED
        mistakeKey = null
        mistakeUntil = 0
        unnecessarySpace = false
        if (redraw) view?.invalidateAllKeys()
    }

    fun isFlashing(key: Key) = key === mistakeKey && SystemClock.uptimeMillis() < mistakeUntil

    private fun mistake(key: Key) {
        mistakeKey = key
        mistakeUntil = SystemClock.uptimeMillis() + 250
        view?.let { keyboardView ->
            keyboardView.invalidateKey(key)
            keyboardView.postDelayed({
                if (mistakeKey === key && SystemClock.uptimeMillis() >= mistakeUntil) {
                    mistakeKey = null
                    keyboardView.invalidateKey(key)
                }
            }, 250)
        }
        AudioAndHapticFeedbackManager.getInstance().vibrate(40)
    }
}
