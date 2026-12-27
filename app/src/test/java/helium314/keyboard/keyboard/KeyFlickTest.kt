// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.PopupKeySpec
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class KeyFlickTest {
    private fun key(code: Int, hint: String?, vararg popups: String): Key {
        val specs = popups.map { PopupKeySpec(it, false, Locale.ENGLISH) }.toTypedArray()
        return mock(Key::class.java).also {
            `when`(it.code).thenReturn(code)
            `when`(it.hintLabel).thenReturn(hint)
            `when`(it.popupKeys).thenReturn(specs)
        }
    }

    @Test fun `only a long, mostly vertical move is a flick`() {
        assertNull(FlickDirection.of(0, 0, 100))
        assertNull(FlickDirection.of(0, -39, 100))
        assertEquals(FlickDirection.UP, FlickDirection.of(0, -41, 100))
        assertEquals(FlickDirection.DOWN, FlickDirection.of(20, 60, 100))
        assertNull(FlickDirection.of(60, 50, 100))
        assertNull(FlickDirection.of(-80, 0, 100))
    }

    @Test fun `up types the symbol shown on the key, not the first popup`() {
        val flick = KeyFlick.of(key('a'.code, "@", "\u00e0", "@"), FlickDirection.UP, Locale.ENGLISH)
        assertEquals("@", flick?.label)
        assertEquals('@'.code, flick?.code)
        assertNull(KeyFlick.of(key('a'.code, null, "\u00e0"), FlickDirection.UP, Locale.ENGLISH))
    }

    @Test fun `up types all of a symbol with several characters`() {
        val flick = KeyFlick.of(key('l'.code, "l\u00b7l", "l\u00b7l"), FlickDirection.UP, Locale.ENGLISH)
        assertEquals(KeyCode.MULTIPLE_CODE_POINTS, flick?.code)
        assertEquals("l\u00b7l", flick?.outputText)
    }

    @Test fun `down types the capital of the language`() {
        assertEquals('I'.code, KeyFlick.of(key('i'.code, null), FlickDirection.DOWN, Locale.ENGLISH)?.code)
        assertEquals(0x130, KeyFlick.of(key('i'.code, null), FlickDirection.DOWN, Locale.forLanguageTag("tr"))?.code)
        assertNull(KeyFlick.of(key('A'.code, null), FlickDirection.DOWN, Locale.ENGLISH))
        assertNull(KeyFlick.of(key('.'.code, null), FlickDirection.DOWN, Locale.ENGLISH))
    }

    @Test fun `other builds have no flicks`() {
        assertFalse(KeyFlick.isAllowed(key('a'.code, "@"), mock(Keyboard::class.java)))
    }
}
