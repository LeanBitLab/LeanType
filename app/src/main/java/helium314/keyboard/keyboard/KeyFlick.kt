// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.transformLabel
import java.util.Locale
import kotlin.math.hypot

private const val DIAGONAL = 0.70710677f

enum class FlickDirection(val dx: Float, val dy: Float) {
    N(0f, -1f), NE(DIAGONAL, -DIAGONAL), E(1f, 0f), SE(DIAGONAL, DIAGONAL),
    S(0f, 1f), SW(-DIAGONAL, DIAGONAL), W(-1f, 0f), NW(-DIAGONAL, -DIAGONAL);

    companion object {
        // up to 45 degrees off, so that a key with only up and down does nothing on a sideways move
        private const val MIN_COSINE = 0.7f

        /** The closest direction that has a flick in [flicks], for a finger [dx], [dy] away from where it touched.
         *  It has to be [minDistance] away. */
        fun of(dx: Int, dy: Int, minDistance: Float, flicks: List<KeyFlick?>): FlickDirection? {
            var best: FlickDirection? = null
            var bestDistance = hypot(dx.toFloat(), dy.toFloat()) * MIN_COSINE
            for (direction in entries) {
                if (flicks[direction.ordinal] == null) continue
                val distance = dx * direction.dx + dy * direction.dy
                if (distance < minDistance || distance <= bestDistance) continue
                best = direction
                bestDistance = distance
            }
            return best
        }
    }
}

/**
 *  What a flick on a key does, lists of flicks have one entry per [FlickDirection].
 *  The layout format and drawing the choices on the key follow Kommynct's pull requests #1187 and #1188,
 *  the actions on the bottom row and delete key come from AsafMah's swipe actions (#241 and the LeanTypeDual fork).
 */
data class KeyFlick(val label: String?, val icon: String?, val code: Int, val outputText: String?) {
    /** Name for screen readers. */
    fun description(context: Context): String {
        if (label != null) return label
        val name = icon.orEmpty()
        val id = Settings.getInstance().getStringResIdByName(name)
        return if (id == 0) name.substringBefore("_key") else context.getString(id)
    }

    companion object {
        /** Popups of a layout that start with this are flicks: `!swipe_ne!x` types x when flicking up and right. */
        const val PREFIX = "!swipe_"

        /** For a direction that should do nothing, not even type the key. */
        private val BLANK = KeyFlick(null, null, KeyCode.NOT_SPECIFIED, null)

        fun parse(labels: Collection<String>, params: KeyboardParams, uppercase: Boolean, locale: Locale): List<KeyFlick?>? {
            val flicks = arrayOfNulls<KeyFlick>(FlickDirection.entries.size)
            for (label in labels) {
                if (!label.startsWith(PREFIX)) continue
                val name = label.substring(PREFIX.length).substringBefore('!', "")
                val direction = FlickDirection.entries.firstOrNull { it.name.equals(name, true) } ?: continue
                val content = label.substring(PREFIX.length + name.length + 1)
                flicks[direction.ordinal] = if (content.isEmpty()) BLANK else {
                    val spec = PopupKeySpec(transformLabel(KeyLabel.keyLabelToActualLabel(content, params), params), uppercase, locale)
                    KeyFlick(spec.mLabel, spec.mIconName, spec.mCode, spec.mOutputText)
                }
            }
            return if (flicks.all { it == null }) null else flicks.asList()
        }

        /**
         *  Actions for keys that have no letters, for directions the layout doesn't use.
         *  Delete has nothing on up, left and right, because these moves select text to delete.
         */
        fun actionsFor(keyLabel: String, isComma: Boolean, isPeriod: Boolean): List<String>? = when {
            isComma -> listOf("!swipe_nw!full_left", "!swipe_ne!full_right", "!swipe_w!word_left", "!swipe_e!word_right")
            isPeriod -> listOf("!swipe_n!up", "!swipe_s!down", "!swipe_w!left", "!swipe_e!right")
            keyLabel == KeyLabel.ACTION ->
                listOf("!swipe_n!tab", "!swipe_s!ESC|!code/${KeyCode.ESCAPE}", "!swipe_w!undo", "!swipe_e!redo")
            keyLabel == KeyLabel.DELETE -> listOf("!swipe_s!undo")
            keyLabel == "emoji" -> listOf("!swipe_n!page_up", "!swipe_s!page_down")
            else -> null
        }

        /** Character keys of an alphabet keyboard. A kana grid sets its own flicks in the layout. */
        private fun hasLetterFlicks(key: Key, keyboard: Keyboard) =
            key.code > Constants.CODE_SPACE && keyboard.mId.isAlphabetKeyboard && !keyboard.mId.isKanaGrid

        /** All flicks of the [key], or null if it is a normal key. */
        fun allOf(key: Key, keyboard: Keyboard): List<KeyFlick?>? {
            if (!BuildConfig.FLICK || !keyboard.mId.isFlick || key.isModifier()) return null
            val own = key.flicks
            if (!hasLetterFlicks(key, keyboard)) return own
            return letterFlicks(key, keyboard.mId.locale, Settings.getValues().mFlickDownSymbols)
        }

        /** Direction that types the capital letter, the opposite one types the symbol. */
        fun capitalDirection(downSymbols: Boolean) = if (downSymbols) FlickDirection.N else FlickDirection.S

        /** Up types the symbol shown on the key, down the capital letter, if the layout has nothing else there. [downSymbols] swaps them. */
        fun letterFlicks(key: Key, locale: Locale, downSymbols: Boolean): List<KeyFlick?> = FlickDirection.entries.map {
            key.flicks?.get(it.ordinal) ?: when (it) {
                capitalDirection(downSymbols) -> capital(key, locale)
                capitalDirection(!downSymbols) -> hint(key)
                else -> null
            }
        }

        private fun capital(key: Key, locale: Locale): KeyFlick? {
            val code = StringUtils.toTitleCaseOfKeyCode(key.code, locale)
            return if (code == key.code || code == KeyCode.NOT_SPECIFIED) null
            else KeyFlick(StringUtils.newSingleCodePointString(code), null, code, null)
        }

        private fun hint(key: Key): KeyFlick? {
            val hint = key.hintLabel
            if (hint.isNullOrEmpty()) return null
            val popup = key.popupKeys?.firstOrNull { it.mLabel == hint }
            return when {
                popup != null && (popup.mCode > 0 || popup.mOutputText != null) -> KeyFlick(hint, null, popup.mCode, popup.mOutputText)
                StringUtils.codePointCount(hint) == 1 -> KeyFlick(hint, null, hint.codePointAt(0), null)
                else -> null
            }
        }
    }
}
