// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CopyThemeTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun colorsOf(theme: String) = KeyboardTheme.getThemeColorsForPreview(theme, context, false).let { colors ->
        listOf(ColorType.MAIN_BACKGROUND, ColorType.KEY_BACKGROUND, ColorType.FUNCTIONAL_KEY_BACKGROUND,
            ColorType.SPACE_BAR_BACKGROUND, ColorType.KEY_TEXT, ColorType.KEY_HINT_TEXT, ColorType.ACTION_KEY_BACKGROUND)
            .map { colors.get(it) }
    }

    @Test
    fun aCopyLooksLikeItsSource() {
        KeyboardTheme.copyTheme(KeyboardTheme.THEME_OCEAN, "mine", context, false)
        assertEquals(colorsOf(KeyboardTheme.THEME_OCEAN), colorsOf("mine"))
        // a copy of a user theme takes its settings along
        KeyboardTheme.copyTheme("mine", "mine2", context, false)
        val prefs = context.prefs()
        assertEquals(KeyboardTheme.readUserColors(prefs, "mine"), KeyboardTheme.readUserColors(prefs, "mine2"))
        assertEquals(colorsOf("mine"), colorsOf("mine2"))
    }
}
