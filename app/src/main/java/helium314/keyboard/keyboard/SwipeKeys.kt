// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import kotlin.math.abs
import java.util.Locale

internal enum class SwipeDirection {
    N, NE, E, SE, S, SW, W, NW;

    companion object {
        // tan(22.5°), the boundary between an axis and a diagonal.
        private const val OCTANT_BOUNDARY = 0.41421356237309515

        fun fromMovement(dx: Int, dy: Int): SwipeDirection {
            val x = abs(dx.toLong())
            val y = abs(dy.toLong())
            return when {
                y <= x * OCTANT_BOUNDARY -> if (dx >= 0) E else W
                x <= y * OCTANT_BOUNDARY -> if (dy >= 0) S else N
                dx >= 0 -> if (dy >= 0) SE else NE
                else -> if (dy >= 0) SW else NW
            }
        }
    }
}

internal data class SwipeAction(
    val code: Int,
    val label: String?,
    val icon: String?,
    val outputText: String?,
)

/** A null slot borrows a neighbor. A blank slot consumes the flick without typing. */
internal class SwipeKeys private constructor(private val slots: Array<SwipeAction?>) {
    private val resolved = Array(slots.size) { index ->
        if (slots[index] != null) SwipeDirection.entries[index] else nearest(index)
    }

    private fun nearest(index: Int): SwipeDirection {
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
        return SwipeDirection.entries[best]
    }

    operator fun get(direction: SwipeDirection): SwipeAction? = slots[direction.ordinal]

    fun resolve(direction: SwipeDirection): SwipeDirection = resolved[direction.ordinal]

    override fun equals(other: Any?) = other is SwipeKeys && slots.contentEquals(other.slots)
    override fun hashCode() = slots.contentHashCode()

    companion object {
        const val PREFIX = "!swipe_"
        private val blank = SwipeAction(KeyCode.NOT_SPECIFIED, null, null, null)

        fun parse(labels: Collection<String>?, uppercase: Boolean, locale: Locale): SwipeKeys? {
            if (labels == null) return null
            var slots: Array<SwipeAction?>? = null
            for (label in labels) {
                if (!label.startsWith(PREFIX)) continue
                val end = label.indexOf('!', PREFIX.length)
                if (end < 0) continue
                val direction = SwipeDirection.entries.firstOrNull {
                    it.name.length == end - PREFIX.length && label.regionMatches(PREFIX.length, it.name, 0, it.name.length, true)
                } ?: continue
                if (slots == null) slots = arrayOfNulls(SwipeDirection.entries.size)
                slots[direction.ordinal] = parseAction(label.substring(end + 1), uppercase, locale)
            }
            return slots?.let(::SwipeKeys)
        }

        private fun parseAction(spec: String, uppercase: Boolean, locale: Locale): SwipeAction {
            if (spec.isEmpty() || spec.endsWith("|!code/key_unspecified")) return blank
            val key = PopupKeySpec(spec, uppercase, locale)
            val label = key.mLabel?.takeUnless { it == "_" && key.mCode < 0 }
            return SwipeAction(key.mCode, label, key.mIconName, key.mOutputText)
        }
    }
}

/** One per pointer. Returning inside the tap radius keeps the last armed direction. */
internal class KeyFlick {
    var direction: SwipeDirection? = null
        private set

    fun update(keys: SwipeKeys, dx: Int, dy: Int, threshold: Int) {
        if (dx.toLong() * dx + dy.toLong() * dy < threshold.toLong() * threshold) return
        direction = keys.resolve(SwipeDirection.fromMovement(dx, dy))
    }

    fun reset() {
        direction = null
    }
}
