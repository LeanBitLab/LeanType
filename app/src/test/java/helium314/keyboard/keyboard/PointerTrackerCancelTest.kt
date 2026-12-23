// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.GestureStrokeDrawingParams
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse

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
}
