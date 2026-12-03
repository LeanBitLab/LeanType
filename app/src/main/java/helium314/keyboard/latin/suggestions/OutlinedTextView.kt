// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.utils.dpToPx

/** Suggestion word with a solid outline around the letters, to stay readable on a background image */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class OutlinedTextView(context: Context, private val outlineColor: Int) : TextView(context, null, R.attr.suggestionWordStyle) {
    private val strokeWidth = strokeWidth(resources)

    override fun onDraw(canvas: Canvas) {
        layout?.let { textLayout ->
            val style = paint.style
            val width = paint.strokeWidth
            val join = paint.strokeJoin
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeWidth
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = outlineColor
            // no scroll offset here: the canvas of onDraw is already scrolled
            canvas.withTranslation(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat()) {
                textLayout.draw(this)
            }
            paint.style = style
            paint.strokeWidth = width
            paint.strokeJoin = join
        }
        super.onDraw(canvas) // sets the paint color again
    }

    companion object {
        /** null if no outline is needed, otherwise a color contrasting with the text color */
        fun outlineColor(colors: Colors): Int? = if (!colors.hasBackgroundImage) null
            else if (ColorUtils.calculateLuminance(colors.get(ColorType.KEY_TEXT)) < 0.5) Color.WHITE else Color.BLACK

        // half of the stroke is covered by the letters
        fun strokeWidth(res: Resources) = 3.dpToPx(res).toFloat()
    }
}
