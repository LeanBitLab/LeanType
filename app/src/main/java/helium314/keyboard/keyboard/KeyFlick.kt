// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import helium314.keyboard.keyboard.internal.KeyboardParams
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyLabel
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.transformLabel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

private const val DIAGONAL = 0.70710677f

enum class FlickDirection(val dx: Float, val dy: Float) {
    N(0f, -1f), NE(DIAGONAL, -DIAGONAL), E(1f, 0f), SE(DIAGONAL, DIAGONAL),
    S(0f, 1f), SW(-DIAGONAL, DIAGONAL), W(-1f, 0f), NW(-DIAGONAL, -DIAGONAL);

    companion object {
        // tan(22.5°), the boundary between an axis and a diagonal.
        private const val OCTANT_BOUNDARY = 0.41421356237309515

        fun fromMovement(dx: Int, dy: Int): FlickDirection {
            val x = abs(dx.toLong())
            val y = abs(dy.toLong())
            return when {
                y <= x * OCTANT_BOUNDARY -> if (dx >= 0) E else W
                x <= y * OCTANT_BOUNDARY -> if (dy >= 0) S else N
                dx >= 0 -> if (dy >= 0) SE else NE
                else -> if (dy >= 0) SW else NW
            }
        }

        // up to 45 degrees off, so that a key with only up and down does nothing on a sideways move
        private const val MIN_COSINE = 0.7f

        /** The closest direction that has a flick in [flicks], for a finger [dx], [dy] away from where it touched.
         *  It has to be [minDistance] away. */
        fun of(dx: Int, dy: Int, minDistance: Float, flicks: List<KeyFlick?>): FlickDirection? {
            var best: FlickDirection? = null
            var bestDistance = 0f
            for (i in entries.indices) {
                if (flicks[i] == null) continue
                val direction = entries[i]
                val distance = dx * direction.dx + dy * direction.dy
                if (distance < minDistance || distance <= bestDistance) continue
                best = direction
                bestDistance = distance
            }
            // Most moves are still inside the tap radius. Only check the angle of an armed slot.
            return best?.takeIf { bestDistance > hypot(dx.toFloat(), dy.toFloat()) * MIN_COSINE }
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
                val end = label.indexOf('!', PREFIX.length)
                val direction = FlickDirection.entries.firstOrNull {
                    it.name.length == end - PREFIX.length &&
                        label.regionMatches(PREFIX.length, it.name, 0, it.name.length, ignoreCase = true)
                } ?: continue
                val content = label.substring(end + 1)
                flicks[direction.ordinal] = if (content.isEmpty() || content.endsWith("|!code/key_unspecified")) BLANK else {
                    val spec = PopupKeySpec(transformLabel(KeyLabel.keyLabelToActualLabel(content, params), params), uppercase, locale)
                    val icon = if (spec.mLabel == "_") shortcutIcon(spec.mCode) else spec.mIconName
                    KeyFlick(if (icon == null) spec.mLabel else null, icon, spec.mCode, spec.mOutputText)
                }
            }
            return if (flicks.all { it == null }) null else flicks.asList()
        }

        // A layout can use _ with a fixed key code. Reuse the toolbar icon and its spoken name
        // without inheriting a user's remapping of that toolbar button.
        private fun shortcutIcon(code: Int) = when (code) {
            KeyCode.CLIPBOARD_COPY -> "copy"
            KeyCode.CLIPBOARD_CUT -> "cut"
            KeyCode.CLIPBOARD_PASTE -> "paste"
            KeyCode.CLIPBOARD_SELECT_ALL -> "select_all"
            KeyCode.UNDO -> "undo"
            KeyCode.REDO -> "redo"
            KeyCode.ARROW_UP -> "up"
            KeyCode.ARROW_DOWN -> "down"
            KeyCode.MOVE_START_OF_LINE -> "full_left"
            KeyCode.MOVE_END_OF_LINE -> "full_right"
            KeyCode.WORD_LEFT -> "word_left"
            KeyCode.WORD_RIGHT -> "word_right"
            else -> null
        }

        private object Defaults {
            val COMMA = listOf("!swipe_nw!full_left", "!swipe_ne!full_right", "!swipe_w!word_left", "!swipe_e!word_right")
            val PERIOD = listOf("!swipe_n!up", "!swipe_s!down", "!swipe_w!left", "!swipe_e!right")
            val ACTION = listOf("!swipe_n!tab", "!swipe_s!ESC|!code/${KeyCode.ESCAPE}", "!swipe_w!undo", "!swipe_e!redo")
            val DELETE = listOf("!swipe_s!undo")
            val EMOJI = listOf("!swipe_n!page_up", "!swipe_s!page_down")
        }

        /**
         *  Actions for non-letter keys without explicit layout flicks.
         *  Delete has nothing on up, left and right, because these moves select text to delete.
         */
        fun actionsFor(keyLabel: String, isComma: Boolean, isPeriod: Boolean): List<String>? = when {
            isComma -> Defaults.COMMA
            isPeriod -> Defaults.PERIOD
            keyLabel == KeyLabel.ACTION -> Defaults.ACTION
            keyLabel == KeyLabel.DELETE -> Defaults.DELETE
            keyLabel == "emoji" -> Defaults.EMOJI
            else -> null
        }

        /** Character keys of an alphabet keyboard. A kana grid sets its own flicks in the layout. */
        private fun hasLetterFlicks(key: Key, keyboard: Keyboard) =
            key.code > Constants.CODE_SPACE && keyboard.mId.isAlphabetKeyboard && !keyboard.mId.isKanaGrid

        /** All flicks of the [key], or null if it is a normal key. */
        fun allOf(key: Key, keyboard: Keyboard): List<KeyFlick?>? {
            if (!keyboard.mId.isFlick) return null
            key.layoutFlicks?.let { return it }
            if (key.isModifier() || keyboard.mId.isTwoHands) return null
            if (!hasLetterFlicks(key, keyboard)) return key.flicks
            return keyboard.letterFlicksFor(key)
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

/** Explicit layout directions take precedence over generated hints and capital letters.
 * Empty entries consume a flick. Missing directions borrow the nearest defined slot. */
internal class LayoutFlicks(private val slots: List<KeyFlick?>) : AbstractList<KeyFlick?>() {
    override val size get() = slots.size
    override fun get(index: Int) = slots[index]

    private val resolved = if (null !in slots) null else Array(slots.size) { index ->
        if (slots[index] != null) FlickDirection.entries[index] else nearest(index)
    }

    private fun nearest(index: Int): FlickDirection {
        // The last direction in compass order wins ties, including across north.
        var best = index
        var distance = slots.size
        for (i in slots.indices) {
            if (slots[i] == null) continue
            val delta = abs(i - index)
            val separation = minOf(delta, slots.size - delta)
            if (separation <= distance) {
                best = i
                distance = separation
            }
        }
        return FlickDirection.entries[best]
    }

    fun resolve(direction: FlickDirection) = resolved?.get(direction.ordinal) ?: direction
}
