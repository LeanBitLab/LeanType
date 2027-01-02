// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

/** One per pointer. Returning inside the tap radius keeps the last armed direction. */
internal class FlickStroke {
    var direction: FlickDirection? = null
        private set

    var dx = 0
        private set
    var dy = 0
        private set

    var peakX = 0
        private set
    var peakY = 0
        private set
    var peakSquared = 0.0
        private set

    // Historical samples can inform spelling but must never arm a key or a command.
    fun observe(x: Int, y: Int): Double {
        val distance = x.toDouble() * x + y.toDouble() * y
        if (distance > peakSquared) {
            peakSquared = distance
            peakX = x
            peakY = y
        }
        return distance
    }

    fun update(keys: LayoutFlicks, dx: Int, dy: Int, threshold: Int) {
        // Avoid overflowing a signed Long when both deltas are Int.MIN_VALUE.
        val armed = observe(dx, dy) >= threshold.toDouble() * threshold
        if (!armed && direction != null) return
        this.dx = dx
        this.dy = dy
        if (armed) direction = keys.resolve(FlickDirection.fromMovement(dx, dy))
    }

    fun reset() {
        peakSquared = 0.0
        peakX = 0
        peakY = 0
        direction = null
        dx = 0
        dy = 0
    }
}
