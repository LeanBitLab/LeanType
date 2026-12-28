// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.os.Looper
import android.view.View
import android.widget.TextView
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.latin.LatinIME
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowInputMethodManager2::class])
class KeyboardSwitcherToastTest {
    @Test fun messageFromBackgroundThreadIsShownOnMainThread() {
        val latinIME = Robolectric.setupService(LatinIME::class.java)
        val toastView = TextView(latinIME).apply { visibility = View.GONE }
        val switcher = KeyboardSwitcher.getInstance()
        KeyboardSwitcher::class.java.getDeclaredField("mFakeToastView").apply { isAccessible = true }.set(switcher, toastView)

        thread { switcher.showToast("message", true) }.join()
        assertEquals(View.GONE, toastView.visibility) // not touched by the background thread

        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, toastView.visibility)
        assertEquals("message", toastView.text.toString())
    }
}
