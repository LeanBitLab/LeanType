// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.GestureStrokeDrawingParams
import helium314.keyboard.keyboard.internal.TimerProxy
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PointerTrackerCancelTest {
    private fun field(name: String) = PointerTracker::class.java.getDeclaredField(name).apply { isAccessible = true }

    @Test fun `a cancelled space swipe of another finger ends, so the next glide works`() {
        val listener = mock(KeyboardActionListener::class.java)
        PointerTracker.setKeyboardActionListener(listener)
        field("sGestureStrokeDrawingParams").set(null, mock(GestureStrokeDrawingParams::class.java))
        val cancelled = PointerTracker.getPointerTracker(0)
        val swiping = PointerTracker.getPointerTracker(1)
        field("mKeySwipeAllowed").setBoolean(swiping, true)
        field("mInHorizontalSwipe").setBoolean(swiping, true)
        field("sInKeySwipe").setBoolean(null, true)

        PointerTracker::class.java.getDeclaredMethod("onCancelEvent", Int::class.java, Int::class.java, Long::class.java)
            .apply { isAccessible = true }.invoke(cancelled, 0, 0, 0L)

        assertFalse(field("sInKeySwipe").getBoolean(null))
        assertFalse(field("mKeySwipeAllowed").getBoolean(swiping))
        verify(listener).onEndSpaceSwipe()
    }

    @Test fun `on delete a move down is a flick, but not after a delete swipe began`() {
        PointerTracker.setKeyboardActionListener(mock(KeyboardActionListener::class.java))
        field("sTimerProxy").set(null, mock(TimerProxy::class.java))
        val tracker = PointerTracker.getPointerTracker(2)
        val keyboard = mock(Keyboard::class.java)
        Keyboard::class.java.getDeclaredField("mMostCommonKeyHeight").apply { isAccessible = true }.setInt(keyboard, 100)
        field("mKeyboard").set(tracker, keyboard)
        val undo = KeyFlick(null, "undo", -131, null)
        val key = mock(Key::class.java)
        val check = PointerTracker::class.java.getDeclaredMethod("isFlickOnSwipeKey", Key::class.java, Int::class.java, Int::class.java)
            .apply { isAccessible = true }
        fun isFlick(x: Int, y: Int) = check.invoke(tracker, key, x, y) as Boolean

        assertFalse(isFlick(0, 60)) // normal build
        field("mFlicks").set(tracker, FlickDirection.entries.map { if (it == FlickDirection.S) undo else null })
        assertTrue(isFlick(0, 20)) // on its way down, no swipe yet
        assertTrue(isFlick(0, 60))
        assertEquals(undo, field("mFlick").get(tracker))
        assertFalse(isFlick(0, -60)) // up selects lines
        assertFalse(isFlick(-60, 20))
        assertNull(field("mFlick").get(tracker))
        field("mInHorizontalSwipe").setBoolean(tracker, true)
        assertFalse(isFlick(0, 60))
        field("mInHorizontalSwipe").setBoolean(tracker, false)
        field("mFlicks").set(tracker, null)
    }
}
