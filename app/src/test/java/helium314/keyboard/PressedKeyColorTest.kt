// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PressedKeyColorTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.prefs()

    /** Problems of the keys of [theme], empty if a pressed key can be told from others and read */
    private fun problems(theme: String, style: String, borders: Boolean, night: Boolean): List<String> {
        val colors = KeyboardTheme.getThemeColorsForPreview(theme, context, night)
        return listOf(ColorType.KEY_BACKGROUND, ColorType.FUNCTIONAL_KEY_BACKGROUND).mapNotNull {
            val normal = colors.get(if (borders) it else ColorType.MAIN_BACKGROUND)
            val pressed = colors.getPressedColor(it)
            val change = ColorUtils.calculateContrast(pressed, normal)
            val text = ColorUtils.calculateContrast(colors.get(ColorType.KEY_TEXT), pressed)
            // the text of some themes has little contrast already without pressing
            val minText = minOf(3.0, ColorUtils.calculateContrast(colors.get(ColorType.KEY_TEXT), normal)) - 0.01
            // holo keys are partly transparent, the contrast of their text is different on the screen
            if (change >= 1.1 && (text >= minText || style == KeyboardTheme.STYLE_HOLO)) null
            else "$theme $style borders=$borders night=$night $it: change $change, text $text"
        }
    }

    private fun forAllStyles(check: (style: String, borders: Boolean) -> Unit) {
        for (style in KeyboardTheme.STYLES) for (borders in listOf(true, false)) {
            prefs.edit().putString(Settings.PREF_THEME_STYLE, style).putBoolean(Settings.PREF_THEME_KEY_BORDERS, borders)
                .putBoolean(Settings.PREF_THEME_DAY_NIGHT, true).commit()
            check(style, borders)
        }
    }

    @Test
    fun pressedKeysAreVisibleAndReadableInAllThemes() {
        val problems = mutableListOf<String>()
        forAllStyles { style, borders ->
            for (night in listOf(false, true)) KeyboardTheme.getAvailableDefaultColors(prefs, night)
                .forEach { problems += problems(it, style, borders, night) }
        }
        assertEquals("", problems.joinToString("\n"))
    }

    @Test
    fun pressedKeysOfACopiedThemeFollowItsNewColors() {
        val changes = mapOf(KeyboardTheme.COLOR_KEYS to 0xffffffff.toInt(), KeyboardTheme.COLOR_TEXT to 0xff000000.toInt(),
            KeyboardTheme.COLOR_FUNCTIONAL_KEYS to 0xffdddddd.toInt(), KeyboardTheme.COLOR_BACKGROUND to 0xffeeeeee.toInt())
        forAllStyles { style, borders ->
            KeyboardTheme.copyTheme(KeyboardTheme.THEME_CLEAN_DARK, "copy", context, false)
            KeyboardTheme.writeUserColors(prefs, "copy", KeyboardTheme.readUserColors(prefs, "copy")
                .map { ColorSetting(it.name, it.auto, changes[it.name] ?: it.color) })
            assertEquals(emptyList<String>(), problems("copy", style, borders, false))
        }
    }

    @Test
    fun transparentKeysKeepTheirPressedColor() {
        val transparent = 0x20ffffff
        KeyboardTheme.writeUserColors(prefs, "glass", listOf(ColorSetting(KeyboardTheme.COLOR_KEYS, false, transparent),
            ColorSetting(KeyboardTheme.COLOR_BACKGROUND, false, 0x40000000)))
        prefs.edit().putBoolean(Settings.PREF_THEME_KEY_BORDERS, false).commit()
        val colors = KeyboardTheme.getThemeColorsForPreview("glass", context, false)
        assertEquals(transparent, colors.getPressedColor(ColorType.KEY_BACKGROUND))
    }
}
