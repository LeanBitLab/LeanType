// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ocr.OcrResultView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A theme or settings change replaces the whole keyboard view: nothing may hold on to the old one (#1295). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReplacedKeyboardLeakTest {
    private lateinit var latinIme: LatinIME
    private lateinit var host: FrameLayout
    private val switcher get() = KeyboardSwitcher.getInstance()

    /** found by its class name, like the frame Android adds to the keyboard window */
    class NavigationBarFrame(context: Context) : FrameLayout(context) {
        var listeners = 0
        override fun addOnLayoutChangeListener(listener: OnLayoutChangeListener?) {
            super.addOnLayoutChangeListener(listener)
            listeners++
        }
        override fun removeOnLayoutChangeListener(listener: OnLayoutChangeListener?) {
            super.removeOnLayoutChangeListener(listener)
            listeners--
        }
    }

    @Before
    fun setUp() {
        latinIme = Robolectric.setupService(LatinIME::class.java)
        host = FrameLayout(latinIme)
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(host)
    }

    private fun replaceKeyboard(): View {
        val view = switcher.onCreateInputView(latinIme, false)
        host.removeAllViews()
        host.addView(view)
        shadowOf(Looper.getMainLooper()).idle()
        return view
    }

    @Test
    fun onlyTheCurrentKeyboardListensToTheNavigationBar() {
        val frame = NavigationBarFrame(latinIme)
        (latinIme.window.window!!.decorView as ViewGroup).addView(frame)

        repeat(4) { replaceKeyboard() }
        assertEquals(1, frame.listeners)

        host.removeAllViews()
        assertEquals(0, frame.listeners)
    }

    @Test
    fun newKeyboardLeavesTheOldTextScanStripAlone() {
        replaceKeyboard()
        val oldStrip = switcher.ocrStrip!!
        val keyboard = replaceKeyboard()
        assertNotSame(oldStrip, switcher.ocrStrip)
        assertEquals(0, oldStrip.childCount)

        // the strip is filled when there is a result to show
        keyboard.findViewById<OcrResultView>(R.id.ocr_result_view).setResultText(listOf("scanned"))
        assertEquals(7, switcher.ocrStrip!!.childCount)
        assertEquals(0, oldStrip.childCount)
    }
}
