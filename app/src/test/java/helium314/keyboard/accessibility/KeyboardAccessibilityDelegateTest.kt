// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.accessibility

import helium314.keyboard.keyboard.KeyDetector
import helium314.keyboard.keyboard.KeyboardView
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
class KeyboardAccessibilityDelegateTest {
    @Test fun `the node provider keeps its state between calls`() {
        val view = mock(KeyboardView::class.java)
        val delegate = KeyboardAccessibilityDelegate(view, KeyDetector())
        assertSame(delegate.getAccessibilityNodeProvider(view), delegate.getAccessibilityNodeProvider(view))
    }
}
