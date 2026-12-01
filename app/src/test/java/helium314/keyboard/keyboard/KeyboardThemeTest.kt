// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.DefaultColors
import helium314.keyboard.latin.common.DynamicColors
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.isBrightColor
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class KeyboardThemeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun builtInThemesHaveReadableTextAndAccent() {
        KeyboardTheme.simpleThemes.forEach { (name, theme) ->
            val onKey = ColorUtils.calculateContrast(theme.text, theme.key)
            val onFunctional = ColorUtils.calculateContrast(theme.text, theme.functionalKey)
            val hint = ColorUtils.calculateContrast(theme.hint, theme.key)
            val borderlessText = ColorUtils.calculateContrast(theme.text, theme.background)
            val borderlessHint = ColorUtils.calculateContrast(theme.hint, theme.background)
            assertTrue(onKey >= 7.0, "$name: text on keys has contrast $onKey")
            assertTrue(onFunctional >= 4.5, "$name: text on functional keys has contrast $onFunctional")
            assertTrue(hint >= 3.0, "$name: hint text has contrast $hint")
            assertTrue(borderlessText >= 4.5, "$name: borderless text has contrast $borderlessText")
            assertTrue(borderlessHint >= 3.0, "$name: borderless hint has contrast $borderlessHint")
            // suggestion strip has the keyboard background
            val autoCorrect = ColorUtils.calculateContrast(theme.autoCorrect, theme.background)
            val typedWord = ColorUtils.calculateContrast(theme.typedWord, theme.background)
            assertTrue(autoCorrect >= 4.5, "$name: auto-correction has contrast $autoCorrect")
            assertTrue(typedWord >= 4.5, "$name: typed word has contrast $typedWord")
            // accent contrast (WCAG >= 3.0 for UI components, gesture trail, and action key icon)
            val accentOnBg = ColorUtils.calculateContrast(theme.accent, theme.background)
            val accentOnKey = ColorUtils.calculateContrast(theme.accent, theme.key)
            assertTrue(accentOnBg >= 3.0, "$name: accent on background has contrast $accentOnBg")
            assertTrue(accentOnKey >= 3.0, "$name: accent on key has contrast $accentOnKey")
            val colors = DefaultColors(
                Defaults.PREF_THEME_STYLE, true,
                theme.accent, theme.background, theme.key, theme.functionalKey, theme.key, theme.text, theme.hint,
                autoCorrectOverride = theme.autoCorrect,
                typedWordOverride = theme.typedWord,
                suggestionOverride = theme.suggestion,
            )
            val suggestedContrast = ColorUtils.calculateContrast(colors.get(ColorType.SUGGESTED_WORD), theme.background)
            assertTrue(suggestedContrast >= 4.5, "$name: suggested word has contrast $suggestedContrast")
            val iconContrast = ColorUtils.calculateContrast(colors.get(ColorType.ACTION_KEY_ICON), theme.accent)
            assertTrue(iconContrast >= 3.0, "$name: action key icon on accent has contrast $iconContrast")
        }
    }

    @Test fun themeListHasNoDuplicatesAndEveryThemeHasAName() {
        for (night in listOf(false, true)) {
            val themes = KeyboardTheme.getAvailableDefaultColors(context.prefs(), night)
            assertTrue(themes.size == themes.toSet().size, "duplicate theme in $themes")
            themes.forEach {
                assertTrue(it in KeyboardTheme.ALL_DEFAULT_THEMES, "$it missing from ALL_DEFAULT_THEMES")
                val id = context.resources.getIdentifier("theme_name_$it", "string", context.packageName)
                assertTrue(id != 0, "no name for theme $it")
            }
        }
    }

    @Test fun everyBuiltInThemeIsSelectable() {
        val all = KeyboardTheme.getAvailableDefaultColors(context.prefs(), false) +
            KeyboardTheme.getAvailableDefaultColors(context.prefs(), true)
        KeyboardTheme.simpleThemes.keys.forEach { assertTrue(it in all, "$it is not in the theme list") }
        assertTrue(KeyboardTheme.THEME_DYNAMIC_SUBTLE in all)
        assertTrue(KeyboardTheme.THEME_DYNAMIC_VIVID in all)
    }

    @Test fun previewResolvesEveryThemeAndRespectsDayNightMode() {
        context.prefs().edit { putBoolean(Settings.PREF_THEME_DAY_NIGHT, true) }
        for (night in listOf(false, true)) {
            KeyboardTheme.getAvailableDefaultColors(context.prefs(), night).forEach { name ->
                assertNotNull(
                    KeyboardTheme.getThemeColorsForPreview(name, context, night),
                    "preview returned null for $name (isNight=$night)"
                )
            }
        }
        for (themeName in listOf(KeyboardTheme.THEME_DYNAMIC_SUBTLE, KeyboardTheme.THEME_DYNAMIC_VIVID)) {
            val dayDynamic = assertNotNull(KeyboardTheme.getThemeColorsForPreview(themeName, context, isNight = false))
            val nightDynamic = assertNotNull(KeyboardTheme.getThemeColorsForPreview(themeName, context, isNight = true))
            assertTrue(
                isBrightColor(dayDynamic.get(ColorType.MAIN_BACKGROUND)),
                "$themeName day preview should have a bright background"
            )
            assertTrue(
                !isBrightColor(nightDynamic.get(ColorType.MAIN_BACKGROUND)),
                "$themeName night preview should have a dark background"
            )
        }
    }

    @Test fun dynamicColorVariantsUseDistinctNightFunctionalKeysAndSuggestions() {
        val dayCtx = Settings.getDayNightContext(context, wantNight = false)
        val nightCtx = Settings.getDayNightContext(context, wantNight = true)
        val defaultColors = DynamicColors(nightCtx, Defaults.PREF_THEME_STYLE, hasKeyBorders = true, variant = DynamicColors.VARIANT_DEFAULT)
        val subtleColors = DynamicColors(nightCtx, Defaults.PREF_THEME_STYLE, hasKeyBorders = true, variant = DynamicColors.VARIANT_SUBTLE)
        val vividColors = DynamicColors(nightCtx, Defaults.PREF_THEME_STYLE, hasKeyBorders = true, variant = DynamicColors.VARIANT_VIVID)

        assertNotEquals(
            defaultColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),
            subtleColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
        )
        assertNotEquals(
            subtleColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),
            vividColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
        )
        assertNotEquals(
            subtleColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),
            subtleColors.getPressedColor(ColorType.FUNCTIONAL_KEY_BACKGROUND)
        )
        assertNotEquals(
            vividColors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),
            vividColors.getPressedColor(ColorType.FUNCTIONAL_KEY_BACKGROUND)
        )
        assertNotEquals(
            defaultColors.get(ColorType.SUGGESTION_AUTO_CORRECT),
            subtleColors.get(ColorType.SUGGESTION_AUTO_CORRECT)
        )
        assertNotEquals(
            defaultColors.get(ColorType.SUGGESTION_TYPED_WORD),
            vividColors.get(ColorType.SUGGESTION_TYPED_WORD)
        )
        assertFalse(subtleColors.haveColorsChanged(nightCtx))
        assertTrue(subtleColors.haveColorsChanged(dayCtx))
    }
}
