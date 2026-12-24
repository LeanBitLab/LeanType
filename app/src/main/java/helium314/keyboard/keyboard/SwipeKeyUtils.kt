// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.KeySpecParser
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.StringUtils
import kotlin.math.abs
import java.util.Locale

internal enum class SwipeDirection {
    N, NE, E, SE, S, SW, W, NW;

    companion object {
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

internal class SwipeKeys private constructor(private val slots: List<SwipeAction?>) {
    private val resolved = SwipeDirection.entries.map { direction ->
        val index = direction.ordinal
        if (slots[index] != null) direction else {
            var nearest = direction
            var shortest = Int.MAX_VALUE
            for (candidate in SwipeDirection.entries) {
                if (slots[candidate.ordinal] == null) continue
                val separation = distance(index, candidate.ordinal)
                if (separation <= shortest) {
                    shortest = separation
                    nearest = candidate
                }
            }
            nearest
        }
    }

    operator fun get(direction: SwipeDirection): SwipeAction? = slots[direction.ordinal]

    fun resolve(direction: SwipeDirection): SwipeDirection = resolved[direction.ordinal]

    override fun equals(other: Any?) = other is SwipeKeys && slots == other.slots
    override fun hashCode() = slots.hashCode()

    companion object {
        private fun distance(a: Int, b: Int): Int = minOf(abs(a - b), 8 - abs(a - b))

        fun parse(labels: Collection<String>?, uppercase: Boolean, locale: Locale): SwipeKeys? {
            val entries = labels ?: return null
            var slots: MutableList<SwipeAction?>? = null
            for (label in entries) {
                if (!label.startsWith(SwipeKeyUtils.PREFIX)) continue
                val end = label.indexOf('!', SwipeKeyUtils.PREFIX.length)
                if (end < 0) continue
                val name = label.substring(SwipeKeyUtils.PREFIX.length, end)
                val direction = SwipeDirection.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: continue
                val spec = label.substring(end + 1)
                if (slots == null) slots = MutableList(SwipeDirection.entries.size) { null }
                if (spec.isEmpty()) {
                    slots[direction.ordinal] = SwipeAction(KeyCode.NOT_SPECIFIED, null, null, null)
                    continue
                }
                val code = KeySpecParser.getCode(spec)
                val text = KeySpecParser.getOutputText(spec, code)
                val labelText = KeySpecParser.getLabel(spec)?.takeUnless { it == "_" && code < 0 }
                val displayLabel = if (uppercase) StringUtils.toTitleCaseOfKeyLabel(labelText, locale) else labelText
                val outputText = if (uppercase) StringUtils.toTitleCaseOfKeyLabel(text, locale) else text
                val resolvedCode = if (uppercase) StringUtils.toTitleCaseOfKeyCode(code, locale)
                    .takeUnless { it == KeyCode.NOT_SPECIFIED } ?: code else code
                slots[direction.ordinal] = SwipeAction(
                    resolvedCode, displayLabel, KeySpecParser.getIconName(spec), outputText
                )
            }
            return slots?.let(::SwipeKeys)
        }
    }
}

internal object SwipeKeyUtils {
    const val PREFIX = "!swipe_"
}
