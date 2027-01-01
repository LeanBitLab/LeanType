// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class KeyboardThemeTest {
    private val context = ApplicationProvider.getApplicationContext<App>()

    private fun background() = KeyboardTheme.getThemeColors(
        KeyboardTheme.THEME_OCEAN, KeyboardTheme.STYLE_MATERIAL, context, context.prefs(), false
    ).get(ColorType.MAIN_BACKGROUND)

    @Test fun builtInFlickHintsKeepTheirPaletteWhenBordersChange() {
        val prefs = context.prefs()
        for (style in KeyboardTheme.STYLES) {
            prefs.edit().putString(Settings.PREF_THEME_STYLE, style).commit()
            for (night in listOf(false, true)) for (name in KeyboardTheme.getAvailableDefaultColors(prefs, night)) {
                fun hints(borders: Boolean): List<Int?> {
                    prefs.edit().putBoolean(Settings.PREF_THEME_KEY_BORDERS, borders).commit()
                    val colors = KeyboardTheme.getThemeColors(name, style, context, prefs, night)
                    val letters = colors.flickLabelColor("ä")
                    val symbols = colors.flickLabelColor("?")
                    assertNotEquals(letters, symbols, name)
                    assertEquals(letters, colors.flickLabelColor("7"), name)
                    assertEquals(letters, colors.flickLabelColor("𐐀"), name)
                    assertNull(colors.flickLabelColor(""), name)
                    assertEquals(letters, colors.get(ColorType.SWIPE_KEY_LETTERS_AND_DIGITS), name)
                    assertEquals(symbols, colors.get(ColorType.SWIPE_KEY_SYMBOLS), name)
                    return listOf(letters, symbols, colors.flickLabelColor("ä", true), colors.flickLabelColor("?", true))
                }
                assertEquals(hints(true), hints(false), "$name, $style, night=$night")
            }
        }
    }

    @Test fun stockFlickAccentsStayOutOfUserThemesWithTheSameName() {
        val prefs = context.prefs()
        fun graphite() = KeyboardTheme.getThemeColors(KeyboardTheme.THEME_GRAPHITE,
            KeyboardTheme.STYLE_ROUNDED, context, prefs, false)
        assertEquals(0xff64f4ff.toInt(), graphite().flickLabelColor("a"))
        assertEquals(0xffc7c7c7.toInt(), graphite().flickLabelColor("!"))
        KeyboardTheme.writeUserMoreColors(prefs, KeyboardTheme.THEME_GRAPHITE, 0)
        assertNull(graphite().flickLabelColor("a"))
        assertNull(graphite().flickLabelColor("!"))
    }

    @Test fun userThemeKeepsItsColorsUnderANewBuiltInName() {
        val builtIn = background()
        KeyboardTheme.writeUserMoreColors(context.prefs(), KeyboardTheme.THEME_OCEAN, 0)
        assertNotEquals(builtIn, background())
        context.prefs().edit().remove(Settings.PREF_USER_MORE_COLORS_PREFIX + KeyboardTheme.THEME_OCEAN).commit()
        assertEquals(builtIn, background())
    }

    @Test fun newBuiltInNamesCannotBeTaken() {
        assertNotEquals("ocean", KeyboardTheme.getUnusedThemeName("ocean", context.prefs()))
        KeyboardTheme.writeUserMoreColors(context.prefs(), "mine", 0)
        assertEquals(false, KeyboardTheme.renameUserColors("mine", "arctic", context.prefs()))
    }

    @Test fun olderBuiltInNamesCannotBeTaken() {
        assertEquals("dark1", KeyboardTheme.getUnusedThemeName("dark", context.prefs()))
        KeyboardTheme.writeUserMoreColors(context.prefs(), "mine", 0)
        assertEquals(false, KeyboardTheme.renameUserColors("mine", "pink", context.prefs()))
        assertEquals(false, KeyboardTheme.renameUserColors("mine", "forest", context.prefs()))
        assertEquals(true, KeyboardTheme.renameUserColors("mine", "yours", context.prefs()))
    }

    @Test @Config(sdk = [30]) fun dynamicThemeWithoutDynamicColorsFollowsNight() {
        fun colors(name: String, isNight: Boolean) =
            KeyboardTheme.getThemeColors(name, KeyboardTheme.STYLE_MATERIAL, context, context.prefs(), isNight)
                .let { colors -> ColorType.entries.map { colors.get(it) } }
        assertNotEquals(colors(KeyboardTheme.THEME_LIGHT, true), colors(KeyboardTheme.THEME_DARK, true))
        assertEquals(colors(KeyboardTheme.THEME_DARK, true), colors(KeyboardTheme.THEME_DYNAMIC, true))
        assertEquals(colors(KeyboardTheme.THEME_LIGHT, false), colors(KeyboardTheme.THEME_DYNAMIC, false))
    }
}
