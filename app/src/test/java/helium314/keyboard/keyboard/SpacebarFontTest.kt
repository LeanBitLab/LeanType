// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Typeface
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.TypefaceUtils
import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.backupFilePatterns
import helium314.keyboard.settings.preferences.getCategoryForFilePath
import helium314.keyboard.settings.preferences.getCategoryForPrefKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class SpacebarFontTest {
    @Test @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun defaultFollowsTheKeyboardAndAnOverrideKeepsItalics() {
        val face = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        assertSame(face, TypefaceUtils.withWeight(face, 0))
        val bold = TypefaceUtils.withWeight(face, 800)
        assertEquals(800, bold.weight)
        assertTrue(bold.isItalic)
    }

    @Test fun appearanceBackupsIncludeTheFontAndItsSettings() {
        val file = "custom_spacebar_font"
        assertTrue(backupFilePatterns.any { it.matches(file) })
        assertEquals(BackupCategory.THEME_APPEARANCE, getCategoryForFilePath(file))
        for (key in listOf(Settings.PREF_SPACEBAR_FONT_WEIGHT, Settings.PREF_SPACEBAR_FONT_SCALE))
            assertEquals(BackupCategory.THEME_APPEARANCE, getCategoryForPrefKey(key))
    }
}
