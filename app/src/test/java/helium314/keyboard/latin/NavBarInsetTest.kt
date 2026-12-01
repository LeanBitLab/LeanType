// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavBarInsetTest {
    @Test
    fun bottomInsetIsDroppedWhenTheNavigationBarMovesToTheSide() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.init(context)
        val inputView = InputView(context, null)
        val frame = FrameLayout(context).apply { id = R.id.main_keyboard_frame }
        inputView.addView(frame)
        fun apply(left: Int, right: Int, bottom: Int) {
            inputView.onApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(left, 0, right, bottom)).build())
        }
        // seen while rotating with 3 button navigation: first a bottom inset, then the bar is at the side
        apply(0, 0, 126)
        assertEquals(126, frame.paddingBottom)
        apply(0, 126, 0)
        assertEquals(0, frame.paddingBottom)
        apply(0, 0, 0) // the keyboard window may end beside the bar and get no inset at all
        assertEquals(0, frame.paddingBottom)
    }
}
