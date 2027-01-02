// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.latin.common.Constants
import kotlin.math.sqrt

/** One observation, scored against actual actions, including plausible alternative starts. */
internal object SwipeTypingProximity {
    // Shared with SuggestOptions and ProximityInfoState. The header is the typed scalar
    // and centered/flick flags. Sorted 21-bit scalar / 8-bit loss pairs follow. The tail is a
    // layout stamp. Zero ends the pairs. 255 means the action exists but is implausible.
    const val STRIDE = 16
    private const val CODE_BITS = 21
    const val CODE_MASK = (1 shl CODE_BITS) - 1
    const val CENTERED = 1 shl CODE_BITS
    const val FLICK = 1 shl 30
    private const val CENTER_COSINE = .9807853f // cos(11.25 degrees), middle half of an octant

    fun isWordOutput(code: Int): Boolean = Character.isLetter(code) ||
        code == Constants.CODE_SINGLE_QUOTE || code == '’'.code

    fun isPathSeparator(code: Int) = code == '/'.code || code == '\\'.code

    // A delimiter can be a neighboring letter flick inside a word.
    // It remains punctuation unless the editor can confirm a word on a later stroke.
    fun isFlickDelimiter(code: Int) = isPathSeparator(code) || Character.getType(code) == Character.END_PUNCTUATION.toInt()

    /** Only the closest measured alternative can join a separator back into a word. */
    fun delimiterAlternative(data: IntArray, index: Int, code: Int): Int {
        val offset = index * STRIDE
        if (!isFlickDelimiter(code) || data[offset] and FLICK == 0 || data[offset] and CODE_MASK != code)
            return Constants.NOT_A_CODE
        val letter = data[offset + 1] and CODE_MASK
        return if (Character.isLetter(letter) && costByte(data, index, letter) >= 0) letter
            else Constants.NOT_A_CODE
    }

    fun alternatives(key: Key, code: Int, direction: FlickDirection?, dx: Int, dy: Int, threshold: Int,
                     board: Keyboard? = null, downX: Int = 0, downY: Int = 0): IntArray? {
        if (key.layoutFlicks == null || threshold <= 0) return null
        if (!isWordOutput(code) && (direction == null || !isFlickDelimiter(code))) return null
        val flick = direction != null
        val result = IntArray(STRIDE)
        result[0] = Character.toLowerCase(code) or if (flick) FLICK else 0
        result[result.lastIndex] = board?.directionalLayout ?: 0
        if (direction != null && isPathSeparator(code)) {
            if (board != null) adjacentFlicks(result, key, direction, board, downX, downY)
            return result
        }
        val distance = sqrt(dx.toFloat() * dx + dy.toFloat() * dy)
        val travel = distance / threshold
        val inverse = if (distance == 0f) 0f else 1f / distance
        val x = dx * inverse
        val y = dy * inverse
        val tap = if (flick) .06f + .85f * (travel - 1f).coerceAtLeast(0f) else 0f
        val shortfall = (1f - travel).coerceAtLeast(0f)
        val concentration = .46f + .14f * travel.coerceAtMost(3f)
        // Let an undershoot reach the trie on its own key. The cubic term keeps
        // tiny tap movements expensive. A change of starting key stays stricter.
        val sourceRadial = if (flick) 0f else
            .06f + .55f * shortfall + 1.5f * shortfall * shortfall * shortfall
        if (distance > 0f) scoreKey(result, key, 0f, tap, sourceRadial, concentration, x, y)
        if (board == null) return result

        // A resolved slot can be far from the movement on a sparse board.
        // Measure the emitted slot, including when it borrowed a neighboring sector.
        val origin = squaredOffset(key, downX, downY).coerceAtMost(.5f)
        val clear = if (direction == null) travel < .75f else {
            travel > 1.25f && x * direction.dx + y * direction.dy > CENTER_COSINE
        }
        if (clear && origin < .09f) result[0] = result[0] or CENTERED

        // Relative Gaussian loss in key widths and heights. Reject distant
        // starts before looking up actions.
        val radial = if (flick) 0f else .06f + 1.5f * shortfall
        val neighbors = board.getNearestKeys(downX, downY)
        for (i in neighbors.indices) {
            val other = neighbors[i]
            if (other === key || !other.isEnabled || other.isSpacer) continue
            val difference = squaredOffset(other, downX, downY) - origin
            if (difference > .86f) continue
            val location = .045f + .82f * maxOf(0f, difference)
            scoreKey(result, other, location, tap, radial, concentration, x, y)
        }
        return result
    }

    // A wrong starting key can still give an exact direction. Measure the distance
    // to the nearest start that would have produced that flick, including key gaps.
    private fun adjacentFlicks(row: IntArray, key: Key, direction: FlickDirection, board: Keyboard, x: Int, y: Int) {
        for (other in board.getNearestKeys(x, y)) {
            if (other === key || !other.isEnabled || other.isSpacer) continue
            val letter = other.layoutFlicks?.get(direction.ordinal)?.code ?: continue
            if (!Character.isLetter(letter)) continue
            val bounds = other.hitBox
            if (bounds.isEmpty) continue
            val u = (x - x.coerceIn(bounds.left, bounds.right)).toFloat() / bounds.width()
            val v = (y - y.coerceIn(bounds.top, bounds.bottom)).toFloat() / bounds.height()
            val squared = u * u + v * v
            if (squared <= .25f) offer(row, letter, .045f + .82f * squared) // at most half a key
        }
    }

    private fun squaredOffset(key: Key, x: Int, y: Int): Float {
        if (key.width <= 0 || key.height <= 0) return Float.POSITIVE_INFINITY
        val u = (x.toFloat() - key.x) / key.width - .5f
        val v = (y.toFloat() - key.y) / key.height - .5f
        return u * u + v * v
    }

    private fun scoreKey(row: IntArray, key: Key, location: Float, tap: Float, radial: Float,
                         concentration: Float, x: Float, y: Float) {
        val source = location == 0f
        if ((source || location + tap < 1f) && isWordOutput(key.code))
            offer(row, key.code, location + tap)
        val slots = key.layoutFlicks ?: return
        if (!source && location + radial >= 1f) return
        for (i in slots.indices) {
            val code = slots[i]?.code ?: continue
            if (!isWordOutput(code)) continue
            val slot = FlickDirection.entries[i]
            val cosine = x * slot.dx + y * slot.dy
            // Circular loss, with a distinct tap/flick transition cost.
            val loss = location + radial + concentration * (1f - cosine).coerceAtLeast(0f)
            if (source || loss < 1f) offer(row, code, loss)
        }
    }

    // One output, one vote. Keep its best path, irrespective of enumeration order.
    // A duplicate label on a second half should not double the prior for that letter.
    private fun offer(row: IntArray, code: Int, loss: Float) {
        val lower = Character.toLowerCase(code)
        if (lower == row[0] and CODE_MASK) return
        val entry = lower or ((loss.coerceAtMost(1f) * 255).toInt() shl CODE_BITS)
        var at = 1
        while (at < row.lastIndex && row[at] != 0 && row[at] <= entry) {
            if (row[at] and CODE_MASK == lower) return
            at++
        }
        if (at == row.lastIndex) return
        var end = at
        while (end < row.lastIndex - 1 && row[end] != 0 && row[end] and CODE_MASK != lower) end++
        while (end > at) {
            row[end] = row[end - 1]
            end--
        }
        row[at] = entry
    }

    fun cost(data: IntArray, index: Int, code: Int): Float {
        val cost = costByte(data, index, Character.toLowerCase(code))
        return if (cost < 0) Float.POSITIVE_INFINITY else cost / 255f
    }

    // The alignment loop already has a lowercase candidate. Keep its penalty in integer units.
    internal fun costByte(data: IntArray, index: Int, lowerCode: Int): Int {
        if (index < 0 || index >= data.size / STRIDE) return -1
        val start = index * STRIDE
        for (i in start + 1 until start + STRIDE - 1) {
            val entry = data[i]
            val cost = entry ushr CODE_BITS
            if (entry == 0 || cost >= 255) break
            if (entry and CODE_MASK == lowerCode) return cost
        }
        return -1
    }
}

internal fun FlickStroke.evidence(key: Key, code: Int, threshold: Int, board: Keyboard?, x: Int, y: Int): IntArray? {
    val usePeak = isReturn(key.layoutFlicks, threshold)
    return SwipeTypingProximity.alternatives(key, code, direction,
        if (usePeak) peakX else dx, if (usePeak) peakY else dy, threshold, board, x, y)
}

// Only an unarmed, substantially withdrawn stroke can supply a second reading.
// Preserve the last armed direction even when the user steers on the way back.
private fun FlickStroke.isReturn(keys: LayoutFlicks?, threshold: Int): Boolean {
    if (direction != null || keys == null) return false
    val step = threshold.toDouble() * threshold
    // Ignore tremors and historical points which would have armed a flick.
    if (peakSquared < .25 * step || peakSquared >= step) return false
    val endSquared = dx.toDouble() * dx + dy.toDouble() * dy
    if (endSquared >= .64 * peakSquared) return false
    val slot = keys.resolve(FlickDirection.fromMovement(peakX, peakY))
    val code = keys[slot.ordinal]?.code ?: return false
    return SwipeTypingProximity.isWordOutput(code)
}
