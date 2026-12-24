// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SwipeDecoderTest {
    @Test fun `vowel signs are swiped like letters`() {
        // Hindi aa and u signs, virama, Thai sara i
        for (code in listOf('a'.code, 0x93E, 0x941, 0x94D, 0xE34)) assertTrue(SwipeDecoder.isSwipeKey(code), "$code")
        for (code in listOf('1'.code, ','.code, ' '.code, -5, 0)) assertFalse(SwipeDecoder.isSwipeKey(code), "$code")
    }

    @Test fun `a shifted Turkish keyboard keeps both kinds of i apart`() {
        val turkish = Locale("tr")
        assertEquals(0x131, SwipeDecoder.label('I'.code, turkish))
        assertEquals('i'.code, SwipeDecoder.label(0x130, turkish))
        assertEquals('i'.code, SwipeDecoder.label('I'.code, Locale.ENGLISH))
        assertEquals('i'.code, SwipeDecoder.label(0x130, Locale.ENGLISH))
    }
}
