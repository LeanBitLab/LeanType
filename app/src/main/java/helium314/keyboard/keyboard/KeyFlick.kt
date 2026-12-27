// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import java.util.Locale
import kotlin.math.abs

enum class FlickDirection {
    UP, DOWN;

    companion object {
        // a tap in fast typing drifts too, so a flick needs a good part of a key's height
        private const val MIN_KEY_HEIGHTS = 0.4f

        /** The direction of a finger that is [dx], [dy] away from where it touched, or null if this is no flick. */
        fun of(dx: Int, dy: Int, keyHeight: Int): FlickDirection? = when {
            abs(dy) < keyHeight * MIN_KEY_HEIGHTS || abs(dy) <= abs(dx) -> null
            dy < 0 -> UP
            else -> DOWN
        }
    }
}

/** What a flick on a key types. The idea of flicks on single keys comes from Kommynct's pull request #1187. */
class KeyFlick private constructor(val label: String, val code: Int, val outputText: String?) {
    companion object {
        /** Only for character keys of an alphabet keyboard. The Japanese kana grid is not supported yet. */
        fun isAllowed(key: Key?, keyboard: Keyboard?): Boolean = BuildConfig.FLICK && key != null
            && key.code > Constants.CODE_SPACE && keyboard != null && keyboard.mId.isAlphabetKeyboard && !keyboard.mId.isKanaGrid

        /** Up types the symbol shown on the key, down the capital letter. Null if the key has none. */
        fun of(key: Key, direction: FlickDirection, locale: Locale): KeyFlick? = when (direction) {
            FlickDirection.UP -> hint(key)
            FlickDirection.DOWN -> {
                val code = StringUtils.toTitleCaseOfKeyCode(key.code, locale)
                if (code == key.code || code == KeyCode.NOT_SPECIFIED) null
                else KeyFlick(StringUtils.newSingleCodePointString(code), code, null)
            }
        }

        private fun hint(key: Key): KeyFlick? {
            val hint = key.hintLabel
            if (hint.isNullOrEmpty()) return null
            val popup = key.popupKeys?.firstOrNull { it.mLabel == hint }
            return when {
                popup != null && (popup.mCode > 0 || popup.mOutputText != null) -> KeyFlick(hint, popup.mCode, popup.mOutputText)
                StringUtils.codePointCount(hint) == 1 -> KeyFlick(hint, hint.codePointAt(0), null)
                else -> null
            }
        }
    }
}
