// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import android.os.Looper
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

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

    /** Puts an engine into the decoder, the returned list gets its handle once it is freed. */
    @Suppress("UNCHECKED_CAST")
    private fun loadFakeEngine(): List<Long> {
        val freed = mutableListOf<Long>()
        val engineClass = Class.forName("${SwipeDecoder::class.java.name}\$Engine")
        val constructor = engineClass.declaredConstructors.single { it.parameterCount == 2 }.apply { isAccessible = true }
        val backend = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(constructor.parameterTypes[1])) { _, method, args ->
            if (method.name == "destroy") freed.add(args[0] as Long)
            null
        }
        val engines = SwipeDecoder::class.java.getDeclaredField("engines").apply { isAccessible = true }
            .get(SwipeDecoder) as RecentEngines<Any>
        engines.put("test", constructor.newInstance(7L, backend))
        return freed
    }

    private fun letPass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    @Test fun `engines are freed once the keyboard was hidden for a while`() {
        val freed = loadFakeEngine()
        SwipeDecoder.releaseWhenIdle()
        letPass(SwipeDecoder.IDLE_RELEASE_MILLIS - 1000)
        assertEquals(emptyList(), freed)
        letPass(2000)
        assertEquals(listOf(7L), freed)
    }

    @Test fun `showing the keyboard again keeps the engines`() {
        val freed = loadFakeEngine()
        SwipeDecoder.releaseWhenIdle()
        letPass(SwipeDecoder.IDLE_RELEASE_MILLIS - 1000)
        SwipeDecoder.cancelIdleRelease()
        letPass(SwipeDecoder.IDLE_RELEASE_MILLIS * 2)
        assertEquals(emptyList(), freed)
        SwipeDecoder.release() // the decoder is shared by all tests
        assertEquals(listOf(7L), freed)
    }

    @Test fun `engines kept after the service ended are freed too`() {
        val freed = loadFakeEngine()
        SwipeDecoder.markStale()
        assertEquals(emptyList(), freed)
        letPass(SwipeDecoder.IDLE_RELEASE_MILLIS + 1000)
        assertEquals(listOf(7L), freed)
    }
}
