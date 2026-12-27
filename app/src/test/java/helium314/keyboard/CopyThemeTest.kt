// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.brightenOrDarken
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
    fun pressedBackgroundsAreIndependentAndResetToTheCurrentKeyColors() {
        val prefs = context.prefs()
        // Older theme exports can contain only the explicit color map.
        KeyboardTheme.writeUserMoreColors(prefs, "mine", 2)
        val overrides = KeyboardTheme.readUserAllColors(prefs, "mine", null)
        val key = 0xff234567.toInt()
        val functional = 0xff345678.toInt()
        overrides[ColorType.KEY_BACKGROUND] = key
        overrides[ColorType.FUNCTIONAL_KEY_BACKGROUND] = functional
        for (borders in listOf(false, true)) {
            prefs.edit().putBoolean(Settings.PREF_THEME_KEY_BORDERS, borders).commit()
            KeyboardTheme.writeUserAllColors(prefs, "mine", overrides)
            val idle = colorsOf("mine")
            val original = KeyboardTheme.getThemeColorsForPreview("mine", context, false)
            val normalPress = if (borders) brightenOrDarken(key, true) else key
            assertEquals(normalPress, original.getPressedColor(ColorType.KEY_BACKGROUND))
            assertEquals(if (borders) brightenOrDarken(functional, true) else key,
                original.getPressedColor(ColorType.FUNCTIONAL_KEY_BACKGROUND))

            overrides[ColorType.PRESSED_KEY_BACKGROUND] = 0
            overrides[ColorType.PRESSED_FUNCTIONAL_KEY_BACKGROUND] = 0x70445566
            KeyboardTheme.writeUserAllColors(prefs, "mine", overrides)
            KeyboardTheme.copyTheme("mine", "copy", context, false)
            val copy = KeyboardTheme.getThemeColorsForPreview("copy", context, false)
            assertEquals(idle, colorsOf("copy"))
            assertEquals(0, copy.getPressedColor(ColorType.KEY_BACKGROUND))
            assertEquals(0x70445566, copy.getPressedColor(ColorType.FUNCTIONAL_KEY_BACKGROUND))
            for (type in listOf(ColorType.SPACE_BAR_BACKGROUND, ColorType.ACTION_KEY_BACKGROUND)) {
                assertEquals(original.getPressedColor(type), copy.getPressedColor(type))
            }
            overrides.remove(ColorType.PRESSED_KEY_BACKGROUND)
            KeyboardTheme.writeUserAllColors(prefs, "mine", overrides)
            val reset = KeyboardTheme.getThemeColorsForPreview("mine", context, false)
            assertEquals(normalPress, reset.get(ColorType.PRESSED_KEY_BACKGROUND))
            assertEquals(0x70445566, reset.getPressedColor(ColorType.FUNCTIONAL_KEY_BACKGROUND))
            overrides.remove(ColorType.PRESSED_FUNCTIONAL_KEY_BACKGROUND)
        }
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
