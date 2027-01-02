// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class TypefaceUtilsTest {
    /** A font whose characters all have the same [size], and that counts how often it is measured. */
    private class FakePaint(face: Typeface?, private val size: Int) : Paint() {
        var measured = 0
        init { typeface = face; textSize = 40f }
        override fun measureText(text: CharArray, index: Int, count: Int): Float { measured++; return size.toFloat() }
        override fun getTextBounds(text: CharArray, index: Int, count: Int, bounds: Rect) { measured++; bounds.set(0, 0, size, size) }
    }

    @Test fun fontsOfTheSameSizeKeepTheirOwnMeasurements() {
        listOf(FakePaint(Typeface.DEFAULT, 10), FakePaint(Typeface.SERIF, 20), FakePaint(null, 30)).forEachIndexed { i, paint ->
            val expected = (i + 1) * 10f
            assertEquals(expected, TypefaceUtils.getReferenceCharWidth(paint))
            assertEquals(expected, TypefaceUtils.getReferenceCharHeight(paint))
            assertEquals(expected, TypefaceUtils.getReferenceDigitWidth(paint))
        }
    }

    @Test fun aFontIsMeasuredOnce() {
        val paint = FakePaint(Typeface.MONOSPACE, 10)
        repeat(3) { TypefaceUtils.getReferenceCharWidth(paint) }
        assertEquals(1, paint.measured)
    }
}
