// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Activity
import android.app.Dialog
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression test for #1127. Window flags and attributes may only be changed while the decor view is
 * attached, because WindowManagerGlobal.updateViewLayout throws "View ... not attached to window manager"
 * otherwise. Android 17 can dispatch a configuration change to the IME window before it is attached.
 */
@RunWith(RobolectricTestRunner::class)
class WindowAttachTest {
    @Test @Config(sdk = [34])
    fun `a window that was never shown is not attached`() {
        val dialog = Dialog(ApplicationProvider.getApplicationContext())
        assertFalse(dialog.window!!.isAttachedToWindowManager())
    }

    @Test @Config(sdk = [34])
    fun `a shown activity window is attached`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertTrue(activity.window.isAttachedToWindowManager())
    }

    @Test @Config(sdk = [34])
    fun `deferred work does not run before the window is attached`() {
        var runs = 0
        val action = { runs = runs + 1 }
        Dialog(ApplicationProvider.getApplicationContext()).window!!.runWhenAttached(action)
        assertEquals(0, runs)
    }

    @Test @Config(sdk = [34])
    fun `work runs right away when the window is already attached`() {
        var runs = 0
        Robolectric.buildActivity(Activity::class.java).setup().get().window.runWhenAttached { runs++ }
        assertEquals(1, runs)
    }
}
