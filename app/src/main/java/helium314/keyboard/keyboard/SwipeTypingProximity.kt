// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.latin.common.Constants

internal object SwipeTypingProximity {
    fun isWordOutput(code: Int): Boolean = Character.isLetter(code) ||
        code == Constants.CODE_SINGLE_QUOTE || code == '’'.code

    fun build(keys: List<Key>): Map<Int, Set<Int>> {
        if (keys.none { it.swipeKeys != null }) return emptyMap()
        val neighbors = mutableMapOf<Int, MutableSet<Int>>()
        fun connect(first: Int, second: Int) {
            if (!isWordOutput(first) || !isWordOutput(second)) return
            val a = Character.toLowerCase(first)
            val b = Character.toLowerCase(second)
            if (a == b) return
            neighbors.getOrPut(a) { mutableSetOf() }.add(b)
            neighbors.getOrPut(b) { mutableSetOf() }.add(a)
        }
        for (key in keys) {
            val swipes = key.swipeKeys ?: continue
            for (direction in SwipeDirection.entries) {
                val current = swipes[direction]?.code ?: continue
                connect(key.code, current)
                // Missing octants do not bring the directions on either side together.
                val next = SwipeDirection.entries[(direction.ordinal + 1) % SwipeDirection.entries.size]
                val nextCode = swipes[next]?.code ?: continue
                connect(current, nextCode)
            }
        }
        return neighbors
    }
}
