// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.screens.colorPrefsAndResIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TrainingColorTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private val prefs = ctx.prefs()
    private val key = KeyboardTheme.COLOR_TRAINING_FEEDBACK

    @Test fun automaticFeedbackUsesPerKeyContrast() {
        assertEquals(true, colorPrefsAndResIds.any { it.first == key })
        val colors = listOf(ColorSetting(KeyboardTheme.COLOR_ACCENT, false, 0xff773344.toInt()),
            ColorSetting(key, true, 0x22aabbcc))
        assertEquals(0x99773344.toInt(), KeyboardTheme.determineUserColor(colors, ctx, key, false))
        KeyboardTheme.writeUserColors(prefs, "test", colors)
        assertNull(KeyboardTheme.getThemeColorsForPreview("test", ctx, false).trainingFeedback)
        assertNull(KeyboardTheme.getThemeColorsForPreview(KeyboardTheme.THEME_LIGHT, ctx, false).trainingFeedback)
    }

    @Test fun customColorKeepsItsOpacityAfterCopyAndInAdvancedMode() {
        for (color in listOf(0, 0x03456789, 0x4f882277, 0xff336699.toInt())) {
            KeyboardTheme.writeUserColors(prefs, "from", listOf(ColorSetting(key, false, color)))
            for (level in listOf(1, 2)) {
                KeyboardTheme.writeUserMoreColors(prefs, "from", level)
                KeyboardTheme.copyTheme("from", "to", ctx, false)
                assertEquals(color, KeyboardTheme.getThemeColorsForPreview("to", ctx, true).trainingFeedback)
            }
        }
    }
}
