// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.min

/** Each label keeps its typeface until the keyboard or font weights change. */
internal class FlickLabelMetrics(private val label: String, base: Typeface, weights: KeyLabelWeights?) {
    private val face = weights?.select(label, base) ?: base
    private var size = Float.NaN
    private var width = 0
    private var fittedSize = 0f
    var halfWidth = 0f
        private set
    var baseline = 0f
        private set

    fun fit(paint: Paint, requestedSize: Float, keyWidth: Int) {
        if (paint.typeface !== face) paint.typeface = face
        if (size != requestedSize || width != keyWidth) {
            size = requestedSize
            width = keyWidth
            paint.textSize = size
            fittedSize = size * min(0.9f, width * 0.28f / paint.measureText(label))
            paint.textSize = fittedSize
            halfWidth = paint.measureText(label) / 2f
            baseline = -(paint.ascent() + paint.descent()) / 2f
        } else {
            paint.textSize = fittedSize
        }
    }
}
