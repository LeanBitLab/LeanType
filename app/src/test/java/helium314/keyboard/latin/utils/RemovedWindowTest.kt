// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Activity
import android.app.Dialog
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class RemovedWindowTest {
    @Test fun onlyAShownWindowThatWasRemovedCounts() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = Dialog(activity)
        val window = dialog.window!!
        assertFalse(window.isRemovedFromWindowManager()) // never added: the first show sets attributes
        dialog.show()
        assertFalse(window.isRemovedFromWindowManager())
        dialog.hide()
        assertFalse(window.isRemovedFromWindowManager()) // hidden windows stay added
        activity.windowManager.removeViewImmediate(window.decorView)
        assertTrue(window.isRemovedFromWindowManager())
        // the new height is kept without telling the window manager
        ViewLayoutUtils.updateLayoutHeightOf(window, 123)
        assertEquals(123, window.attributes.height)
        // the crash being avoided
        assertFailsWith<IllegalArgumentException> { window.attributes = window.attributes.apply { dimAmount = 0.1f } }
    }
}
