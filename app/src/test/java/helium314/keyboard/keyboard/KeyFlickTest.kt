// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.FlickDirection.*
import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class KeyFlickTest {
    private fun key(code: Int, hint: String?, vararg popups: String): Key {
        val specs = popups.map { PopupKeySpec(it, false, Locale.ENGLISH) }.toTypedArray()
        return mock(Key::class.java).also {
            `when`(it.code).thenReturn(code)
            `when`(it.hintLabel).thenReturn(hint)
            `when`(it.popupKeys).thenReturn(specs)
            `when`(it.flicks).thenReturn(null)
        }
    }

    private val flick = KeyFlick("x", null, 'x'.code, null)
    private fun flicks(vararg directions: FlickDirection) = FlickDirection.entries.map { if (it in directions) flick else null }
    private fun up(key: Key) = KeyFlick.letterFlicks(key, Locale.ENGLISH, false)[N.ordinal]
    private fun down(key: Key, locale: Locale = Locale.ENGLISH) = KeyFlick.letterFlicks(key, locale, false)[S.ordinal]

    @Test fun `only a long, mostly vertical move is a flick on a key with up and down`() {
        val vertical = flicks(N, S)
        assertNull(FlickDirection.of(0, 0, 40f, vertical))
        assertNull(FlickDirection.of(0, -39, 40f, vertical))
        assertEquals(N, FlickDirection.of(0, -41, 40f, vertical))
        assertEquals(S, FlickDirection.of(20, 60, 40f, vertical))
        assertNull(FlickDirection.of(60, 50, 40f, vertical))
        assertNull(FlickDirection.of(-80, 0, 40f, vertical))
    }

    @Test fun `each of the eight directions can be reached`() {
        val all = flicks(*FlickDirection.entries.toTypedArray())
        for (direction in FlickDirection.entries)
            assertEquals(direction, FlickDirection.of((direction.dx * 60).toInt(), (direction.dy * 60).toInt(), 40f, all))
        assertEquals(E, FlickDirection.of(60, 20, 40f, all))
        assertEquals(SE, FlickDirection.of(60, 30, 40f, all))
    }

    @Test fun `a free direction goes to a neighbor, but not further`() {
        assertEquals(E, FlickDirection.of(60, 30, 40f, flicks(N, E, S, W)))
        assertNull(FlickDirection.of(60, 0, 40f, flicks(S)))
    }

    @Test fun `flicks of the layout replace those of letters`() {
        val key = key('a'.code, "@", "@")
        `when`(key.flicks).thenReturn(flicks(N, E))
        assertEquals(flick, up(key))
        assertEquals("A", down(key)?.label)
        assertEquals(flick, KeyFlick.letterFlicks(key, Locale.ENGLISH, false)[E.ordinal])
    }

    @Test fun `up types the symbol shown on the key, not the first popup`() {
        val flick = up(key('a'.code, "@", "\u00e0", "@"))
        assertEquals("@", flick?.label)
        assertEquals('@'.code, flick?.code)
        assertNull(up(key('a'.code, null, "\u00e0")))
    }

    @Test fun `up types all of a symbol with several characters`() {
        val flick = up(key('l'.code, "l\u00b7l", "l\u00b7l"))
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, flick?.code)
        assertEquals("l\u00b7l", flick?.outputText)
    }

    @Test fun `down types the capital of the language`() {
        assertEquals('I'.code, down(key('i'.code, null))?.code)
        assertEquals(0x130, down(key('i'.code, null), Locale.forLanguageTag("tr"))?.code)
        assertNull(down(key('A'.code, null)))
        assertNull(down(key('.'.code, null)))
    }

    @Test fun flickWeightIsSearchableAndBackedUpWithAppearance() {
        val container = helium314.keyboard.settings.SettingsContainer(org.robolectric.RuntimeEnvironment.getApplication())
        val key = helium314.keyboard.latin.settings.Settings.PREF_FLICK_FONT_WEIGHT
        assertEquals(helium314.keyboard.settings.SettingsDestination.AppearanceKeys, container.screenOf(key))
        assertEquals(helium314.keyboard.settings.preferences.BackupCategory.THEME_APPEARANCE,
            helium314.keyboard.settings.preferences.getCategoryForPrefKey(key))
    }

    @Test fun `up and down can be swapped, except those of the layout`() {
        val key = key('a'.code, "@", "@")
        val swapped = KeyFlick.letterFlicks(key, Locale.ENGLISH, true)
        assertEquals("A", swapped[N.ordinal]?.label)
        assertEquals("@", swapped[S.ordinal]?.label)
        `when`(key.flicks).thenReturn(flicks(N))
        assertEquals(flick, KeyFlick.letterFlicks(key, Locale.ENGLISH, true)[N.ordinal])
    }

    @Test fun `a longer distance setting needs a longer move`() {
        assertEquals(N, FlickDirection.of(0, -50, 40f, flicks(N)))
        assertNull(FlickDirection.of(0, -50, 60f, flicks(N)))
    }
}
