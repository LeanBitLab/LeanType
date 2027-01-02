// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Paint
import android.graphics.Typeface
import helium314.keyboard.latin.utils.TypefaceUtils
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.getCategoryForPrefKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class KeyLabelWeightsTest {
    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun glyphsUseIndependentWeightsAndKeepTheBaseStyle() {
        val weights = KeyLabelWeights(300, 800)
        val base = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val thin = weights.select("a", base)
        assertEquals(300, thin.weight)
        assertEquals(true, thin.isItalic)
        for (label in listOf("9", "ض", "４", "é", "𐐀"))
            assertSame(thin, weights.select(label, base))
        for (label in listOf("?", "€", "+", "。"))
            assertEquals(800, weights.select(label, base).weight)
        assertSame(base, weights.select("😀", base))
        for (key in listOf("1", "#", "*")) {
            assertSame(base, weights.select(key + "\uFE0F\u20E3", base))
            assertEquals(if (key == "1") 300 else 800, weights.select(key, base).weight)
        }
        assertSame(base, KeyLabelWeights(0, 700).select("2", base))
        assertSame(base, KeyLabelWeights(400, 0).select("!", base))
        assertSame(base, weights.select(null, base))

        val paint = Paint().apply { textSize = 67f }
        for (face in listOf(thin, weights.select("?", base), thin)) {
            paint.typeface = face
            assertEquals(paint.measureText("M"), TypefaceUtils.getReferenceCharWidth(paint), 0.01f)
        }
    }

    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun flickMetricsFollowTheActiveSizeKeyWidthAndWeight() {
        val label = "MW"
        val paint = Paint()
        val weights = KeyLabelWeights(300, 800)
        val metrics = FlickLabelMetrics(label, Typeface.DEFAULT, weights)
        val thin = weights.select(label, Typeface.DEFAULT)
        fun checkFit(size: Float, width: Int) {
            paint.typeface = thin
            paint.textSize = size
            val fitted = size * minOf(0.9f, width * 0.28f / paint.measureText(label))
            // An adjacent label used the same paint.
            paint.textSize = 1f
            paint.typeface = Typeface.MONOSPACE
            metrics.fit(paint, size, width)
            assertSame(thin, paint.typeface)
            assertEquals(fitted, paint.textSize, 0.001f)
            assertEquals(paint.measureText(label) / 2f, metrics.halfWidth, 0.001f)
            assertEquals(-(paint.ascent() + paint.descent()) / 2f, metrics.baseline, 0.001f)
        }
        repeat(2) { checkFit(24f, 180) }
        checkFit(30f, 180)
        checkFit(30f, 70)
        FlickLabelMetrics("?", Typeface.DEFAULT, weights).fit(paint, 30f, 70)
        assertEquals(800, paint.typeface.weight)
        FlickLabelMetrics("😀", Typeface.DEFAULT, weights).fit(paint, 30f, 70)
        assertSame(Typeface.DEFAULT, paint.typeface)
        checkFit(24f, 180)
        FlickLabelMetrics(label, Typeface.SERIF, null).fit(paint, 24f, 180)
        assertSame(Typeface.SERIF, paint.typeface)
    }

    @Test fun bothControlsAreSearchableAndBackedUpWithAppearance() {
        val container = SettingsContainer(RuntimeEnvironment.getApplication())
        val keys = listOf(Settings.PREF_LETTER_FONT_WEIGHT, Settings.PREF_SYMBOL_FONT_WEIGHT)
        for (key in keys) {
            assertEquals(SettingsDestination.AppearanceKeys, container.screenOf(key))
            assertEquals(BackupCategory.THEME_APPEARANCE, getCategoryForPrefKey(key))
        }
    }
}
