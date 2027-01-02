// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardTheme
import kotlinx.serialization.json.Json
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.getProfileAwarePrefKey
import helium314.keyboard.latin.utils.ScreenProfile
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.preferences.AppearancePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class AppearancePresetsTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private val prefs = ctx.prefs()
    private val store = AppearancePresets(ctx)
    private val bg = Settings.getCustomBackgroundFile(ctx, night = true, landscape = true)
    private val font = Settings.getCustomFontFile(ctx)

    @Test fun switchingColorsPreservesEmojiSupportAndSkipsUnchangedSettings() {
        val selected = Settings.PREF_THEME_COLORS
        val emoji = Settings.PREF_EMOJI_MAX_SDK
        prefs.edit().putString(selected, "Rose").putInt(emoji, 32).commit()
        store.save("Rose")
        assertNull(store.apply("Rose"))
        prefs.edit().putString(selected, "Sky").commit()
        val colors = requireNotNull(store.apply("Rose"))
        assertFalse(colors.emoji)
        assertFalse(colors.fonts)
        assertFalse(colors.backgrounds)
        assertEquals(32, prefs.getInt(emoji, 0))
        assertEquals("Rose", prefs.getString(selected, null))
        assertNull(store.apply("Rose"))

        font.writeText("temporary font")
        val removed = requireNotNull(store.apply("Rose"))
        assertTrue(removed.emoji)
        assertTrue(removed.fonts)
        assertFalse(removed.backgrounds)
        assertFalse(prefs.contains(emoji))
        assertFalse(font.exists())
        bg.writeText("temporary background")
        val image = requireNotNull(store.apply("Rose"))
        assertTrue(image.backgrounds)
        assertFalse(image.fonts)
        assertFalse(image.emoji)
        assertFalse(bg.exists())
    }

    @Test fun independentSnapshotsRestoreFilesAndUnsetValues() {
        val name = "♡ Sweet / soft ♡"
        val height = Settings.PREF_UNFOLDED_KEYBOARD_HEIGHT_SCALE_PREFIX + "_1"
        val dictionary = Settings.PREF_AUTO_CORRECTION
        val split = getProfileAwarePrefKey(Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, ScreenProfile.LARGE)
        val other = File(DeviceProtectedUtils.getFilesDir(ctx), "unrelated")
        other.writeText("stay")
        prefs.edit().putString(Settings.PREF_SPACE_BAR_TEXT, "♡ boop ♡").putFloat(height, 1.2f)
            .putBoolean(Settings.PREF_SHOW_HINTS, false).putBoolean(dictionary, false).putBoolean(split, true).commit()
        bg.writeText("first")
        store.save(name)
        bg.delete()
        font.writeText("second")
        prefs.edit().remove(height).remove(split).putBoolean(dictionary, true).putString(Settings.PREF_SPACE_BAR_TEXT, "blue")
            .putBoolean(Settings.PREF_SHOW_HINTS, true).putFloat(Settings.PREF_KEY_BORDER_RADIUS, 8f).commit()
        store.save("Blue")
        assertEquals(setOf(name, "Blue"), store.names().toSet())
        repeat(2) {
            store.apply(name)
            assertEquals("♡ boop ♡", prefs.getString(Settings.PREF_SPACE_BAR_TEXT, ""))
            assertEquals(1.2f, prefs.getFloat(height, 0f))
            assertFalse(prefs.getBoolean(Settings.PREF_SHOW_HINTS, true))
            assertFalse(prefs.contains(Settings.PREF_KEY_BORDER_RADIUS))
            assertTrue(prefs.getBoolean(split, false))
            assertTrue(prefs.getBoolean(dictionary, false))
            assertEquals("first", bg.readText())
            assertFalse(font.exists())
            store.apply("Blue")
            assertFalse(prefs.contains(split))
            assertFalse(prefs.contains(height))
            assertEquals("second", font.readText())
            assertFalse(bg.exists())
            assertEquals("stay", other.readText())
        }
        store.delete("Blue")
        assertEquals(listOf(name), store.names())
        assertEquals(SettingsDestination.AppearanceTheme, SettingsContainer(ctx).screenOf(SettingsWithoutKey.APPEARANCE_PRESETS))
    }

    @Test fun editsToASharedPaletteSurviveRepeatedSwitches() {
        val slot = Settings.PREF_THEME_COLORS
        val night = Settings.PREF_THEME_COLORS_NIGHT
        val prefix = Settings.PREF_USER_COLORS_PREFIX
        val more = Settings.PREF_USER_MORE_COLORS_PREFIX
        fun palette(accent: Int) = Json.encodeToString(listOf(ColorSetting(KeyboardTheme.COLOR_ACCENT, false, accent)))
        val rose = palette(0xffff6699.toInt())
        val sky = palette(0xff4466ee.toInt())
        val other = palette(0xff22aa88.toInt())
        prefs.edit().putString(slot, "Shared").putString(night, "Shared")
            .putString(prefix + "Shared", rose).putInt(more + "Shared", 2).commit()
        store.save("Rose")
        prefs.edit().putString(prefix + "Shared", sky).remove(more + "Shared")
            .putString(prefix + "different", other).commit()
        store.save("Sky")
        repeat(3) {
            store.apply("Rose")
            val theme = prefs.getString(slot, null)
            assertEquals(theme, prefs.getString(night, null))
            assertEquals(rose, prefs.getString(prefix + theme, ""))
            assertEquals(2, prefs.getInt(more + theme, 0))
            assertEquals(sky, prefs.getString(prefix + "Shared", ""))
            assertEquals(other, prefs.getString(prefix + "different", ""))
            store.apply("Sky")
            assertEquals("Shared", prefs.getString(slot, null))
        }
        assertEquals(3, prefs.all.keys.count { it.startsWith(prefix) })
    }

    @Test fun overwrittenAndDamagedSnapshots() {
        assertTrue(runCatching { store.save(" ") }.isFailure)
        store.save("One")
        font.writeText("updated")
        store.save("One")
        font.delete()
        store.apply("One")
        assertEquals("updated", font.readText())
        val archive = File(ctx.filesDir, "appearance_presets").listFiles()!!.single()
        ZipOutputStream(archive.outputStream()).use {
            it.putNextEntry(ZipEntry("appearance"))
            it.write("int settings\n{broken".toByteArray())
        }
        assertTrue(runCatching { store.apply("One") }.isFailure)
        assertEquals("updated", font.readText())
    }
}
