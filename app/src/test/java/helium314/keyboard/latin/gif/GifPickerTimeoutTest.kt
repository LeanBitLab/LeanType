// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gif

import android.content.Context
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.leanbitlab.leantype.gif.IGifCallback
import com.leanbitlab.leantype.gif.IGifEngine
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.time.Duration
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.test.Test
import kotlin.test.assertEquals

/** A plugin that does not answer in time must end the loading indicator with an error. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GifPickerTimeoutTest {
    private val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.platformActivityTheme)

    private fun set(target: Any, name: String, value: Any?) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    private fun <T> get(target: Any, name: String): T {
        @Suppress("UNCHECKED_CAST")
        return target.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(target) as T
    }

    private fun connectedPicker(): GifPickerView {
        Settings.init(context)
        val picker = LayoutInflater.from(context).inflate(R.layout.gif_picker_view, null) as GifPickerView
        val manager = GifPluginManager.get(context)
        val engine = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGifEngine::class.java)) { _, _, _ -> null }
        set(manager, "engineRef", engine)
        get<MutableStateFlow<GifPluginManager.State>>(manager, "_state").value = GifPluginManager.State.CONNECTED
        set(picker, "opened", true)
        return picker
    }

    private fun request(picker: GifPickerView, call: (IGifEngine, Int, IGifCallback) -> Unit) {
        val run = GifPickerView::class.java.declaredMethods.single { it.name == "runRequest" }.apply { isAccessible = true }
        CoroutineScope(Dispatchers.Main).launch {
            suspendCoroutineUninterceptedOrReturn<Any?> { c: Continuation<Any?> -> run.invoke(picker, false, 0, emptyList<Any>(), call, c) }
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, get<View>(picker, "progress").visibility) // it is loading
    }

    private fun assertTimeoutShown(picker: GifPickerView) {
        assertEquals(View.GONE, get<View>(picker, "progress").visibility)
        assertEquals(View.VISIBLE, get<View>(picker, "statusContainer").visibility)
        assertEquals(context.getString(R.string.gif_error_timeout), get<TextView>(picker, "statusText").text.toString())
    }

    /** the calls to the plugin run on real threads, the 12 seconds on the clock of the looper */
    private fun waitFor(picker: GifPickerView, step: Duration, tries: Int = 60) {
        repeat(tries) {
            Thread.sleep(100)
            shadowOf(Looper.getMainLooper()).idleFor(step)
            if (get<View>(picker, "progress").visibility == View.GONE) return
        }
    }

    @Test fun `no answer to a request shows the timeout`() {
        val picker = connectedPicker()
        request(picker) { _, _, _ -> }
        waitFor(picker, Duration.ofSeconds(1))
        assertTimeoutShown(picker)
    }

    @Test fun `a plugin that never connects shows the timeout`() {
        val picker = connectedPicker()
        val manager = GifPluginManager.get(context)
        set(manager, "engineRef", null)
        get<MutableStateFlow<GifPluginManager.State>>(manager, "_state").value = GifPluginManager.State.CONNECTING
        request(picker) { _, _, _ -> }
        waitFor(picker, Duration.ofSeconds(1), tries = 150) // this wait uses real time
        assertTimeoutShown(picker)
    }

    @Test fun `an answer in time shows no error`() {
        val picker = connectedPicker()
        request(picker) { _, id, callback -> callback.onItems(id, mutableListOf(), null) }
        waitFor(picker, Duration.ofMillis(10))
        assertEquals(View.GONE, get<View>(picker, "progress").visibility)
        assertEquals(context.getString(R.string.gif_no_results), get<TextView>(picker, "statusText").text.toString())
    }
}
