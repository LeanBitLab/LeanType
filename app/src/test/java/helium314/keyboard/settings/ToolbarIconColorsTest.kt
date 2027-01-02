// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.readToolbarIconColors
import helium314.keyboard.latin.utils.writeToolbarIconColors
import helium314.keyboard.settings.preferences.BackupCategory
import helium314.keyboard.settings.preferences.getCategoryForPrefKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ToolbarIconColorsTest {
    @Test fun unchangedColorsAreReusedButExternalEditsAreVisible() {
        val prefs = RuntimeEnvironment.getApplication().prefs()
        val key = Settings.PREF_TOOLBAR_ICON_COLORS
        val old = """{"EMOJI":42}"""
        prefs.edit().putString(key, old).commit()
        val first = readToolbarIconColors(prefs)
        prefs.edit().putString(Settings.PREF_SPACE_BAR_TEXT, "new label").commit()
        assertSame(first, readToolbarIconColors(prefs))
        prefs.edit().putString(key, """{"EMOJI":0}""").commit()
        assertEquals(0, readToolbarIconColors(prefs)["EMOJI"])
        assertEquals(42, first["EMOJI"])
        prefs.edit().remove(key).commit()
        assertTrue(readToolbarIconColors(prefs).isEmpty())
        prefs.edit().putString(key, old).commit()
        assertEquals(first, readToolbarIconColors(prefs))
    }

    @Test fun aCustomIconDoesNotTintOtherActions() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.prefs()
        val key = Settings.PREF_TOOLBAR_ICON_COLORS
        val action = ToolbarKey.EMOJI.name
        val other = ToolbarKey.TRANSLATE.name
        val colors = mapOf(action to 0xffff80ac.toInt(), other to 0x445599aa)
        writeToolbarIconColors(prefs, colors)
        assertEquals(colors, readToolbarIconColors(prefs))
        assertFalse(ToolbarKey.COPY.name in readToolbarIconColors(prefs))
        writeToolbarIconColors(prefs, colors - action)
        assertEquals(mapOf(other to colors[other]), readToolbarIconColors(prefs))
        writeToolbarIconColors(prefs, emptyMap())
        assertFalse(prefs.contains(key))
        prefs.edit().putString(key, "invalid").commit()
        assertTrue(readToolbarIconColors(prefs).isEmpty())
        assertEquals(BackupCategory.THEME_APPEARANCE, getCategoryForPrefKey(key))
        assertEquals(SettingsDestination.Toolbar, SettingsContainer(ctx).screenOf(key))
    }
}
