// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.AllColors
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.suggestions.OutlinedTextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.EnumMap

@RunWith(RobolectricTestRunner::class)
class SuggestionOutlineTest {
    private val image = ColorDrawable(Color.GREEN)
    private val translucent = 0x80000000.toInt()

    private fun userTheme(strip: ColorSetting?, image: Drawable?) = KeyboardTheme.readUserColorTheme(
        KeyboardTheme.STYLE_MATERIAL, true, listOfNotNull(strip), RuntimeEnvironment.getApplication(), false, image)

    private fun strip(color: Int?, auto: Boolean = false) = ColorSetting(KeyboardTheme.COLOR_STRIP_BACKGROUND, auto, color)

    @Test
    fun wordsAreOutlinedOnlyWhereTheImageIsVisible() {
        assertEquals(true, userTheme(null, image).stripShowsImage) // #1039
        assertEquals(true, userTheme(strip(Color.BLACK, auto = true), image).stripShowsImage)
        assertEquals(true, userTheme(strip(translucent), image).stripShowsImage)
        assertEquals(false, userTheme(strip(Color.BLACK), image).stripShowsImage) // #1386
        assertEquals(false, userTheme(strip(translucent), null).stripShowsImage)
    }

    @Test
    fun allColorsThemeFollowsItsStripColor() {
        fun colors(strip: Int, image: Drawable?) = AllColors(
            EnumMap(mapOf(ColorType.STRIP_BACKGROUND to strip)), KeyboardTheme.STYLE_MATERIAL, true, image)
        assertEquals(false, colors(Color.BLACK, image).stripShowsImage)
        assertEquals(true, colors(translucent, image).stripShowsImage)
        assertEquals(false, colors(translucent, null).stripShowsImage)
    }

    @Test
    fun outlineContrastsWithTheWord() {
        assertEquals(Color.WHITE, OutlinedTextView.outlineColor(Color.BLACK))
        assertEquals(Color.BLACK, OutlinedTextView.outlineColor(Color.WHITE))
        assertEquals(Color.BLACK, OutlinedTextView.outlineColor(0xffff9800.toInt()))
        assertEquals(Color.WHITE, OutlinedTextView.outlineColor(0xffc2185b.toInt()))
    }
}
