// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@RunWith(RobolectricTestRunner::class)
class KeyboardThemeTest {
    private val context = ApplicationProvider.getApplicationContext<App>()

    private fun background() = KeyboardTheme.getThemeColors(
        KeyboardTheme.THEME_OCEAN, KeyboardTheme.STYLE_MATERIAL, context, context.prefs(), false
    ).get(ColorType.MAIN_BACKGROUND)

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
}
